-- Payroll: salary scales, allowance/deduction components, monthly runs and payslips (com.uniservice.payroll).

CREATE TABLE salary_scales (
    id BIGSERIAL PRIMARY KEY,
    grade_level INT NOT NULL,
    grade_step INT NOT NULL,
    annual_basic NUMERIC(14,2) NOT NULL,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255),
    CONSTRAINT uq_salary_scales_grade UNIQUE (grade_level, grade_step)
);

CREATE TABLE pay_components (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    component_type VARCHAR(20) NOT NULL,
    calc_mode VARCHAR(20) NOT NULL,
    value NUMERIC(14,4) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE TABLE payroll_runs (
    id BIGSERIAL PRIMARY KEY,
    period VARCHAR(7) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    staff_count INT NOT NULL DEFAULT 0,
    skipped_count INT NOT NULL DEFAULT 0,
    total_gross NUMERIC(16,2) NOT NULL DEFAULT 0,
    total_deductions NUMERIC(16,2) NOT NULL DEFAULT 0,
    total_net NUMERIC(16,2) NOT NULL DEFAULT 0,
    finalized_by VARCHAR(255),
    finalized_at TIMESTAMP,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE TABLE payslips (
    id BIGSERIAL PRIMARY KEY,
    run_id BIGINT NOT NULL REFERENCES payroll_runs(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    basic NUMERIC(14,2) NOT NULL,
    gross NUMERIC(14,2) NOT NULL,
    total_deductions NUMERIC(14,2) NOT NULL,
    net NUMERIC(14,2) NOT NULL,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255),
    CONSTRAINT uq_payslips_run_staff UNIQUE (run_id, staff_profile_id)
);

CREATE TABLE payslip_lines (
    id BIGSERIAL PRIMARY KEY,
    payslip_id BIGINT NOT NULL REFERENCES payslips(id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    component_type VARCHAR(20) NOT NULL,
    amount NUMERIC(14,2) NOT NULL,
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

INSERT INTO permissions (name) VALUES ('PAYROLL_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('FINANCE_OFFICER', 'SYSTEM_ADMIN') AND p.name = 'PAYROLL_MANAGE'
ON CONFLICT DO NOTHING;
