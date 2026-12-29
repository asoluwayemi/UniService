-- Succession planning. HR (SUCCESSION_MANAGE) marks key posts (Registrar, Bursar, Deans, HODs, unit heads), optionally
-- tied to the org unit they lead and to the post on the establishment, and records the incumbent and the nominated
-- successors with their readiness and development actions (training, acting appointments, mentoring). Talent pools
-- (e.g. "Future HODs") group staff being prepared for leadership. The risk view is worked out on the fly from the
-- retirement rule and the successors' readiness, so nothing about it is stored here.

CREATE TABLE succession_key_posts (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(150) NOT NULL,
    org_unit_id BIGINT REFERENCES org_units(id),
    establishment_post_id BIGINT REFERENCES establishment_posts(id),
    incumbent_staff_id BIGINT REFERENCES staff_profiles(id),
    criticality VARCHAR(10) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    notes VARCHAR(1000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_succession_key_posts_unit ON succession_key_posts(org_unit_id);

CREATE TABLE succession_successors (
    id BIGSERIAL PRIMARY KEY,
    key_post_id BIGINT NOT NULL REFERENCES succession_key_posts(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    readiness VARCHAR(20) NOT NULL,
    notes VARCHAR(1000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_succession_successor UNIQUE (key_post_id, staff_profile_id)
);
CREATE INDEX idx_succession_successors_staff ON succession_successors(staff_profile_id);

CREATE TABLE succession_development_actions (
    id BIGSERIAL PRIMARY KEY,
    successor_id BIGINT NOT NULL REFERENCES succession_successors(id) ON DELETE CASCADE,
    action_type VARCHAR(20) NOT NULL,
    description VARCHAR(500) NOT NULL,
    training_program_id BIGINT REFERENCES training_programs(id),
    start_date DATE,
    due_date DATE,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_succession_actions_successor ON succession_development_actions(successor_id);

CREATE TABLE succession_talent_pools (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL UNIQUE,
    description VARCHAR(1000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE succession_pool_members (
    id BIGSERIAL PRIMARY KEY,
    pool_id BIGINT NOT NULL REFERENCES succession_talent_pools(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    notes VARCHAR(1000),
    added_on DATE NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_succession_pool_member UNIQUE (pool_id, staff_profile_id)
);
CREATE INDEX idx_succession_pool_members_staff ON succession_pool_members(staff_profile_id);

INSERT INTO permissions (name) VALUES ('SUCCESSION_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'SUCCESSION_MANAGE'
ON CONFLICT DO NOTHING;
