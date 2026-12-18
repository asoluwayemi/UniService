-- Staff loans and salary advances repaid through payroll, plus standing deductions such as cooperative savings.

-- Lets a module recognise its own payslip lines (e.g. LOAN:12) when a payroll run is finalized.
ALTER TABLE payslip_lines ADD COLUMN reference VARCHAR(50);

CREATE TABLE staff_loans (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    kind VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL,
    principal NUMERIC(14,2) NOT NULL CHECK (principal > 0),
    interest_rate NUMERIC(5,2) NOT NULL DEFAULT 0,
    total_repayable NUMERIC(14,2) NOT NULL,
    months INTEGER NOT NULL CHECK (months BETWEEN 1 AND 120),
    installment NUMERIC(14,2) NOT NULL,
    start_period VARCHAR(7),
    purpose VARCHAR(1000),
    decision_comment VARCHAR(1000),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    completed_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_staff_loans_staff ON staff_loans(staff_profile_id, created_at);
CREATE INDEX idx_staff_loans_status ON staff_loans(status);

CREATE TABLE loan_repayments (
    id BIGSERIAL PRIMARY KEY,
    loan_id BIGINT NOT NULL REFERENCES staff_loans(id),
    amount NUMERIC(14,2) NOT NULL CHECK (amount > 0),
    source VARCHAR(20) NOT NULL,
    period VARCHAR(7),
    paid_on DATE NOT NULL,
    note VARCHAR(500),
    recorded_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_loan_repayments_loan ON loan_repayments(loan_id, paid_on);
-- A payroll month repays a loan once.
CREATE UNIQUE INDEX uq_loan_repayments_payroll ON loan_repayments(loan_id, period) WHERE source = 'PAYROLL';

CREATE TABLE standing_deductions (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    name VARCHAR(100) NOT NULL,
    monthly_amount NUMERIC(14,2) NOT NULL CHECK (monthly_amount > 0),
    start_period VARCHAR(7) NOT NULL,
    end_period VARCHAR(7),
    note VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_standing_deductions_staff ON standing_deductions(staff_profile_id);
