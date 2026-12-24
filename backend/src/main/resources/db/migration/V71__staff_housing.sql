-- Staff housing: a register of university quarters, staff applications on a points-ordered waiting list,
-- allocations (occupation and vacating), rent deducted through payroll, and maintenance requests from occupants.

CREATE TABLE housing_units (
    id BIGSERIAL PRIMARY KEY,
    estate VARCHAR(100) NOT NULL,
    block VARCHAR(50),
    unit_number VARCHAR(30) NOT NULL,
    unit_type VARCHAR(20) NOT NULL,
    min_grade INTEGER,
    max_grade INTEGER,
    monthly_rent NUMERIC(14, 2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    notes VARCHAR(1000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE UNIQUE INDEX uq_housing_units_address
    ON housing_units(LOWER(estate), LOWER(COALESCE(block, '')), LOWER(unit_number));
CREATE INDEX idx_housing_units_status ON housing_units(status);

CREATE TABLE housing_applications (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    preferred_type VARCHAR(20),
    preferred_estate VARCHAR(100),
    reason VARCHAR(1000),
    applied_on DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    closed_on DATE,
    closed_note VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_housing_applications_staff ON housing_applications(staff_profile_id);
-- One place on the waiting list per staff member.
CREATE UNIQUE INDEX uq_housing_applications_waiting ON housing_applications(staff_profile_id) WHERE status = 'WAITING';

CREATE TABLE housing_allocations (
    id BIGSERIAL PRIMARY KEY,
    unit_id BIGINT NOT NULL REFERENCES housing_units(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    application_id BIGINT REFERENCES housing_applications(id),
    occupied_on DATE NOT NULL,
    inventory_note VARCHAR(2000),
    allocated_by VARCHAR(255) NOT NULL,
    vacated_on DATE,
    vacate_condition VARCHAR(1000),
    damages_charge NUMERIC(14, 2),
    vacated_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_housing_allocations_staff ON housing_allocations(staff_profile_id, occupied_on);
CREATE INDEX idx_housing_allocations_unit ON housing_allocations(unit_id, occupied_on);
-- One occupant per unit, and one unit per staff member, at a time.
CREATE UNIQUE INDEX uq_housing_allocations_unit_open ON housing_allocations(unit_id) WHERE vacated_on IS NULL;
CREATE UNIQUE INDEX uq_housing_allocations_staff_open ON housing_allocations(staff_profile_id) WHERE vacated_on IS NULL;

-- Rent taken through a finalized payroll run: at most one charge per staff member per month.
CREATE TABLE housing_rent_charges (
    id BIGSERIAL PRIMARY KEY,
    allocation_id BIGINT NOT NULL REFERENCES housing_allocations(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    period VARCHAR(7) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    payroll_run_id BIGINT REFERENCES payroll_runs(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_housing_rent_charges_staff_period UNIQUE (staff_profile_id, period)
);
CREATE INDEX idx_housing_rent_charges_allocation ON housing_rent_charges(allocation_id);

CREATE TABLE housing_maintenance_requests (
    id BIGSERIAL PRIMARY KEY,
    allocation_id BIGINT NOT NULL REFERENCES housing_allocations(id),
    category VARCHAR(20) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    urgency VARCHAR(10) NOT NULL,
    photo_document_id BIGINT REFERENCES stored_documents(id),
    status VARCHAR(20) NOT NULL,
    scheduled_for DATE,
    officer_note VARCHAR(1000),
    completed_on DATE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_housing_maintenance_allocation ON housing_maintenance_requests(allocation_id);
CREATE INDEX idx_housing_maintenance_status ON housing_maintenance_requests(status);

INSERT INTO permissions (name) VALUES ('HOUSING_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'HOUSING_MANAGE'
ON CONFLICT DO NOTHING;
