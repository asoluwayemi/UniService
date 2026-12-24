-- Bulk staff import: HR uploads a CSV of staff rows, previews what would be created or updated (nothing is saved
-- yet), then imports it. Each upload is kept as history: who, when, which file and the counts, plus the problem
-- report. The uploaded file itself is kept only until the import is applied or discarded.

CREATE TABLE staff_imports (
    id BIGSERIAL PRIMARY KEY,
    file_name VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL,
    mode VARCHAR(20),
    total_rows INT NOT NULL DEFAULT 0,
    new_rows INT NOT NULL DEFAULT 0,
    update_rows INT NOT NULL DEFAULT 0,
    unchanged_rows INT NOT NULL DEFAULT 0,
    error_rows INT NOT NULL DEFAULT 0,
    created_count INT NOT NULL DEFAULT 0,
    updated_count INT NOT NULL DEFAULT 0,
    skipped_count INT NOT NULL DEFAULT 0,
    links_sent INT NOT NULL DEFAULT 0,
    uploaded_by_id BIGINT NOT NULL REFERENCES users(id),
    imported_by_id BIGINT REFERENCES users(id),
    imported_at TIMESTAMP,
    file_content BYTEA,
    error_report TEXT,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_staff_imports_created ON staff_imports(created_at DESC);

INSERT INTO permissions (name) VALUES ('STAFF_IMPORT') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'STAFF_IMPORT'
ON CONFLICT DO NOTHING;
