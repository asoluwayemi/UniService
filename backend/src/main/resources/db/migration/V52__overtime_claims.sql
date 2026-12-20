-- Overtime claims by non-academic staff, approved by the head of unit and paid through payroll.

-- One row: the rates and monthly cap HR sets.
CREATE TABLE overtime_settings (
    id BIGSERIAL PRIMARY KEY,
    weekday_multiplier NUMERIC(4,2) NOT NULL CHECK (weekday_multiplier > 0),
    weekend_multiplier NUMERIC(4,2) NOT NULL CHECK (weekend_multiplier > 0),
    holiday_multiplier NUMERIC(4,2) NOT NULL CHECK (holiday_multiplier > 0),
    monthly_cap_hours NUMERIC(6,2) NOT NULL CHECK (monthly_cap_hours > 0),
    -- Monthly basic pay divided by this gives the hourly basic pay.
    standard_monthly_hours NUMERIC(6,2) NOT NULL CHECK (standard_monthly_hours > 0),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
INSERT INTO overtime_settings (weekday_multiplier, weekend_multiplier, holiday_multiplier, monthly_cap_hours,
                               standard_monthly_hours, created_at, updated_at, created_by, updated_by)
VALUES (1.50, 2.00, 2.00, 40.00, 176.00, NOW(), NOW(), 'system', 'system');

CREATE TABLE overtime_claims (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    work_date DATE NOT NULL,
    start_time TIME,
    end_time TIME,
    hours NUMERIC(5,2) NOT NULL CHECK (hours > 0 AND hours <= 24),
    day_type VARCHAR(20) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    decided_by_id BIGINT REFERENCES users(id),
    decision_comment VARCHAR(1000),
    decided_at TIMESTAMP,
    -- Filled in when the payroll run that paid the claim is finalized.
    payroll_run_id BIGINT REFERENCES payroll_runs(id),
    payslip_id BIGINT REFERENCES payslips(id),
    paid_period VARCHAR(7),
    paid_amount NUMERIC(14,2),
    paid_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_overtime_claims_staff ON overtime_claims(staff_profile_id, work_date);
CREATE INDEX idx_overtime_claims_status ON overtime_claims(status);
