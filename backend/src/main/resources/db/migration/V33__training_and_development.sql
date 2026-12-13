-- Training & development: programmes, staff requests and nominations, attendance, feedback (com.uniservice.training).

CREATE TABLE training_programs (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    training_type VARCHAR(30) NOT NULL,
    provider VARCHAR(200),
    description VARCHAR(2000),
    location VARCHAR(200),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    duration_hours INTEGER NOT NULL,
    capacity INTEGER,
    cost_per_participant NUMERIC(14,2),
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255),
    CONSTRAINT ck_training_programs_dates CHECK (end_date >= start_date)
);

CREATE INDEX ix_training_programs_status_start ON training_programs (status, start_date);

CREATE TABLE training_enrollments (
    id BIGSERIAL PRIMARY KEY,
    program_id BIGINT NOT NULL REFERENCES training_programs(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    status VARCHAR(20) NOT NULL DEFAULT 'REQUESTED',
    nominated_by_hr BOOLEAN NOT NULL DEFAULT FALSE,
    justification VARCHAR(1000),
    reviewed_by VARCHAR(255),
    reviewed_at TIMESTAMP,
    review_comment VARCHAR(1000),
    certificate_number VARCHAR(100),
    attendance_recorded_by VARCHAR(255),
    attendance_recorded_at TIMESTAMP,
    rating INTEGER,
    feedback VARCHAR(2000),
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255),
    CONSTRAINT ck_training_enrollments_rating CHECK (rating IS NULL OR rating BETWEEN 1 AND 5)
);

CREATE INDEX ix_training_enrollments_program ON training_enrollments (program_id);
CREATE INDEX ix_training_enrollments_staff ON training_enrollments (staff_profile_id);

INSERT INTO permissions (name) VALUES ('TRAINING_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'TRAINING_MANAGE'
ON CONFLICT DO NOTHING;
