-- Workforce analytics dashboard. A read-only MANAGEMENT role (e.g. the Vice-Chancellor and the Registrar), the
-- ANALYTICS_VIEW permission for it and for HR, and PAYROLL_VIEW, which lets a viewer see the pay charts (payroll and
-- overtime cost) without being able to run payroll. Indexes for the grouped queries behind the charts.

INSERT INTO roles (name, description) VALUES
    ('MANAGEMENT', 'University management (e.g. Vice-Chancellor, Registrar): read-only workforce analytics')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('ANALYTICS_VIEW') ON CONFLICT DO NOTHING;
INSERT INTO permissions (name) VALUES ('PAYROLL_VIEW') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN', 'MANAGEMENT') AND p.name = 'ANALYTICS_VIEW'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('FINANCE_OFFICER', 'SYSTEM_ADMIN', 'MANAGEMENT') AND p.name = 'PAYROLL_VIEW'
ON CONFLICT DO NOTHING;

CREATE INDEX IF NOT EXISTS idx_staff_profiles_org_unit ON staff_profiles (org_unit_id);
CREATE INDEX IF NOT EXISTS idx_staff_profiles_status_unit ON staff_profiles (employment_status, org_unit_id);
CREATE INDEX IF NOT EXISTS idx_separation_requests_status_staff ON separation_requests (status, staff_profile_id, last_working_day);
CREATE INDEX IF NOT EXISTS idx_leave_requests_status_start ON leave_requests (status, start_date);
CREATE INDEX IF NOT EXISTS idx_overtime_claims_status_period ON overtime_claims (status, paid_period);
CREATE INDEX IF NOT EXISTS idx_academic_qualifications_staff ON academic_qualifications (staff_profile_id);
