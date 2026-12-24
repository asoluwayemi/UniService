-- Teaching load & timetable. The academic planning office (TEACHING_MANAGE) keeps academic sessions and semesters
-- (one current semester), the course catalogue of each department and the weekly contact-hour norms by rank. Each
-- semester the head of department offers courses, shares their hours between lecturers (one coordinator each) and
-- places the weekly slots; the system checks each lecturer's load against the norm and warns about clashes.

CREATE TABLE teaching_sessions (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(20) NOT NULL UNIQUE,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE teaching_semesters (
    id BIGSERIAL PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES teaching_sessions(id) ON DELETE CASCADE,
    name VARCHAR(50) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    is_current BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (session_id, name)
);
CREATE UNIQUE INDEX uq_teaching_semesters_current ON teaching_semesters(is_current) WHERE is_current;

CREATE TABLE teaching_courses (
    id BIGSERIAL PRIMARY KEY,
    department_id BIGINT NOT NULL REFERENCES org_units(id),
    code VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL,
    credit_units INT NOT NULL,
    level INT NOT NULL,
    lecture_hours INT NOT NULL DEFAULT 0,
    tutorial_hours INT NOT NULL DEFAULT 0,
    practical_hours INT NOT NULL DEFAULT 0,
    expected_class_size INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (department_id, code)
);

CREATE TABLE teaching_offerings (
    id BIGSERIAL PRIMARY KEY,
    semester_id BIGINT NOT NULL REFERENCES teaching_semesters(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES teaching_courses(id),
    coordinator_id BIGINT REFERENCES staff_profiles(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (semester_id, course_id)
);

CREATE TABLE teaching_offering_lecturers (
    id BIGSERIAL PRIMARY KEY,
    offering_id BIGINT NOT NULL REFERENCES teaching_offerings(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    share_percent INT NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (offering_id, staff_profile_id)
);
CREATE INDEX idx_teaching_offering_lecturers_staff ON teaching_offering_lecturers(staff_profile_id);

CREATE TABLE teaching_timetable_slots (
    id BIGSERIAL PRIMARY KEY,
    offering_id BIGINT NOT NULL REFERENCES teaching_offerings(id) ON DELETE CASCADE,
    kind VARCHAR(20) NOT NULL,
    day_of_week VARCHAR(10) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    venue VARCHAR(100) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_teaching_timetable_slots_offering ON teaching_timetable_slots(offering_id);

-- Weekly contact hours expected of each rank, the reduction for heads of units, and how far below the norm a
-- lecturer may fall before being flagged as underloaded.
CREATE TABLE teaching_load_norms (
    id BIGSERIAL PRIMARY KEY,
    norm_key VARCHAR(30) NOT NULL UNIQUE,
    hours INT NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
INSERT INTO teaching_load_norms (norm_key, hours, created_at, updated_at) VALUES
    ('GRADUATE_ASSISTANT', 6, NOW(), NOW()),
    ('ASSISTANT_LECTURER', 9, NOW(), NOW()),
    ('LECTURER_II', 12, NOW(), NOW()),
    ('LECTURER_I', 12, NOW(), NOW()),
    ('SENIOR_LECTURER', 12, NOW(), NOW()),
    ('READER', 9, NOW(), NOW()),
    ('PROFESSOR', 9, NOW(), NOW()),
    ('OTHER', 12, NOW(), NOW()),
    ('HEAD_REDUCTION', 3, NOW(), NOW()),
    ('UNDERLOAD_MARGIN', 3, NOW(), NOW())
ON CONFLICT DO NOTHING;

INSERT INTO roles (name, description) VALUES
    ('ACADEMIC_PLANNING', 'Academic planning office: academic sessions, course catalogues, teaching-load norms and the university roll-up')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('TEACHING_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('ACADEMIC_PLANNING', 'HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'TEACHING_MANAGE'
ON CONFLICT DO NOTHING;

-- Planning officers reach their pages through the staff portal's verified (step-up) mode.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'ACADEMIC_PLANNING' AND p.name = 'HR_PORTAL_ACCESS'
ON CONFLICT DO NOTHING;
