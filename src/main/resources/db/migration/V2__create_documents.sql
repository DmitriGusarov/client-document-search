CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE documents (
  id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  client_id     uuid NOT NULL REFERENCES clients (id),
  title         text NOT NULL,
  content       text NOT NULL,
  -- Null, null and empty when enrichment failed.
  summary       text,
  document_type text,
  tags          text[] NOT NULL DEFAULT '{}',
  created_at    timestamptz NOT NULL DEFAULT now(),
  -- Built in the INSERT (documents are never updated): title, summary, type
  -- and tags at weight A, content at weight B, english configuration.
  tsv           tsvector NOT NULL
);
CREATE INDEX documents_client_id_idx ON documents (client_id);
CREATE INDEX documents_tsv_idx ON documents USING gin (tsv);

CREATE TABLE document_chunks (
  id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  document_id uuid NOT NULL REFERENCES documents (id),
  kind        text NOT NULL CHECK (kind IN ('content', 'profile')),
  chunk_index int  NOT NULL,
  -- The chunk text without the title prefix, shown as a snippet.
  content     text NOT NULL,
  -- text-embedding-3-small; changing the model needs a migration.
  embedding   vector(1536) NOT NULL,
  UNIQUE (document_id, kind, chunk_index)
);
CREATE INDEX document_chunks_embedding_idx
  ON document_chunks USING hnsw (embedding vector_cosine_ops);
