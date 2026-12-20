-- Discipline & grievances: disciplinary cases (query, hearing, decision, appeal) and staff grievances (com.uniservice.discipline).

CREATE TABLE disciplinary_cases (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    category VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'QUERY_ISSUED',
    allegation VARCHAR(4000) NOT NULL,
    incident_date DATE NOT NULL,
    response_due_date DATE NOT NULL,
    staff_response VARCHAR(4000),
    responded_at TIMESTAMP,
    hearing_date DATE,
    panel VARCHAR(500),
    hearing_notes VARCHAR(4000),
    outcome VARCHAR(20),
    outcome_notes VARCHAR(4000),
    suspension_start DATE,
    suspension_end DATE,
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    appeal_text VARCHAR(4000),
    appealed_at TIMESTAMP,
    appeal_outcome VARCHAR(20),
    appeal_notes VARCHAR(2000),
    appeal_decided_by VARCHAR(255),
    appeal_decided_at TIMESTAMP,
    closed_by VARCHAR(255),
    closed_at TIMESTAMP,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE INDEX ix_disciplinary_cases_staff ON disciplinary_cases (staff_profile_id);
CREATE INDEX ix_disciplinary_cases_status ON disciplinary_cases (status);

CREATE TABLE grievances (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    category VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SUBMITTED',
    subject VARCHAR(200) NOT NULL,
    description VARCHAR(4000) NOT NULL,
    against_party VARCHAR(200),
    confidential BOOLEAN NOT NULL DEFAULT FALSE,
    assigned_to VARCHAR(255),
    resolution VARCHAR(4000),
    resolved_by VARCHAR(255),
    resolved_at TIMESTAMP,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE INDEX ix_grievances_staff ON grievances (staff_profile_id);
CREATE INDEX ix_grievances_status ON grievances (status);

INSERT INTO permissions (name) VALUES ('DISCIPLINE_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'DISCIPLINE_MANAGE'
ON CONFLICT DO NOTHING;
