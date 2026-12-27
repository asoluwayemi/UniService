-- Visitor & guest management. Staff register the visitors they expect (one day or a date range for repeat visits);
-- each registration gets a short visit code. Reception and security (VISITOR_DESK) check visitors in and out, record
-- walk-ins (which the host must confirm), print badges and keep a denied-entry list. A nightly job deletes visits once
-- they are older than app.visitors.retention-months.

CREATE TABLE visitor_visits (
    id BIGSERIAL PRIMARY KEY,
    visit_code VARCHAR(10) NOT NULL UNIQUE,
    visitor_name VARCHAR(150) NOT NULL,
    visitor_phone VARCHAR(30),
    organisation VARCHAR(150),
    purpose VARCHAR(300) NOT NULL,
    host_user_id BIGINT NOT NULL REFERENCES users(id),
    host_name VARCHAR(150) NOT NULL,
    building VARCHAR(120) NOT NULL,
    office VARCHAR(120),
    visit_date DATE NOT NULL,
    end_date DATE NOT NULL,
    expected_time TIME,
    vehicle_plate VARCHAR(20),
    walk_in BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL,
    registered_by VARCHAR(150) NOT NULL,
    host_decided_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CHECK (end_date >= visit_date)
);
CREATE INDEX idx_visitor_visits_dates ON visitor_visits(visit_date, end_date);
CREATE INDEX idx_visitor_visits_host ON visitor_visits(host_user_id);

CREATE TABLE visitor_entries (
    id BIGSERIAL PRIMARY KEY,
    visit_id BIGINT NOT NULL REFERENCES visitor_visits(id) ON DELETE CASCADE,
    checked_in_at TIMESTAMP NOT NULL,
    checked_out_at TIMESTAMP,
    id_type VARCHAR(30) NOT NULL,
    badge_number VARCHAR(30) NOT NULL,
    photo BYTEA,
    checked_in_by VARCHAR(150) NOT NULL,
    checked_out_by VARCHAR(150),
    denied_override_reason VARCHAR(300),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_visitor_entries_visit ON visitor_entries(visit_id);
CREATE INDEX idx_visitor_entries_open ON visitor_entries(checked_out_at) WHERE checked_out_at IS NULL;
-- At most one open entry per visit: a visitor cannot be on site twice at once.
CREATE UNIQUE INDEX uq_visitor_entries_open_visit ON visitor_entries(visit_id) WHERE checked_out_at IS NULL;

CREATE TABLE visitor_denied (
    id BIGSERIAL PRIMARY KEY,
    full_name VARCHAR(150) NOT NULL,
    phone VARCHAR(30),
    reason VARCHAR(300) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    added_by VARCHAR(150) NOT NULL,
    removed_by VARCHAR(150),
    removed_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

INSERT INTO roles (name, description) VALUES
    ('RECEPTION', 'Reception and security desk: checks visitors in and out, records walk-ins and keeps the denied-entry list')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('VISITOR_DESK') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('RECEPTION', 'HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'VISITOR_DESK'
ON CONFLICT DO NOTHING;
