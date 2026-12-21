-- Committees and boards: Senate, Council committees, faculty boards, appointments & promotions panels and ad-hoc
-- panels, with their members and terms of office, meetings (agenda, minutes, attendance) and the action items each
-- meeting decides. Minutes are only for members and committee managers.

CREATE TABLE committees (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    type VARCHAR(30) NOT NULL,
    org_unit_id BIGINT REFERENCES org_units(id),
    terms_of_reference TEXT,
    secretary_profile_id BIGINT REFERENCES staff_profiles(id),
    status VARCHAR(20) NOT NULL,
    dissolved_on DATE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_committees_status ON committees(status);

CREATE TABLE committee_members (
    id BIGSERIAL PRIMARY KEY,
    committee_id BIGINT NOT NULL REFERENCES committees(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    role VARCHAR(20) NOT NULL,
    basis VARCHAR(20) NOT NULL,
    term_start DATE NOT NULL,
    term_end DATE,
    ended_on DATE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_committee_members_committee ON committee_members(committee_id);
CREATE INDEX idx_committee_members_staff ON committee_members(staff_profile_id);

CREATE TABLE committee_meetings (
    id BIGSERIAL PRIMARY KEY,
    committee_id BIGINT NOT NULL REFERENCES committees(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    starts_at TIMESTAMP NOT NULL,
    venue VARCHAR(200),
    agenda TEXT,
    minutes TEXT,
    minutes_document_id BIGINT REFERENCES stored_documents(id),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_committee_meetings_committee ON committee_meetings(committee_id, starts_at);

CREATE TABLE committee_attendance (
    id BIGSERIAL PRIMARY KEY,
    meeting_id BIGINT NOT NULL REFERENCES committee_meetings(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (meeting_id, staff_profile_id)
);

CREATE TABLE committee_action_items (
    id BIGSERIAL PRIMARY KEY,
    meeting_id BIGINT NOT NULL REFERENCES committee_meetings(id) ON DELETE CASCADE,
    description VARCHAR(1000) NOT NULL,
    owner_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    due_on DATE,
    status VARCHAR(20) NOT NULL,
    completed_at TIMESTAMP,
    completed_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_committee_action_items_owner ON committee_action_items(owner_profile_id, status);
CREATE INDEX idx_committee_action_items_meeting ON committee_action_items(meeting_id);

INSERT INTO permissions (name) VALUES ('COMMITTEE_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'COMMITTEE_MANAGE'
ON CONFLICT DO NOTHING;
