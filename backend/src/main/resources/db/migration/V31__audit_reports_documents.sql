-- Audit log, HR reporting permission and staff document management.

CREATE TABLE audit_events (
    id BIGSERIAL PRIMARY KEY,
    occurred_at TIMESTAMP NOT NULL,
    actor VARCHAR(255) NOT NULL,
    http_method VARCHAR(10) NOT NULL,
    path VARCHAR(500) NOT NULL,
    status INT NOT NULL,
    ip_address VARCHAR(64)
);

CREATE INDEX ix_audit_events_occurred ON audit_events (occurred_at);
CREATE INDEX ix_audit_events_actor ON audit_events (actor);

CREATE TABLE staff_documents (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    stored_document_id BIGINT NOT NULL REFERENCES stored_documents(id),
    doc_type VARCHAR(30) NOT NULL,
    title VARCHAR(200) NOT NULL,
    expiry_date DATE,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE INDEX ix_staff_documents_staff ON staff_documents (staff_profile_id);
CREATE INDEX ix_staff_documents_expiry ON staff_documents (expiry_date);

INSERT INTO permissions (name) VALUES ('AUDIT_READ'), ('REPORT_READ'), ('DOCUMENT_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE (r.name IN ('AUDITOR', 'SYSTEM_ADMIN') AND p.name = 'AUDIT_READ')
   OR (r.name IN ('HR_ADMIN', 'AUDITOR', 'SYSTEM_ADMIN', 'FINANCE_OFFICER') AND p.name = 'REPORT_READ')
   OR (r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'DOCUMENT_MANAGE')
ON CONFLICT DO NOTHING;
