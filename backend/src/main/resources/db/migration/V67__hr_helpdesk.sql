-- HR helpdesk: staff raise tickets to HR, HR assigns, replies (staff are notified), keeps internal notes staff never see,
-- and resolves. Staff confirm or reopen within 7 days of resolution, after which the ticket closes on its own.
-- Each category has service targets in working days (first reply, resolution).

CREATE SEQUENCE helpdesk_ticket_serial START 1;

CREATE TABLE helpdesk_tickets (
    id BIGSERIAL PRIMARY KEY,
    reference VARCHAR(30) NOT NULL UNIQUE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    category VARCHAR(30) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    status VARCHAR(20) NOT NULL,
    priority VARCHAR(10) NOT NULL,
    assignee_id BIGINT REFERENCES users(id),
    first_reply_due DATE NOT NULL,
    resolution_due DATE NOT NULL,
    first_replied_at TIMESTAMP,
    resolved_at TIMESTAMP,
    resolved_by VARCHAR(255),
    closed_at TIMESTAMP,
    auto_closed BOOLEAN NOT NULL DEFAULT FALSE,
    reopen_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_helpdesk_tickets_staff ON helpdesk_tickets(staff_profile_id, created_at);
CREATE INDEX idx_helpdesk_tickets_status ON helpdesk_tickets(status);
CREATE INDEX idx_helpdesk_tickets_assignee ON helpdesk_tickets(assignee_id);

CREATE TABLE helpdesk_messages (
    id BIGSERIAL PRIMARY KEY,
    ticket_id BIGINT NOT NULL REFERENCES helpdesk_tickets(id) ON DELETE CASCADE,
    author_id BIGINT REFERENCES users(id),
    author_name VARCHAR(255) NOT NULL,
    from_hr BOOLEAN NOT NULL DEFAULT FALSE,
    internal BOOLEAN NOT NULL DEFAULT FALSE,
    body VARCHAR(4000) NOT NULL,
    attachment_id BIGINT REFERENCES stored_documents(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_helpdesk_messages_ticket ON helpdesk_messages(ticket_id, id);

CREATE TABLE helpdesk_service_targets (
    id BIGSERIAL PRIMARY KEY,
    category VARCHAR(30) NOT NULL UNIQUE,
    first_reply_days INT NOT NULL,
    resolution_days INT NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

INSERT INTO helpdesk_service_targets (category, first_reply_days, resolution_days, created_at, updated_at) VALUES
    ('PAYSLIP_SALARY', 2, 10, NOW(), NOW()),
    ('RECORDS_CORRECTION', 2, 5, NOW(), NOW()),
    ('LEAVE', 1, 3, NOW(), NOW()),
    ('LETTERS_DOCUMENTS', 2, 5, NOW(), NOW()),
    ('PENSION_BENEFITS', 2, 10, NOW(), NOW()),
    ('ID_CARD', 2, 5, NOW(), NOW()),
    ('OTHER', 2, 10, NOW(), NOW());

INSERT INTO permissions (name) VALUES ('HELPDESK_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'HELPDESK_MANAGE'
ON CONFLICT DO NOTHING;
