-- Remember which embedding model produced a document's vectors, so switching provider
-- (offline -> ollama/openai) re-embeds documents instead of mixing incompatible vectors.
ALTER TABLE documents ADD COLUMN embedding_model VARCHAR(80) NOT NULL DEFAULT 'unknown';
