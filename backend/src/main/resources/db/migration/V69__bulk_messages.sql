-- Bulk HR emails and SMS. HR writes a message once (subject, body, an optional SMS text, placeholders such as
-- {firstName}), picks who it is for and how it goes out (email, SMS or both), and it is sent in the background in
-- batches, now or at a later time. Recipients are worked out when sending starts: one delivery row per person and
-- channel records whether it was sent, failed (with the reason, so it can be retried) or skipped (no address, or the
-- person has turned notifications off).
--
-- Audience: hand-picked staff (bulk_message_staff) when any are chosen; otherwise every serving staff member who
-- matches all the filters set: a staff category, chosen units (with their sub-units) and a grade-level range.

CREATE TABLE bulk_messages (
    id BIGSERIAL PRIMARY KEY,
    subject VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    sms_text VARCHAR(1000),
    send_email BOOLEAN NOT NULL DEFAULT FALSE,
    send_sms BOOLEAN NOT NULL DEFAULT FALSE,
    audience_category VARCHAR(20),
    grade_min INTEGER,
    grade_max INTEGER,
    audience_label VARCHAR(500) NOT NULL,
    attachment_document_id BIGINT REFERENCES stored_documents(id),
    status VARCHAR(20) NOT NULL,
    scheduled_for TIMESTAMP,
    sms_provider VARCHAR(30),
    requested_by VARCHAR(255),
    requested_by_user_id BIGINT REFERENCES users(id),
    started_at TIMESTAMP,
    finished_at TIMESTAMP,
    cancelled_at TIMESTAMP,
    cancelled_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_bulk_messages_status ON bulk_messages(status, scheduled_for);

CREATE TABLE bulk_message_units (
    message_id BIGINT NOT NULL REFERENCES bulk_messages(id) ON DELETE CASCADE,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    PRIMARY KEY (message_id, org_unit_id)
);

CREATE TABLE bulk_message_staff (
    message_id BIGINT NOT NULL REFERENCES bulk_messages(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    PRIMARY KEY (message_id, staff_profile_id)
);

CREATE TABLE bulk_message_deliveries (
    id BIGSERIAL PRIMARY KEY,
    message_id BIGINT NOT NULL REFERENCES bulk_messages(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    channel VARCHAR(10) NOT NULL,
    address VARCHAR(255),
    status VARCHAR(20) NOT NULL,
    reason VARCHAR(500),
    segments INTEGER,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_attempt_at TIMESTAMP,
    sent_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (message_id, staff_profile_id, channel)
);
CREATE INDEX idx_bulk_message_deliveries_message ON bulk_message_deliveries(message_id, status);

INSERT INTO permissions (name) VALUES ('BULK_MESSAGE_SEND') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'BULK_MESSAGE_SEND'
ON CONFLICT DO NOTHING;
