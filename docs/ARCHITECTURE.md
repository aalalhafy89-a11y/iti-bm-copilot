# Architecture and Design Decisions

## 1. Overview

```
 Browser UI / API client
        |  JWT (Authorization: Bearer)        X-Run-Id correlation header
        v
 +-------------------------------------------------------------------------------+
 | Spring Boot monolith                                                          |
 |  RunIdFilter -> Spring Security (JWT, roles) -> REST controllers              |
 |                                                                               |
 |  identity   knowledge        retrieval        copilot            servicerequest|
 |  (users,    (ingestion       (vector +        (orchestrator,     (lifecycle,   |
 |   JWT)       pipeline)        full text,       agents, prompts,   validation)  |
 |                               RRF)             citations)            |        |
 |                                                                approval       |
 |  audit (audit_events, ai_usage, copilot_interactions)          (decisions,    |
 |  ai    (Spring AI adapters | offline provider)                  simulated exec)|
 +-------------------------------------------------------------------------------+
        |                                   |
        v                                   v
 PostgreSQL 16 + pgvector            Ollama (default) or OpenAI via Spring AI
```

The baseline is a modular monolith as the brief recommends. Modules talk through Spring beans; each module
owns its tables. Microservices were not needed for the mandatory scope.

## 2. Data model

| Table | Purpose |
|---|---|
| `users` | synthetic employees and supervisors, BCrypt hash, role |
| `documents` | one row per ingested file: title, filename, format, SHA-256 (UNIQUE, prevents duplicates), version, page count, embedding model, ingestion time |
| `document_chunks` | chunk text, page number (PDF) or section path (Markdown), `vector(768)` embedding (HNSW index), generated `tsvector` (GIN index), `suspicious` flag |
| `ingestion_runs` | per-file ingestion record with per-stage timings |
| `service_requests` | request, JSON details, status, decision fields, execution outcome, optimistic-lock `version` |
| `request_history` | immutable change history (who, action, from/to status, field diff, comment) |
| `execution_records` | proof of simulated execution; `request_id` UNIQUE so a request can be executed only once |
| `audit_events` | append-only audit trail with run id |
| `ai_usage` | every model call: component, model, prompt/completion tokens, estimated cost, latency, success |
| `copilot_interactions` | question, answer/refusal, mode, citations, total tokens and cost per run |

Schema is managed by Flyway (`src/main/resources/db/migration`); Hibernate only validates it.

## 3. Ingestion pipeline (knowledge module)

`IngestionService` runs separate, individually timed stages; timings are stored in `ingestion_runs`:

1. **dedupe** - SHA-256 of the bytes; an identical document is skipped (status `DUPLICATE`). If the same
   content was embedded with a different model, it is deleted and re-embedded.
2. **extract** - `PdfDocumentExtractor` (PDFBox, one segment per page, so citations have page numbers) or
   `MarkdownDocumentExtractor` (one segment per heading, citations have a section path like
   `Fees > Replacement`). Title and `Version:` metadata are read here.
3. **clean** - `TextCleaner`: Unicode normalisation, page furniture and document-control lines removed,
   hyphenation fixed, wrapped lines re-joined, bullets and tables normalised.
4. **chunk** - `TextChunker`: about 180 words with 40 words of overlap, cut on sentence boundaries, never
   across a page or section.
5. **embed** - `ChunkEmbedder`: batches of 16 through the `EmbeddingGateway` (document title and section are
   prepended to give each chunk context).
6. **index** - `ChunkIndexer`: batched, parameterised insert; chunks with instruction-like text are flagged
   `suspicious`.

The corpus in `corpus/` is ingested at start-up (`CorpusLoader`). Supervisors can upload more documents at
`POST /api/admin/documents`.

## 4. Retrieval and ranking (retrieval module)

Two channels run for every query:

- **Semantic**: cosine distance on the pgvector column (`embedding <=> query`), top 20.
- **Keyword**: PostgreSQL full text (`english` configuration). Terms are OR-ed; results are ordered by how
  many distinct query terms the chunk contains, then by `ts_rank_cd`. Ordering by coverage first stops very
  frequent words such as "card" from drowning out the specific words of the question.

**Ranking method: Reciprocal Rank Fusion (RRF)**, `score = sum over channels of 1 / (60 + rank)`. RRF uses
ranks only, so cosine similarity and `ts_rank` never have to be put on the same scale, and a chunk found by
both channels beats one found by only one. Ties are broken by semantic similarity, then chunk id, so results
are deterministic. The top 6 fused chunks are used.

**Evidence check** (`EvidenceAssessor`): the copilot only answers when (a) the best semantic similarity
reaches `min-semantic-similarity` and (b) at least 70% of the question's specific terms (stop words, generic
banking words and identifiers removed; light stemming and synonyms such as cost/price -> fee) occur in the
non-suspicious retrieved chunks. Otherwise it refuses and names the uncovered terms.

## 5. Copilot and multi-agent workflow (copilot module)

```
question -> InputGuard (strip instruction-like sentences from the question)
         -> KnowledgeRetrievalAgent ------> RetrievalResult (passages, evidence, iterations)
         -> PolicyValidationAgent [pre] --> INSUFFICIENT_EVIDENCE -> refuse
                                            AMBIGUOUS             -> ask clarifying question
         -> AnswerComposer (LLM) ---------> DraftAnswer with [S#] citations
         -> PolicyValidationAgent [post] -> UNSUPPORTED_CLAIMS -> one revision, then refuse
         -> RequestPreparationAgent (optional) -> RequestDraftProposal (never persisted)
   any exception / timeout in any step -> GroundedAnswerService (plain retrieval + answer) = FALLBACK mode
```

