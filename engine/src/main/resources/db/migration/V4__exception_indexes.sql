CREATE INDEX IF NOT EXISTS idx_exception_case_queue
  ON exception_case(status, reason, opened_at);

CREATE INDEX IF NOT EXISTS idx_audit_event_entity
  ON audit_event(entity, entity_id, at);
