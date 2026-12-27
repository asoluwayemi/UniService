-- Audit-ready reports pack: nominal roll, staff strength, NUC academic staff return, movements, leave and training.
-- Read-only reports; downloads are written to the audit log. No tables needed.
INSERT INTO permissions (name) VALUES ('REPORTS_PACK') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'REPORTS_PACK'
ON CONFLICT DO NOTHING;
