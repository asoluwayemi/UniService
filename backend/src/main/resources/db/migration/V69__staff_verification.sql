-- Staff verification exercises (headcount audits). HR opens an exercise for all serving staff, chosen units (with
-- their sub-units) or a staff category. Each staff member confirms or corrects their key details and confirms their
-- documents are on file; corrections go through profile_change_requests, never straight onto the record. HR accepts
-- or queries each submission. Staff who have not verified by the close date can have their salary held: payroll
-- leaves them out of a run while an unlifted hold exists, and accepting their verification lifts it.

CREATE TABLE verification_exercises (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    instructions TEXT,
    audience_category VARCHAR(20),
    opens_on DATE NOT NULL,
    closes_on DATE NOT NULL,
    -- Comma-separated document types (documents.DocumentType) staff must have on file.
    required_documents VARCHAR(300),
    status VARCHAR(20) NOT NULL,
    opened_at TIMESTAMP,
    opened_by VARCHAR(255),
    open_notice_sent_at TIMESTAMP,
    closing_reminder_sent_at TIMESTAMP,
    closed_at TIMESTAMP,
    closed_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_verification_exercises_status ON verification_exercises(status, closes_on);

CREATE TABLE verification_exercise_units (
    exercise_id BIGINT NOT NULL REFERENCES verification_exercises(id) ON DELETE CASCADE,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    PRIMARY KEY (exercise_id, org_unit_id)
);

CREATE TABLE verification_submissions (
    id BIGSERIAL PRIMARY KEY,
    exercise_id BIGINT NOT NULL REFERENCES verification_exercises(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    status VARCHAR(20) NOT NULL,
    submitted_at TIMESTAMP NOT NULL,
    -- The details as the staff member saw and confirmed them (JSON), and what they asked to correct (JSON).
    confirmed_details VARCHAR(2000),
    corrections VARCHAR(2000),
    -- Comma-separated ids of the profile change requests the corrections became.
    change_request_ids VARCHAR(300),
    documents_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    missing_documents VARCHAR(300),
    staff_note VARCHAR(1000),
    query_note VARCHAR(1000),
    queried_at TIMESTAMP,
    queried_by VARCHAR(255),
    accepted_at TIMESTAMP,
    accepted_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (exercise_id, staff_profile_id)
);
CREATE INDEX idx_verification_submissions_staff ON verification_submissions(staff_profile_id);

CREATE TABLE salary_holds (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    exercise_id BIGINT REFERENCES verification_exercises(id),
    reason VARCHAR(500) NOT NULL,
    placed_at TIMESTAMP NOT NULL,
    placed_by VARCHAR(255) NOT NULL,
    lifted_at TIMESTAMP,
    lifted_by VARCHAR(255),
    lift_note VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_salary_holds_staff ON salary_holds(staff_profile_id, lifted_at);
CREATE UNIQUE INDEX uq_salary_holds_active ON salary_holds(staff_profile_id) WHERE lifted_at IS NULL;

-- Payroll records who it left out of a run because of a hold, and why.
ALTER TABLE payroll_runs ADD COLUMN held_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE payroll_runs ADD COLUMN held_staff TEXT;

INSERT INTO permissions (name) VALUES ('VERIFICATION_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'VERIFICATION_MANAGE'
ON CONFLICT DO NOTHING;
