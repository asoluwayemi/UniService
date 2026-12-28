-- Onboarding checklists (see com.uniservice.onboarding). HR keeps templates of tasks, each owned by HR, a named
-- unit (ICT, Bursary, Works...), the new hire's department or the new hire, due a number of days after resumption.
-- A checklist is made from a template when a candidate is hired, or when HR starts one for an existing profile.
-- The old fixed checklist rows in onboarding_tasks are kept and grouped into one checklist per staff member.

CREATE TABLE onboarding_templates (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(1000),
    staff_category VARCHAR(20),
    employment_type VARCHAR(20),
    welcome_message VARCHAR(4000),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE onboarding_template_tasks (
    id BIGSERIAL PRIMARY KEY,
    template_id BIGINT NOT NULL REFERENCES onboarding_templates(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(1000),
    owner_type VARCHAR(20) NOT NULL,
    owner_unit_id BIGINT REFERENCES org_units(id),
    due_offset_days INT NOT NULL DEFAULT 0,
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX ix_onboarding_template_tasks_template ON onboarding_template_tasks (template_id);

-- The welcome pack: an uploaded document (reusing stored_documents) or a link.
CREATE TABLE onboarding_pack_items (
    id BIGSERIAL PRIMARY KEY,
    template_id BIGINT NOT NULL REFERENCES onboarding_templates(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    url VARCHAR(1000),
    document_id BIGINT REFERENCES stored_documents(id),
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX ix_onboarding_pack_items_template ON onboarding_pack_items (template_id);

CREATE TABLE onboarding_checklists (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    template_id BIGINT REFERENCES onboarding_templates(id),
    template_name VARCHAR(150),
    start_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS',
    completed_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX ix_onboarding_checklists_staff ON onboarding_checklists (staff_profile_id);
CREATE INDEX ix_onboarding_checklists_status ON onboarding_checklists (status);

ALTER TABLE onboarding_tasks ADD COLUMN checklist_id BIGINT REFERENCES onboarding_checklists(id);
ALTER TABLE onboarding_tasks ADD COLUMN owner_type VARCHAR(20) NOT NULL DEFAULT 'HR';
ALTER TABLE onboarding_tasks ADD COLUMN owner_unit_id BIGINT REFERENCES org_units(id);
ALTER TABLE onboarding_tasks ADD COLUMN completion_note VARCHAR(1000);
ALTER TABLE onboarding_tasks ADD COLUMN sort_order INT NOT NULL DEFAULT 0;

-- One checklist for each staff member who already has onboarding tasks.
INSERT INTO onboarding_checklists (staff_profile_id, template_name, start_date, status, completed_at,
                                   created_at, updated_at, created_by, updated_by)
SELECT t.staff_profile_id, 'Standard onboarding',
       COALESCE(sp.date_of_hire, MIN(t.due_date), CAST(MIN(t.created_at) AS DATE), CURRENT_DATE),
       CASE WHEN BOOL_AND(t.status = 'DONE') THEN 'COMPLETED' ELSE 'IN_PROGRESS' END,
       CASE WHEN BOOL_AND(t.status = 'DONE') THEN MAX(t.completed_at) END,
       MIN(t.created_at), MAX(t.updated_at), 'system', 'system'
FROM onboarding_tasks t
JOIN staff_profiles sp ON sp.id = t.staff_profile_id
GROUP BY t.staff_profile_id, sp.date_of_hire;

UPDATE onboarding_tasks t SET checklist_id = c.id, sort_order = t.id
FROM onboarding_checklists c WHERE c.staff_profile_id = t.staff_profile_id;

ALTER TABLE onboarding_tasks ALTER COLUMN checklist_id SET NOT NULL;
CREATE INDEX ix_onboarding_tasks_checklist ON onboarding_tasks (checklist_id);
CREATE INDEX ix_onboarding_tasks_status_owner ON onboarding_tasks (status, owner_type);

-- The checklist every hire used to get, as a starting template HR can edit.
INSERT INTO onboarding_templates (name, description, welcome_message, active, created_at, updated_at, created_by, updated_by)
VALUES ('Standard onboarding', 'Used for any new staff member when no more specific template matches.',
        'Welcome to the University. This checklist shows what you and the offices that support you will do in your first weeks.',
        TRUE, NOW(), NOW(), 'system', 'system');

INSERT INTO onboarding_template_tasks (template_id, title, owner_type, due_offset_days, sort_order, created_at, updated_at, created_by, updated_by)
SELECT t.id, v.title, v.owner_type, v.days, v.ord, NOW(), NOW(), 'system', 'system'
FROM onboarding_templates t,
     (VALUES ('Sign employment contract / appointment letter', 'NEW_HIRE', 0, 1),
             ('Submit original academic and professional certificates', 'NEW_HIRE', 7, 2),
             ('Provide bank account details', 'NEW_HIRE', 7, 3),
             ('Complete medical clearance', 'NEW_HIRE', 14, 4),
             ('Issue staff ID card', 'HR', 7, 5),
             ('Set up institutional email and system access', 'HR', 3, 6),
             ('Introduce the new staff member to the department', 'DEPARTMENT', 3, 7),
             ('Attend orientation session', 'NEW_HIRE', 14, 8)) AS v(title, owner_type, days, ord)
WHERE t.name = 'Standard onboarding';

INSERT INTO permissions (name) VALUES ('ONBOARDING_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'ONBOARDING_MANAGE'
ON CONFLICT DO NOTHING;
