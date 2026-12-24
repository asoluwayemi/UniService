-- Exit interviews. When a resignation, retirement or end of contract is approved, the leaver is invited to fill in a
-- confidential exit questionnaire before their last day. HR can also record an interview held in person. The unit,
-- staff category and separation type are copied at invitation so later moves do not change the trends. Individual
-- answers are read only with EXIT_INTERVIEW_VIEW; reports give totals and hide any group under five responses.

CREATE TABLE exit_interviews (
    id BIGSERIAL PRIMARY KEY,
    separation_request_id BIGINT NOT NULL UNIQUE REFERENCES separation_requests(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    org_unit_id BIGINT REFERENCES org_units(id),
    unit_name VARCHAR(200),
    staff_category VARCHAR(20),
    separation_type VARCHAR(30) NOT NULL,
    last_working_day DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    invited_at TIMESTAMP NOT NULL,
    submitted_at TIMESTAMP,
    main_reason VARCHAR(30),
    rating_job_satisfaction INTEGER,
    rating_supervisor INTEGER,
    rating_pay INTEGER,
    rating_training INTEGER,
    rating_facilities INTEGER,
    would_return BOOLEAN,
    would_recommend BOOLEAN,
    comments TEXT,
    interviewer VARCHAR(200),
    interview_date DATE,
    interview_notes TEXT,
    interview_recorded_by VARCHAR(255),
    interview_recorded_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_exit_interviews_status ON exit_interviews(status);
CREATE INDEX idx_exit_interviews_staff ON exit_interviews(staff_profile_id);

-- The other reasons ticked besides the main one.
CREATE TABLE exit_interview_reasons (
    exit_interview_id BIGINT NOT NULL REFERENCES exit_interviews(id) ON DELETE CASCADE,
    reason VARCHAR(30) NOT NULL,
    PRIMARY KEY (exit_interview_id, reason)
);

INSERT INTO permissions (name) VALUES ('EXIT_INTERVIEW_VIEW') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'EXIT_INTERVIEW_VIEW'
ON CONFLICT DO NOTHING;
