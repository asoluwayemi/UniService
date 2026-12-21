-- University property: a register of items the university owns (laptops, phones, keys, vehicles, tools, furniture...),
-- who each item was issued to and when it came back, so exit clearance can see what a leaving staff member still holds.

CREATE TABLE property_items (
    id BIGSERIAL PRIMARY KEY,
    tag_number VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL,
    category VARCHAR(20) NOT NULL,
    serial_number VARCHAR(100),
    description VARCHAR(1000),
    item_condition VARCHAR(20) NOT NULL,
    location VARCHAR(150),
    org_unit_id BIGINT REFERENCES org_units(id),
    purchase_date DATE,
    purchase_value NUMERIC(14, 2),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_property_items_status ON property_items(status);

CREATE TABLE property_assignments (
    id BIGSERIAL PRIMARY KEY,
    item_id BIGINT NOT NULL REFERENCES property_items(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    issued_on DATE NOT NULL,
    condition_out VARCHAR(20) NOT NULL,
    expected_return_on DATE,
    issue_notes VARCHAR(1000),
    issued_by VARCHAR(255) NOT NULL,
    returned_on DATE,
    condition_in VARCHAR(20),
    return_outcome VARCHAR(20),
    return_notes VARCHAR(1000),
    received_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_property_assignments_item ON property_assignments(item_id, issued_on);
CREATE INDEX idx_property_assignments_staff ON property_assignments(staff_profile_id, issued_on);
-- An item can only be with one person at a time.
CREATE UNIQUE INDEX uq_property_assignments_open ON property_assignments(item_id) WHERE returned_on IS NULL;

INSERT INTO permissions (name) VALUES ('PROPERTY_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'PROPERTY_MANAGE'
ON CONFLICT DO NOTHING;
