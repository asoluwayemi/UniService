-- Staff medical records, kept apart from the rest of the staff file: fitness-for-duty checks, sick notes from the staff
-- clinic (the reason stays with medical staff; HR sees dates only) and health-insurance (NHIS/HMO) enrolment with
-- dependants. Staff ask for dependant changes; HR or medical staff approve them.

CREATE TABLE fitness_checks (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    check_type VARCHAR(30) NOT NULL,
    check_date DATE NOT NULL,
    examiner VARCHAR(200) NOT NULL,
    outcome VARCHAR(30) NOT NULL,
    restrictions VARCHAR(1000),
    review_date DATE,
    next_due_date DATE,
    clinical_notes VARCHAR(4000),
    superseded BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_fitness_checks_staff ON fitness_checks(staff_profile_id, check_date);
CREATE INDEX idx_fitness_checks_due ON fitness_checks(superseded, next_due_date);

CREATE TABLE sick_notes (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    number_of_days INT NOT NULL,
    issuing_doctor VARCHAR(200) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    leave_request_id BIGINT REFERENCES leave_requests(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_sick_notes_staff ON sick_notes(staff_profile_id, start_date);

CREATE TABLE health_insurance_enrolments (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL UNIQUE REFERENCES staff_profiles(id),
    scheme VARCHAR(20) NOT NULL,
    hmo_name VARCHAR(200),
    membership_number VARCHAR(100) NOT NULL,
    plan VARCHAR(100),
    start_date DATE NOT NULL,
    end_date DATE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE insurance_dependants (
    id BIGSERIAL PRIMARY KEY,
    enrolment_id BIGINT NOT NULL REFERENCES health_insurance_enrolments(id),
    full_name VARCHAR(200) NOT NULL,
    relationship VARCHAR(20) NOT NULL,
    date_of_birth DATE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_insurance_dependants_enrolment ON insurance_dependants(enrolment_id);

CREATE TABLE dependant_change_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    enrolment_id BIGINT NOT NULL REFERENCES health_insurance_enrolments(id),
    change_type VARCHAR(10) NOT NULL,
    dependant_id BIGINT REFERENCES insurance_dependants(id) ON DELETE SET NULL,
    full_name VARCHAR(200) NOT NULL,
    relationship VARCHAR(20) NOT NULL,
    date_of_birth DATE,
    status VARCHAR(20) NOT NULL,
    decision_comment VARCHAR(500),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_dependant_changes_status ON dependant_change_requests(status, created_at);
CREATE INDEX idx_dependant_changes_staff ON dependant_change_requests(staff_profile_id, created_at);

INSERT INTO roles (name, description) VALUES
    ('MEDICAL_OFFICER', 'Staff clinic: fitness-for-duty checks, sick notes and health-insurance enrolment, including clinical notes')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('MEDICAL_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('MEDICAL_OFFICER', 'SYSTEM_ADMIN') AND p.name = 'MEDICAL_MANAGE'
ON CONFLICT DO NOTHING;

-- Medical endpoints sit behind the two-factor step-up, which needs HR_PORTAL_ACCESS to start.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'MEDICAL_OFFICER' AND p.name = 'HR_PORTAL_ACCESS'
ON CONFLICT DO NOTHING;
