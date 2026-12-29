-- Grievance & whistleblowing ("Speak up"), kept apart from discipline records and from the older HR grievance list.
-- A grievance is always named. A whistleblowing report may be anonymous: then reporter_user_id stays NULL, created_by
-- stays NULL and the reporter proves who they are with a random access code, of which only a SHA-256 hash is kept.
-- Only users with SPEAKUP_HANDLE (SYSTEM_ADMIN and the new GRIEVANCE_OFFICER role, not HR_ADMIN) can handle cases.

CREATE TABLE speakup_cases (
    id BIGSERIAL PRIMARY KEY,
    reference VARCHAR(20) NOT NULL UNIQUE,
    kind VARCHAR(20) NOT NULL,
    anonymous BOOLEAN NOT NULL DEFAULT FALSE,
    reporter_user_id BIGINT REFERENCES users(id),
    access_code_hash VARCHAR(64),
    category VARCHAR(30) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    description VARCHAR(8000) NOT NULL,
    other_people VARCHAR(1000),
    status VARCHAR(20) NOT NULL,
    handler_user_id BIGINT REFERENCES users(id),
    assigned_at TIMESTAMP,
    awaiting_handler BOOLEAN NOT NULL DEFAULT TRUE,
    outcome VARCHAR(4000),
    closed_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT speakup_anonymous_has_no_reporter CHECK (NOT anonymous OR reporter_user_id IS NULL),
    CONSTRAINT speakup_named_has_reporter CHECK (anonymous OR reporter_user_id IS NOT NULL)
);
CREATE INDEX idx_speakup_cases_handler ON speakup_cases(handler_user_id, status);
CREATE INDEX idx_speakup_cases_reporter ON speakup_cases(reporter_user_id);
CREATE INDEX idx_speakup_cases_status ON speakup_cases(status);

-- People the report is about. A handler can never be given a case that names them.
CREATE TABLE speakup_case_people (
    case_id BIGINT NOT NULL REFERENCES speakup_cases(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id),
    PRIMARY KEY (case_id, user_id)
);
CREATE INDEX idx_speakup_case_people_user ON speakup_case_people(user_id);

-- Messages between the reporter and the handler. author_user_id is NULL for messages from the reporter.
CREATE TABLE speakup_messages (
    id BIGSERIAL PRIMARY KEY,
    case_id BIGINT NOT NULL REFERENCES speakup_cases(id) ON DELETE CASCADE,
    from_reporter BOOLEAN NOT NULL,
    author_user_id BIGINT REFERENCES users(id),
    body VARCHAR(4000) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_speakup_messages_case ON speakup_messages(case_id, id);

-- Internal notes: never shown to the reporter.
CREATE TABLE speakup_notes (
    id BIGSERIAL PRIMARY KEY,
    case_id BIGINT NOT NULL REFERENCES speakup_cases(id) ON DELETE CASCADE,
    author_user_id BIGINT NOT NULL REFERENCES users(id),
    body VARCHAR(4000) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_speakup_notes_case ON speakup_notes(case_id, id);

INSERT INTO roles (name, description) VALUES
    ('GRIEVANCE_OFFICER', 'Handles staff grievances and whistleblowing reports, including anonymous ones')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('SPEAKUP_HANDLE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('GRIEVANCE_OFFICER', 'SYSTEM_ADMIN') AND p.name = 'SPEAKUP_HANDLE'
ON CONFLICT DO NOTHING;

-- Case handling sits behind the two-factor step-up, which needs HR_PORTAL_ACCESS to start.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'GRIEVANCE_OFFICER' AND p.name = 'HR_PORTAL_ACCESS'
ON CONFLICT DO NOTHING;
