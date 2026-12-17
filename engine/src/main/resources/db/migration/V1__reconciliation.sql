CREATE TABLE import_file (
  id BIGSERIAL PRIMARY KEY,
  source TEXT NOT NULL,
  filename TEXT NOT NULL,
  sha256 CHAR(64) NOT NULL UNIQUE,
  imported_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE internal_txn (
  id BIGINT PRIMARY KEY,
  merchant_id INT NOT NULL,
  reference TEXT NOT NULL,
  reference_norm TEXT NOT NULL,
  amount BIGINT NOT NULL,
  currency CHAR(3) NOT NULL,
  booked_at DATE NOT NULL,
  kind TEXT NOT NULL,
  settlement_id TEXT,
  file_id BIGINT NOT NULL REFERENCES import_file(id)
);

CREATE TABLE statement_line (
  id BIGINT PRIMARY KEY,
  file_id BIGINT NOT NULL REFERENCES import_file(id),
  line_no INT NOT NULL,
  merchant_hint TEXT,
  reference_raw TEXT,
  reference_norm TEXT,
  amount BIGINT NOT NULL,
  currency CHAR(3) NOT NULL,
  value_date DATE NOT NULL,
  settlement_id TEXT,
  UNIQUE (file_id, line_no)
);

CREATE TABLE rejected_row (
  id BIGSERIAL PRIMARY KEY,
  file_id BIGINT NOT NULL REFERENCES import_file(id),
  source TEXT NOT NULL,
  line_no INT NOT NULL,
  raw_line TEXT NOT NULL,
  reason TEXT NOT NULL
);

CREATE TABLE match (
  id BIGSERIAL PRIMARY KEY,
  statement_line_id BIGINT NOT NULL REFERENCES statement_line(id),
  rule TEXT NOT NULL,
  score NUMERIC(5,4) NOT NULL,
  explanation TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE match_item (
  match_id BIGINT NOT NULL REFERENCES match(id),
  internal_txn_id BIGINT NOT NULL UNIQUE REFERENCES internal_txn(id),
  PRIMARY KEY (match_id, internal_txn_id)
);

CREATE TABLE exception_case (
  id BIGSERIAL PRIMARY KEY,
  statement_line_id BIGINT REFERENCES statement_line(id),
  internal_txn_id BIGINT REFERENCES internal_txn(id),
  reason TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'OPEN',
  opened_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE audit_event (
  id BIGSERIAL PRIMARY KEY,
  entity TEXT NOT NULL,
  entity_id BIGINT NOT NULL,
  action TEXT NOT NULL,
  actor TEXT NOT NULL,
  detail JSONB,
  at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ON internal_txn (merchant_id, currency, booked_at);
CREATE INDEX ON statement_line (currency, value_date);
CREATE INDEX ON exception_case (reason, status, opened_at);
