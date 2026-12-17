CREATE TABLE reconciliation_run (
  id BIGSERIAL PRIMARY KEY,
  import_id BIGINT NOT NULL REFERENCES import_file(id),
  status TEXT NOT NULL,
  started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  finished_at TIMESTAMPTZ,
  statement_lines INT NOT NULL DEFAULT 0,
  matches INT NOT NULL DEFAULT 0,
  exceptions INT NOT NULL DEFAULT 0
);
