-- Announcements: notices from HR and management to all staff, or to chosen units (with their sub-units) and staff
-- categories. Staff see them on their dashboard; important ones ask each reader to confirm they have read them.

CREATE TABLE announcements (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    category VARCHAR(20) NOT NULL,
    audience_category VARCHAR(20),
    requires_acknowledgement BOOLEAN NOT NULL DEFAULT FALSE,
    pinned BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL,
    expires_on DATE,
    published_at TIMESTAMP,
    published_by VARCHAR(255),
    withdrawn_at TIMESTAMP,
    withdrawn_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_announcements_status ON announcements(status, published_at);

CREATE TABLE announcement_units (
    announcement_id BIGINT NOT NULL REFERENCES announcements(id) ON DELETE CASCADE,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    PRIMARY KEY (announcement_id, org_unit_id)
);

CREATE TABLE announcement_reads (
    id BIGSERIAL PRIMARY KEY,
    announcement_id BIGINT NOT NULL REFERENCES announcements(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id),
    read_at TIMESTAMP NOT NULL,
    acknowledged_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (announcement_id, user_id)
);
CREATE INDEX idx_announcement_reads_user ON announcement_reads(user_id);

INSERT INTO permissions (name) VALUES ('ANNOUNCEMENT_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'ANNOUNCEMENT_MANAGE'
ON CONFLICT DO NOTHING;
