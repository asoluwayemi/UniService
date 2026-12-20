-- Exit & offboarding: separation requests, exit clearance checklist and final settlement (com.uniservice.separation).

CREATE TABLE separation_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    separation_type VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED',
    reason VARCHAR(2000),
    last_working_day DATE NOT NULL,
    initiated_by_hr BOOLEAN NOT NULL DEFAULT FALSE,
    reviewed_by VARCHAR(255),
    reviewed_at TIMESTAMP,
    review_comment VARCHAR(1000),
    exit_interview_notes VARCHAR(4000),
    settlement_amount NUMERIC(14,2),
    settlement_notes VARCHAR(2000),
    completed_by VARCHAR(255),
    completed_at TIMESTAMP,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE INDEX ix_separation_requests_staff ON separation_requests (staff_profile_id);
CREATE INDEX ix_separation_requests_status ON separation_requests (status);

CREATE TABLE exit_clearance_tasks (
    id BIGSERIAL PRIMARY KEY,
    separation_request_id BIGINT NOT NULL REFERENCES separation_requests(id),
    title VARCHAR(200) NOT NULL,
    department VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    notes VARCHAR(1000),
    completed_by VARCHAR(255),
    completed_at TIMESTAMP,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE INDEX ix_exit_clearance_tasks_request ON exit_clearance_tasks (separation_request_id);

INSERT INTO permissions (name) VALUES ('SEPARATION_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'SEPARATION_MANAGE'
ON CONFLICT DO NOTHING;
