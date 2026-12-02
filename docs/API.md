# REST API

All endpoints except login and health require `Authorization: Bearer <token>`.
Errors use RFC 7807 problem JSON with `detail`, optional `errors[]` and the `runId`.

## Authentication
| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/api/auth/login` | public | `{username, password}` -> `{accessToken, expiresAt, user}` |
| GET | `/api/auth/me` | any | current user |

## Copilot
| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/api/copilot/ask` | EMPLOYEE+ | `{question, prepareRequest?}` -> `{runId, outcome (ANSWERED/REFUSED/CLARIFICATION_NEEDED), answer, citations[], refusalReason, clarificationQuestions[], validation, requestDraft, mode (ORCHESTRATED/FALLBACK), fallbackReason, agentTrace[], usage}` |
| GET | `/api/copilot/history` | EMPLOYEE+ | caller's last 50 questions |

## Knowledge base
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/api/documents` | EMPLOYEE+ | ingested documents with version, pages, chunks |
| POST | `/api/admin/documents` | SUPERVISOR | multipart `file` (.pdf/.md) -> ingestion result with stage timings |
| GET | `/api/admin/ingestion-runs` | SUPERVISOR | ingestion history |

## Service requests (employee)
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/api/requests/categories` | EMPLOYEE+ | categories with field rules |
| POST | `/api/requests` | EMPLOYEE+ | `{category, title, details{}, copilotRunId?}` -> DRAFT (201) |
| GET | `/api/requests` | EMPLOYEE+ | own requests |
| GET | `/api/requests/{id}` | owner or SUPERVISOR | request |
| PUT | `/api/requests/{id}` | owner, DRAFT only | `{title, details}` |
| POST | `/api/requests/{id}/submit` | owner, DRAFT only | validates and moves to PENDING_APPROVAL |
| GET | `/api/requests/{id}/history` | owner or SUPERVISOR | change history |

## Approvals (supervisor)
| Method | Path | Description |
|---|---|---|
| GET | `/api/approvals/queue` | pending requests, oldest first |
| GET | `/api/approvals/requests` | all requests |
| GET | `/api/approvals/{id}` | request with validation result |
| POST | `/api/approvals/{id}/approve` | `{comment?, executeNow? (default true)}` |
| POST | `/api/approvals/{id}/reject` | `{reason}` (required) |
| POST | `/api/approvals/{id}/edit-approve` | `{title, details{}, comment, executeNow?}`; diff recorded |
| POST | `/api/approvals/{id}/execute` | run the simulated action of an APPROVED request; 409 if already executed |

## Audit (supervisor)
| Method | Path | Description |
|---|---|---|
| GET | `/api/audit/events?entityType=&entityId=&runId=` | audit trail |
| GET | `/api/audit/ai-usage?runId=` | model calls with tokens and cost |
| GET | `/api/audit/ai-usage/summary` | totals per component and model |

## Health
`/actuator/health`, `/actuator/health/readiness`, `/actuator/health/liveness` (public).

## Example
```bash
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"employee1","password":"Passw0rd!"}' | jq -r .accessToken)
curl -s -X POST localhost:8080/api/copilot/ask -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"question":"When does an account become dormant?"}' | jq
```