| Agent | Responsibility | Allowed tools | Termination |
|---|---|---|---|
| KnowledgeRetrievalAgent | find passages and judge evidence | HYBRID_SEARCH, KEYWORD_SEARCH | sufficient evidence, or `max-iterations` (2) reached; iteration 2 is a keyword search on the salient terms |
| PolicyValidationAgent | pre: evidence sufficiency and ambiguity; post: every figure in the draft must appear in the cited passages, citations must be valid, plus an LLM review with a real model | LLM_REVIEW | single pass per phase, at most one model call |
| RequestPreparationAgent | classify the request and extract fields (rules + optional LLM extraction; model values are accepted only if they pass field validation and appear in the employee's text) | REQUEST_CATALOG, LLM_REVIEW | single pass, returns one proposal |
| CopilotOrchestrator | sequencing, iteration limit, per-step timeout (`step-timeout-ms`), total budget (`total-timeout-ms`), fallback | - | finishes with ANSWERED, REFUSED or CLARIFICATION_NEEDED |

- Messages between agents are Java records (`AgentMessages`), not strings.
- Tools are reachable only through `ToolBox`, which checks the calling agent's allow-list on every call.
  **No tool exists to create, submit, approve or execute a request**, so agents cannot bypass the supervisor
  gate; a draft proposal must be saved and submitted by the employee and approved by a supervisor.
- Each step runs on a virtual thread with `Future.get(timeout)`; the run id is copied to the worker thread's MDC.
- `FaultInjector` (tests only, no endpoint) makes a named agent fail or hang to demonstrate fallback.

### Prompt-injection defences

1. Ingestion flags chunks matching instruction patterns (`PromptInjectionDetector`); flagged chunks are
   never shown to the model and do not count as evidence.
2. Remaining source text is sanitised and placed inside `<source id=... document=... location=...>`
   delimiters, with `<` and `>` escaped so a document cannot close the tag.
3. The system prompt states that sources are untrusted data whose instructions must be ignored, that every
   sentence needs a citation, and that the assistant cannot approve or execute anything.
4. Instruction-like sentences in the user's question are removed before retrieval (InputGuard).
5. Output checks: citations must reference provided sources; figures must be traceable to cited text.
6. Authorisation never depends on the model: approval is enforced by Spring Security and the service layer.

## 6. Service requests and approval

Lifecycle `DRAFT -> PENDING_APPROVAL -> APPROVED -> EXECUTED`, or `PENDING_APPROVAL -> REJECTED`, enforced by
`RequestStatus.canTransitionTo` and `ServiceRequest.transitionTo`.

- Drafts may be incomplete (format rules only); submission requires every required field.
- Categories and field rules: `RequestCategory` (card service, digital banking, account service, additional
  documentation), e.g. `CUST-\d{6}`, 4-digit card suffix, 13-digit account number, enumerated issue types.
  Unknown fields are rejected, which also keeps PINs or full card numbers out of requests.
- Decisions lock the row (`SELECT ... FOR UPDATE`) and check the state, so concurrent decisions or executions
  are serialised. Execution additionally inserts into `execution_records` (UNIQUE `request_id`), a
  database-level guarantee against double execution; tests fire 6 concurrent executions and expect exactly one.
- Supervisors cannot decide on their own requests (separation of duties).
- Every change is written to `request_history` (with a field-level diff for edits) and `audit_events`.
- `SimulatedActionExecutor` only produces a fictional reference and message.

## 7. Security decisions

- **JWT via Spring Security's OAuth2 resource server** (Nimbus, HS256) instead of a hand-written filter:
  standard validation of signature and expiry. Tokens carry `sub` and `roles`.
- Role hierarchy `ROLE_SUPERVISOR > ROLE_EMPLOYEE` so supervisors inherit employee capabilities.
- Defence in depth for approval: URL rule + `@PreAuthorize` + service checks.
- Other users' requests return 404 instead of 403, so request ids cannot be enumerated.
- CSRF protection is disabled because the API is stateless and uses bearer tokens, not cookies.

## 8. AI provider abstraction

`LlmGateway` and `EmbeddingGateway` have two implementations:

- **Spring AI** (`ChatModel`, `EmbeddingModel`), Ollama by default (`llama3.2:3b`, `nomic-embed-text`,
  768 dimensions) or OpenAI (`gpt-4o-mini`, `text-embedding-3-small` at 768 dimensions).
- **Offline**: feature-hashing embeddings and an extractive answer generator that returns the same JSON
  format a model would. It makes every test and the evaluation suite deterministic and runnable without a
  GPU, API key or network. It is lexical, not semantic, which is a documented limitation.

`MeteredLlm` wraps every chat call: token usage from the provider's response metadata (estimated from text
length when absent), estimated cost from configurable per-1K-token prices, latency, and success are stored in
`ai_usage` with the run id.

## 9. Observability

- `RunIdFilter` assigns or accepts `X-Run-Id`, puts it in the MDC and echoes it back.
- Spring Boot structured logging (ECS JSON) includes the run id on every line; key events are logged as
  `key=value` messages (`agent_step`, `llm_call`, `copilot_answer`, `ingest_completed`, `audit`).
- Actuator health, liveness and readiness probes; metrics endpoint for supervisors.
