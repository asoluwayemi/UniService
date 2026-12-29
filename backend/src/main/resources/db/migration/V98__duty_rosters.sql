-- Duty rosters & shifts. Units that run shifts (security, clinic, works, hostels) define shift types, build rosters for
-- a week or a month by assigning staff to shifts, and publish them. Staff see their published shifts and can ask a
-- colleague to swap; the colleague accepts, then the head of the unit approves. Roster managers (ROSTER_MANAGE) build
-- and publish rosters; clash warnings (approved leave, overlapping shifts, too little rest) are worked out on reading.

CREATE TABLE roster_shift_types (
    id BIGSERIAL PRIMARY KEY,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    name VARCHAR(60) NOT NULL,
    code VARCHAR(10) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    crosses_midnight BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_roster_shift_type_code UNIQUE (org_unit_id, code)
);

CREATE TABLE rosters (
    id BIGSERIAL PRIMARY KEY,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    title VARCHAR(150) NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    notes VARCHAR(1000),
    published_at TIMESTAMP,
    published_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT ck_roster_period CHECK (period_end >= period_start)
);
CREATE INDEX idx_rosters_unit ON rosters(org_unit_id, period_start);

CREATE TABLE roster_shifts (
    id BIGSERIAL PRIMARY KEY,
    roster_id BIGINT NOT NULL REFERENCES rosters(id) ON DELETE CASCADE,
    shift_type_id BIGINT NOT NULL REFERENCES roster_shift_types(id),
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    shift_date DATE NOT NULL,
    starts_at TIMESTAMP NOT NULL,
    ends_at TIMESTAMP NOT NULL,
    note VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_roster_shift UNIQUE (staff_profile_id, shift_date, shift_type_id)
);
CREATE INDEX idx_roster_shifts_roster ON roster_shifts(roster_id, shift_date);
CREATE INDEX idx_roster_shifts_staff ON roster_shifts(staff_profile_id, starts_at);

CREATE TABLE roster_shift_swaps (
    id BIGSERIAL PRIMARY KEY,
    shift_id BIGINT NOT NULL REFERENCES roster_shifts(id) ON DELETE CASCADE,
    colleague_shift_id BIGINT REFERENCES roster_shifts(id) ON DELETE CASCADE,
    requester_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    colleague_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(30) NOT NULL,
    colleague_comment VARCHAR(500),
    colleague_responded_at TIMESTAMP,
    decided_by_id BIGINT REFERENCES users(id),
    decision_comment VARCHAR(500),
    decided_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_roster_swaps_status ON roster_shift_swaps(status);
CREATE INDEX idx_roster_swaps_colleague ON roster_shift_swaps(colleague_id, status);
CREATE INDEX idx_roster_swaps_requester ON roster_shift_swaps(requester_id);
CREATE INDEX idx_roster_swaps_shift ON roster_shift_swaps(shift_id);

INSERT INTO permissions (name) VALUES ('ROSTER_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'ROSTER_MANAGE'
ON CONFLICT DO NOTHING;
