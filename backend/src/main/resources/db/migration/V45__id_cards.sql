-- Staff ID cards: a passport photo per staff member, cards issued as printable PDFs with a QR code that anyone can scan
-- to check the card, and requests from staff for a new or replacement card (reporting a lost card stops it at once).

CREATE TABLE staff_photos (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL UNIQUE REFERENCES staff_profiles(id),
    photo BYTEA NOT NULL,
    content_type VARCHAR(40) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE SEQUENCE id_card_serial START 1;

CREATE TABLE id_cards (
    id BIGSERIAL PRIMARY KEY,
    card_number VARCHAR(60) NOT NULL UNIQUE,
    verification_code VARCHAR(20) NOT NULL UNIQUE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    staff_name VARCHAR(200) NOT NULL,
    staff_number VARCHAR(50) NOT NULL,
    designation VARCHAR(150),
    unit_name VARCHAR(150),
    category VARCHAR(20),
    photo BYTEA NOT NULL,
    issued_on DATE NOT NULL,
    expires_on DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    issued_by VARCHAR(255) NOT NULL,
    ended_at TIMESTAMP,
    ended_by VARCHAR(255),
    end_reason VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_id_cards_staff ON id_cards(staff_profile_id, issued_on);

CREATE TABLE id_card_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    reason VARCHAR(30) NOT NULL,
    note VARCHAR(500),
    photo BYTEA,
    photo_content_type VARCHAR(40),
    status VARCHAR(20) NOT NULL,
    decision_comment VARCHAR(500),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    issued_card_id BIGINT REFERENCES id_cards(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_id_card_requests_staff ON id_card_requests(staff_profile_id, created_at);
CREATE INDEX idx_id_card_requests_status ON id_card_requests(status);

INSERT INTO permissions (name) VALUES ('ID_CARD_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'ID_CARD_MANAGE'
ON CONFLICT DO NOTHING;
