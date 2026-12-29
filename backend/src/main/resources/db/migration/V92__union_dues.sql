-- Union dues & check-off: staff unions (which staff categories each covers), dues rates with effective months so a
-- rate change keeps history, staff membership (one union at a time, join and exit dates), and the dues each finalized
-- payroll run deducted, which the monthly remittance report pays over to the union.

CREATE TABLE staff_unions (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(20) NOT NULL,
    name VARCHAR(150) NOT NULL,
    -- Comma-separated staff categories the union covers, e.g. ACADEMIC or NON_ACADEMIC.
    covered_categories VARCHAR(100) NOT NULL,
    remittance_details VARCHAR(255),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE UNIQUE INDEX uq_staff_unions_code ON staff_unions(LOWER(code));

CREATE TABLE union_dues_rates (
    id BIGSERIAL PRIMARY KEY,
    union_id BIGINT NOT NULL REFERENCES staff_unions(id),
    -- PERCENT_OF_BASIC: rate is a percentage of monthly basic salary. FIXED: rate is a monthly amount.
    calc_mode VARCHAR(20) NOT NULL,
    rate NUMERIC(14, 4) NOT NULL,
    -- First payroll month (yyyy-MM) the rate applies to; it applies until a later rate takes over.
    effective_from VARCHAR(7) NOT NULL,
    note VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE UNIQUE INDEX uq_union_dues_rates_month ON union_dues_rates(union_id, effective_from);

CREATE TABLE union_memberships (
    id BIGSERIAL PRIMARY KEY,
    union_id BIGINT NOT NULL REFERENCES staff_unions(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    join_date DATE NOT NULL,
    -- Last day of membership; null while the staff member is still a member.
    exit_date DATE,
    exit_reason VARCHAR(255),
    note VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_union_memberships_staff ON union_memberships(staff_profile_id);
CREATE INDEX idx_union_memberships_union ON union_memberships(union_id);
-- One current membership per staff member.
CREATE UNIQUE INDEX uq_union_memberships_open ON union_memberships(staff_profile_id) WHERE exit_date IS NULL;

-- Dues deducted by finalized payroll runs, one row per membership per month.
CREATE TABLE union_dues_deductions (
    id BIGSERIAL PRIMARY KEY,
    membership_id BIGINT NOT NULL REFERENCES union_memberships(id),
    union_id BIGINT NOT NULL REFERENCES staff_unions(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    period VARCHAR(7) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    basic NUMERIC(14, 2),
    rate_description VARCHAR(100),
    payroll_run_id BIGINT REFERENCES payroll_runs(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE UNIQUE INDEX uq_union_dues_deductions_month ON union_dues_deductions(membership_id, period);
CREATE INDEX idx_union_dues_deductions_period ON union_dues_deductions(period, union_id);

-- The four campus unions. Rates are a starting point for HR/payroll to confirm and edit.
INSERT INTO staff_unions (code, name, covered_categories, active, created_at, updated_at, created_by, updated_by) VALUES
    ('ASUU', 'Academic Staff Union of Universities', 'ACADEMIC', TRUE, NOW(), NOW(), 'system', 'system'),
    ('SSANU', 'Senior Staff Association of Nigerian Universities', 'NON_ACADEMIC', TRUE, NOW(), NOW(), 'system', 'system'),
    ('NASU', 'Non-Academic Staff Union of Educational and Associated Institutions', 'NON_ACADEMIC', TRUE, NOW(), NOW(), 'system', 'system'),
    ('NAAT', 'National Association of Academic Technologists', 'NON_ACADEMIC', TRUE, NOW(), NOW(), 'system', 'system')
ON CONFLICT DO NOTHING;

INSERT INTO union_dues_rates (union_id, calc_mode, rate, effective_from, note, created_at, updated_at, created_by, updated_by)
SELECT u.id, 'PERCENT_OF_BASIC', 1, '2026-01', 'Starting rate, to be confirmed', NOW(), NOW(), 'system', 'system'
FROM staff_unions u WHERE u.code IN ('ASUU', 'SSANU', 'NASU', 'NAAT')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('UNION_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'UNION_MANAGE'
ON CONFLICT DO NOTHING;
