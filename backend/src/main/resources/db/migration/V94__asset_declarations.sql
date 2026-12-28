-- Asset and interest declarations. Compliance opens a declaration period with a deadline for all staff or chosen
-- staff categories; each staff member declares assets (bank accounts by type and bank only, never account numbers),
-- liabilities, outside work and directorships, gifts and conflicts of interest, then confirms and submits. A submitted
-- declaration is read-only: amending it makes a new version. Only the staff member and holders of DECLARATION_REVIEW
-- can read a declaration; each such view is written to the audit log.

CREATE TABLE declaration_periods (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    instructions TEXT,
    audience_categories VARCHAR(100),
    opens_on DATE NOT NULL,
    deadline DATE NOT NULL,
    gift_threshold NUMERIC(14, 2),
    status VARCHAR(20) NOT NULL,
    opened_at TIMESTAMP,
    opened_by VARCHAR(255),
    open_notice_sent_at TIMESTAMP,
    last_reminder_days INT,
    closed_at TIMESTAMP,
    closed_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_declaration_periods_status ON declaration_periods(status, deadline);

CREATE TABLE declarations (
    id BIGSERIAL PRIMARY KEY,
    period_id BIGINT NOT NULL REFERENCES declaration_periods(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    version INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    content TEXT NOT NULL,
    confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    submitted_at TIMESTAMP,
    late BOOLEAN NOT NULL DEFAULT FALSE,
    review_status VARCHAR(20) NOT NULL,
    review_note VARCHAR(1000),
    reviewed_at TIMESTAMP,
    reviewed_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_declarations_version UNIQUE (period_id, staff_profile_id, version)
);
CREATE INDEX idx_declarations_staff ON declarations(staff_profile_id);
CREATE INDEX idx_declarations_period ON declarations(period_id, status);

INSERT INTO roles (name, description) VALUES
    ('COMPLIANCE_OFFICER', 'Runs asset and interest declaration periods and reviews staff declarations')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('DECLARATION_REVIEW') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('COMPLIANCE_OFFICER', 'SYSTEM_ADMIN') AND p.name = 'DECLARATION_REVIEW'
ON CONFLICT DO NOTHING;

-- Compliance endpoints sit behind the two-factor step-up, which needs HR_PORTAL_ACCESS to start.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'COMPLIANCE_OFFICER' AND p.name = 'HR_PORTAL_ACCESS'
ON CONFLICT DO NOTHING;
