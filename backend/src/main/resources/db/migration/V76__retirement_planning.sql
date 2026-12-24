-- Pension & retirement planning. The retirement date itself is worked out by the retirement rule (app.retirement.*);
-- these tables hold what staff tick off on their pre-retirement checklist and which 12 / 6 / 3 month notices have gone
-- out. PFA and RSA PIN stay on pension_accounts (benefits); contributions come from finalised payslips.

CREATE TABLE retirement_checklist_entries (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    item VARCHAR(40) NOT NULL,
    done BOOLEAN NOT NULL DEFAULT FALSE,
    done_at TIMESTAMP,
    staff_document_id BIGINT REFERENCES staff_documents(id) ON DELETE SET NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (staff_profile_id, item)
);

CREATE TABLE retirement_notices (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    retirement_date DATE NOT NULL,
    months_before INT NOT NULL,
    sent BOOLEAN NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (staff_profile_id, retirement_date, months_before)
);

-- Retirement notices used to be sent once, 12 months ahead, by the tenure job. Count those as the 12 month milestone
-- so nobody is told twice.
INSERT INTO retirement_notices (staff_profile_id, retirement_date, months_before, sent, created_at, updated_at, created_by, updated_by)
SELECT DISTINCT staff_profile_id, new_date, 12, TRUE, NOW(), NOW(), 'system', 'system'
FROM tenure_events
WHERE event_type = 'RETIREMENT_NOTICE' AND new_date IS NOT NULL
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('RETIREMENT_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'RETIREMENT_MANAGE'
ON CONFLICT DO NOTHING;
