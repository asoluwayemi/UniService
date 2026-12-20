-- Long-service awards: the service milestones HR celebrates (10, 15, 20... years, changeable by HR) and the award
-- presented to each member of staff at each milestone, at most one per person per milestone.

CREATE TABLE long_service_milestones (
    id BIGSERIAL PRIMARY KEY,
    years INT NOT NULL UNIQUE CHECK (years BETWEEN 1 AND 60),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

INSERT INTO long_service_milestones (years, created_at, updated_at)
VALUES (10, now(), now()), (15, now(), now()), (20, now(), now()), (25, now(), now()), (30, now(), now()), (35, now(), now());

CREATE TABLE long_service_awards (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    milestone_years INT NOT NULL,
    service_start_date DATE NOT NULL,
    milestone_date DATE NOT NULL,
    date_presented DATE NOT NULL,
    award_type VARCHAR(20) NOT NULL,
    description VARCHAR(300),
    cash_amount NUMERIC(14, 2),
    ceremony_name VARCHAR(200),
    notes VARCHAR(1000),
    signatory_name VARCHAR(150) NOT NULL,
    signatory_title VARCHAR(150) NOT NULL,
    recorded_by VARCHAR(255) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_long_service_award UNIQUE (staff_profile_id, milestone_years)
);
CREATE INDEX idx_long_service_awards_presented ON long_service_awards(date_presented);

INSERT INTO permissions (name) VALUES ('AWARD_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'AWARD_MANAGE'
ON CONFLICT DO NOTHING;
