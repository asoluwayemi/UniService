-- Pensions & benefits: contributory pension (rates, PFA and RSA PIN per staff), benefit plans and enrolments,
-- gratuity formula, and employer contributions recorded on payslips (com.uniservice.benefits).

CREATE TABLE pension_settings (
    id BIGSERIAL PRIMARY KEY,
    employee_rate NUMERIC(5,2) NOT NULL,
    employer_rate NUMERIC(5,2) NOT NULL,
    basis VARCHAR(30) NOT NULL,
    gratuity_months_per_year NUMERIC(5,2) NOT NULL,
    gratuity_min_years INTEGER NOT NULL,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

-- Contributory Pension Scheme minimums (Pension Reform Act 2014): 8% employee, 10% employer of monthly emoluments.
INSERT INTO pension_settings (employee_rate, employer_rate, basis, gratuity_months_per_year, gratuity_min_years, created_at, updated_at, created_by, updated_by)
VALUES (8.00, 10.00, 'BASIC_AND_ALLOWANCES', 1.00, 5, NOW(), NOW(), 'system', 'system');

CREATE TABLE pension_accounts (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL UNIQUE REFERENCES staff_profiles(id),
    pfa_name VARCHAR(150),
    rsa_pin VARCHAR(30),
    exempt BOOLEAN NOT NULL DEFAULT FALSE,
    exemption_reason VARCHAR(500),
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE TABLE benefit_plans (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    benefit_type VARCHAR(30) NOT NULL,
    provider VARCHAR(150),
    description VARCHAR(1000),
    employee_monthly_cost NUMERIC(14,2) NOT NULL DEFAULT 0,
    employer_monthly_cost NUMERIC(14,2) NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE TABLE benefit_enrollments (
    id BIGSERIAL PRIMARY KEY,
    plan_id BIGINT NOT NULL REFERENCES benefit_plans(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    dependants INTEGER NOT NULL DEFAULT 0,
    start_date DATE NOT NULL,
    end_date DATE,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255),
    CONSTRAINT ck_benefit_enrollments_dates CHECK (end_date IS NULL OR end_date >= start_date)
);

CREATE INDEX ix_benefit_enrollments_staff ON benefit_enrollments (staff_profile_id);
CREATE INDEX ix_benefit_enrollments_plan ON benefit_enrollments (plan_id);

ALTER TABLE payslips ADD COLUMN pension_employee NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE payslips ADD COLUMN pension_employer NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE payslips ADD COLUMN benefits_employer NUMERIC(14,2) NOT NULL DEFAULT 0;

INSERT INTO permissions (name) VALUES ('BENEFITS_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'FINANCE_OFFICER', 'SYSTEM_ADMIN') AND p.name = 'BENEFITS_MANAGE'
ON CONFLICT DO NOTHING;
