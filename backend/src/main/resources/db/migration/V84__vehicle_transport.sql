-- Vehicle & transport requests. The transport officer (TRANSPORT_MANAGE) keeps the fleet (vehicles, optionally linked
-- to their entry on the property register, and drivers, who are staff members) and assigns a vehicle and driver to
-- each approved request. Staff ask for transport, optionally for an approved duty-travel request (which then skips the
-- head of unit, who has already approved the trip). Drivers log odometer readings, actual times and fuel bought; the
-- officer keeps a maintenance log per vehicle with service reminders by distance or months.

CREATE TABLE transport_vehicles (
    id BIGSERIAL PRIMARY KEY,
    plate_number VARCHAR(20) NOT NULL UNIQUE,
    make VARCHAR(60) NOT NULL,
    model VARCHAR(60) NOT NULL,
    vehicle_type VARCHAR(20) NOT NULL,
    seats INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    property_item_id BIGINT UNIQUE REFERENCES property_items(id),
    insurance_expiry DATE,
    roadworthiness_expiry DATE,
    odometer_km INT NOT NULL DEFAULT 0,
    service_interval_km INT,
    service_interval_months INT,
    last_service_date DATE,
    last_service_odometer_km INT,
    notes VARCHAR(1000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE transport_drivers (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL UNIQUE REFERENCES staff_profiles(id),
    licence_number VARCHAR(40) NOT NULL,
    licence_expiry DATE NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE transport_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    travel_request_id BIGINT REFERENCES travel_requests(id),
    purpose VARCHAR(500) NOT NULL,
    pickup VARCHAR(200) NOT NULL,
    destination VARCHAR(200) NOT NULL,
    depart_at TIMESTAMP NOT NULL,
    return_at TIMESTAMP NOT NULL,
    passengers INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    head_approver_id BIGINT REFERENCES users(id),
    head_decided_by VARCHAR(255),
    head_decided_at TIMESTAMP,
    head_comment VARCHAR(1000),
    officer_decided_by VARCHAR(255),
    officer_decided_at TIMESTAMP,
    officer_comment VARCHAR(1000),
    vehicle_id BIGINT REFERENCES transport_vehicles(id),
    driver_id BIGINT REFERENCES transport_drivers(id),
    withdrawn_at TIMESTAMP,
    odometer_out INT,
    odometer_in INT,
    actual_depart_at TIMESTAMP,
    actual_return_at TIMESTAMP,
    trip_notes VARCHAR(1000),
    logged_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_transport_requests_staff ON transport_requests(staff_profile_id, depart_at);
CREATE INDEX idx_transport_requests_status ON transport_requests(status);
CREATE INDEX idx_transport_requests_times ON transport_requests(depart_at, return_at);
CREATE INDEX idx_transport_requests_vehicle ON transport_requests(vehicle_id);
CREATE INDEX idx_transport_requests_driver ON transport_requests(driver_id);

CREATE TABLE transport_fuel_purchases (
    id BIGSERIAL PRIMARY KEY,
    request_id BIGINT NOT NULL REFERENCES transport_requests(id),
    vehicle_id BIGINT NOT NULL REFERENCES transport_vehicles(id),
    bought_on DATE NOT NULL,
    litres NUMERIC(10, 2) NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    receipt_id BIGINT REFERENCES stored_documents(id),
    recorded_by VARCHAR(255) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_transport_fuel_vehicle ON transport_fuel_purchases(vehicle_id, bought_on);
CREATE INDEX idx_transport_fuel_request ON transport_fuel_purchases(request_id);

CREATE TABLE transport_maintenance (
    id BIGSERIAL PRIMARY KEY,
    vehicle_id BIGINT NOT NULL REFERENCES transport_vehicles(id),
    done_on DATE NOT NULL,
    work_done VARCHAR(1000) NOT NULL,
    cost NUMERIC(14, 2) NOT NULL,
    odometer_km INT,
    is_service BOOLEAN NOT NULL DEFAULT FALSE,
    recorded_by VARCHAR(255) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_transport_maintenance_vehicle ON transport_maintenance(vehicle_id, done_on);

INSERT INTO roles (name, description) VALUES
    ('TRANSPORT_OFFICER', 'Transport officer: university vehicles and drivers, assigning transport requests, trip and maintenance logs')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('TRANSPORT_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('TRANSPORT_OFFICER', 'HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'TRANSPORT_MANAGE'
ON CONFLICT DO NOTHING;

-- Transport officers reach their pages through the staff portal's verified (step-up) mode.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'TRANSPORT_OFFICER' AND p.name = 'HR_PORTAL_ACCESS'
ON CONFLICT DO NOTHING;
