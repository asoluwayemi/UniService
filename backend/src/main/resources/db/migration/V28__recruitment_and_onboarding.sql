-- Recruitment (vacancies, applications) and onboarding checklists (see com.uniservice.recruitment).

CREATE TABLE job_vacancies (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(4000),
    requirements VARCHAR(4000),
    org_unit_id BIGINT REFERENCES org_units(id),
    category VARCHAR(20) NOT NULL,
    employment_type VARCHAR(20) NOT NULL,
    positions INT NOT NULL DEFAULT 1,
    closing_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE job_applications (
    id BIGSERIAL PRIMARY KEY,
    vacancy_id BIGINT NOT NULL REFERENCES job_vacancies(id),
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    email VARCHAR(120) NOT NULL,
    phone VARCHAR(30),
    cover_letter VARCHAR(4000),
    cv_url VARCHAR(500),
    status VARCHAR(30) NOT NULL DEFAULT 'APPLIED',
    interview_at TIMESTAMP,
    interview_notes VARCHAR(2000),
    rating INT,
    offer_details VARCHAR(2000),
    offered_at TIMESTAMP,
    rejection_reason VARCHAR(1000),
    staff_profile_id BIGINT REFERENCES staff_profiles(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE UNIQUE INDEX uq_job_applications_vacancy_email ON job_applications (vacancy_id, lower(email));
CREATE INDEX ix_job_applications_vacancy ON job_applications (vacancy_id);

CREATE TABLE onboarding_tasks (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    title VARCHAR(200) NOT NULL,
    description VARCHAR(1000),
    due_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    completed_at TIMESTAMP,
    completed_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE INDEX ix_onboarding_tasks_staff ON onboarding_tasks (staff_profile_id);

INSERT INTO permissions (name) VALUES ('RECRUITMENT_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'RECRUITMENT_MANAGE'
ON CONFLICT DO NOTHING;
