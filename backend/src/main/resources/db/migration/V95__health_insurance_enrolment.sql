-- Health insurance (NHIS/HMO) enrolment, built on the medical module's enrolments (V59).
-- HR keeps the schemes (premium, employer/employee share, dependant limit, provider-change rule) and the accredited
-- providers. Staff enrol themselves and their dependants and choose a primary provider; a change of provider goes to
-- HR for approval. HR records the card number of each person once the HMO issues it. The staff share of the premium
-- is deducted through payroll.

CREATE TABLE health_schemes (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL UNIQUE,
    scheme_type VARCHAR(20) NOT NULL,
    hmo_name VARCHAR(200),
    plan VARCHAR(100),
    description VARCHAR(1000),
    premium_basis VARCHAR(20) NOT NULL,
    premium_value NUMERIC(14,4) NOT NULL,
    employee_share_percent NUMERIC(5,2) NOT NULL,
    max_spouses INT NOT NULL DEFAULT 1,
    max_children INT NOT NULL DEFAULT 4,
    max_child_age INT,
    max_other_dependants INT NOT NULL DEFAULT 0,
    provider_change_months INT NOT NULL DEFAULT 12,
    effective_from DATE NOT NULL,
    effective_to DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE health_providers (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    provider_type VARCHAR(20) NOT NULL,
    address VARCHAR(500),
    city VARCHAR(100),
    phone VARCHAR(50),
    accreditation_code VARCHAR(100),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

-- Which providers are accredited under which scheme.
CREATE TABLE health_scheme_providers (
    scheme_id BIGINT NOT NULL REFERENCES health_schemes(id) ON DELETE CASCADE,
    provider_id BIGINT NOT NULL REFERENCES health_providers(id) ON DELETE CASCADE,
    PRIMARY KEY (scheme_id, provider_id)
);

-- Enrolments made by staff have no card number until the HMO issues one.
ALTER TABLE health_insurance_enrolments ALTER COLUMN membership_number DROP NOT NULL;
ALTER TABLE health_insurance_enrolments ADD COLUMN health_scheme_id BIGINT REFERENCES health_schemes(id);
ALTER TABLE health_insurance_enrolments ADD COLUMN primary_provider_id BIGINT REFERENCES health_providers(id);
ALTER TABLE health_insurance_enrolments ADD COLUMN provider_since DATE;
ALTER TABLE health_insurance_enrolments ADD COLUMN self_enrolled BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX idx_hi_enrolments_scheme ON health_insurance_enrolments(health_scheme_id);
CREATE INDEX idx_hi_enrolments_provider ON health_insurance_enrolments(primary_provider_id);

ALTER TABLE insurance_dependants ADD COLUMN card_number VARCHAR(100);

CREATE TABLE provider_change_requests (
    id BIGSERIAL PRIMARY KEY,
    enrolment_id BIGINT NOT NULL REFERENCES health_insurance_enrolments(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    from_provider_id BIGINT REFERENCES health_providers(id),
    to_provider_id BIGINT NOT NULL REFERENCES health_providers(id),
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL,
    decision_comment VARCHAR(500),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_provider_changes_status ON provider_change_requests(status, created_at);
CREATE INDEX idx_provider_changes_staff ON provider_change_requests(staff_profile_id, created_at);

INSERT INTO permissions (name) VALUES ('HEALTH_INSURANCE_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'HEALTH_INSURANCE_MANAGE'
ON CONFLICT DO NOTHING;
