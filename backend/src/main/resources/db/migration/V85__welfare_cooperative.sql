-- Staff cooperative societies (membership, monthly savings and entrance fee through payroll, savings statement,
-- member requests, cooperative loans with guarantors) and staff welfare grants (requests, amounts per type, payment).

CREATE TABLE cooperative_societies (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    registration_number VARCHAR(60),
    monthly_minimum NUMERIC(14, 2) NOT NULL,
    entrance_fee NUMERIC(14, 2) NOT NULL DEFAULT 0,
    loan_multiple NUMERIC(5, 2) NOT NULL DEFAULT 2,
    max_loan_months INTEGER NOT NULL DEFAULT 24,
    loan_interest_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    guarantors_required INTEGER NOT NULL DEFAULT 2,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE UNIQUE INDEX uq_cooperative_societies_name ON cooperative_societies(LOWER(name));

CREATE TABLE cooperative_memberships (
    id BIGSERIAL PRIMARY KEY,
    society_id BIGINT NOT NULL REFERENCES cooperative_societies(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    monthly_amount NUMERIC(14, 2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    applied_on DATE NOT NULL,
    start_period VARCHAR(7),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    decision_note VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_cooperative_memberships_staff ON cooperative_memberships(staff_profile_id);
CREATE INDEX idx_cooperative_memberships_society ON cooperative_memberships(society_id, status);
-- One open application or membership per staff member per society.
CREATE UNIQUE INDEX uq_cooperative_memberships_open ON cooperative_memberships(society_id, staff_profile_id)
    WHERE status IN ('APPLIED', 'ACTIVE');

-- Member requests: change of monthly savings, or withdrawal of part of the savings (paid outside payroll).
CREATE TABLE cooperative_requests (
    id BIGSERIAL PRIMARY KEY,
    membership_id BIGINT NOT NULL REFERENCES cooperative_memberships(id),
    kind VARCHAR(20) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    reason VARCHAR(500),
    status VARCHAR(20) NOT NULL,
    effective_period VARCHAR(7),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    decision_note VARCHAR(500),
    paid_on DATE,
    payment_reference VARCHAR(100),
    paid_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_cooperative_requests_membership ON cooperative_requests(membership_id);
CREATE INDEX idx_cooperative_requests_status ON cooperative_requests(status);

-- The savings statement: entrance fee and monthly savings from finalized payroll runs, and withdrawals paid out.
CREATE TABLE cooperative_ledger_entries (
    id BIGSERIAL PRIMARY KEY,
    membership_id BIGINT NOT NULL REFERENCES cooperative_memberships(id),
    entry_type VARCHAR(20) NOT NULL,
    period VARCHAR(7),
    entry_date DATE NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    payroll_run_id BIGINT REFERENCES payroll_runs(id),
    request_id BIGINT REFERENCES cooperative_requests(id),
    note VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_cooperative_ledger_membership ON cooperative_ledger_entries(membership_id, entry_date);
CREATE INDEX idx_cooperative_ledger_period ON cooperative_ledger_entries(period);
-- Savings at most once a month, and the entrance fee once, per membership.
CREATE UNIQUE INDEX uq_cooperative_ledger_savings ON cooperative_ledger_entries(membership_id, period)
    WHERE entry_type = 'SAVINGS';
CREATE UNIQUE INDEX uq_cooperative_ledger_fee ON cooperative_ledger_entries(membership_id)
    WHERE entry_type = 'ENTRANCE_FEE';

CREATE TABLE cooperative_loans (
    id BIGSERIAL PRIMARY KEY,
    membership_id BIGINT NOT NULL REFERENCES cooperative_memberships(id),
    principal NUMERIC(14, 2) NOT NULL,
    interest_rate NUMERIC(5, 2) NOT NULL DEFAULT 0,
    total_repayable NUMERIC(14, 2) NOT NULL,
    months INTEGER NOT NULL,
    installment NUMERIC(14, 2) NOT NULL,
    start_period VARCHAR(7),
    purpose VARCHAR(500) NOT NULL,
    status VARCHAR(30) NOT NULL,
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    decision_note VARCHAR(500),
    completed_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_cooperative_loans_membership ON cooperative_loans(membership_id);
CREATE INDEX idx_cooperative_loans_status ON cooperative_loans(status);

CREATE TABLE cooperative_loan_guarantors (
    id BIGSERIAL PRIMARY KEY,
    loan_id BIGINT NOT NULL REFERENCES cooperative_loans(id),
    membership_id BIGINT NOT NULL REFERENCES cooperative_memberships(id),
    status VARCHAR(20) NOT NULL,
    responded_at TIMESTAMP,
    note VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_cooperative_loan_guarantors UNIQUE (loan_id, membership_id)
);
CREATE INDEX idx_cooperative_loan_guarantors_member ON cooperative_loan_guarantors(membership_id, status);

CREATE TABLE cooperative_loan_repayments (
    id BIGSERIAL PRIMARY KEY,
    loan_id BIGINT NOT NULL REFERENCES cooperative_loans(id),
    amount NUMERIC(14, 2) NOT NULL,
    source VARCHAR(20) NOT NULL,
    period VARCHAR(7),
    paid_on DATE NOT NULL,
    payroll_run_id BIGINT REFERENCES payroll_runs(id),
    note VARCHAR(255),
    recorded_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_cooperative_loan_repayments_loan ON cooperative_loan_repayments(loan_id);
CREATE UNIQUE INDEX uq_cooperative_loan_repayments_payroll ON cooperative_loan_repayments(loan_id, period)
    WHERE source = 'PAYROLL';

-- Welfare: the amount HR pays for each kind of event, and staff requests.
CREATE TABLE welfare_amounts (
    id BIGSERIAL PRIMARY KEY,
    welfare_type VARCHAR(30) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_welfare_amounts_type UNIQUE (welfare_type)
);

CREATE TABLE welfare_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    welfare_type VARCHAR(30) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    document_id BIGINT REFERENCES stored_documents(id),
    raised_by VARCHAR(255) NOT NULL,
    raised_by_hr BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL,
    amount NUMERIC(14, 2),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    decision_note VARCHAR(500),
    paid_on DATE,
    payment_reference VARCHAR(100),
    paid_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_welfare_requests_staff ON welfare_requests(staff_profile_id);
CREATE INDEX idx_welfare_requests_status ON welfare_requests(status);

INSERT INTO permissions (name) VALUES ('COOPERATIVE_MANAGE') ON CONFLICT DO NOTHING;
INSERT INTO permissions (name) VALUES ('WELFARE_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name IN ('COOPERATIVE_MANAGE', 'WELFARE_MANAGE')
ON CONFLICT DO NOTHING;
