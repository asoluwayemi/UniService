-- Official letters: HR templates with {{placeholders}}, letters issued to staff as PDFs with a reference number and a
-- public verification code, and requests from staff for self-service letters (introduction, certificate of service).

CREATE TABLE letter_templates (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    heading VARCHAR(200) NOT NULL,
    addressee VARCHAR(500),
    body TEXT NOT NULL,
    closing VARCHAR(60) NOT NULL DEFAULT 'Yours faithfully,',
    self_service BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE SEQUENCE issued_letter_serial START 1;

CREATE TABLE issued_letters (
    id BIGSERIAL PRIMARY KEY,
    reference_no VARCHAR(60) NOT NULL UNIQUE,
    verification_code VARCHAR(20) NOT NULL UNIQUE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    template_id BIGINT REFERENCES letter_templates(id),
    heading VARCHAR(200) NOT NULL,
    addressee VARCHAR(500),
    body TEXT NOT NULL,
    closing VARCHAR(60) NOT NULL,
    signatory_name VARCHAR(150) NOT NULL,
    signatory_title VARCHAR(150) NOT NULL,
    issued_by VARCHAR(255) NOT NULL,
    issued_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP,
    revoked_by VARCHAR(255),
    revoke_reason VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_issued_letters_staff ON issued_letters(staff_profile_id, issued_at);

CREATE TABLE letter_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    template_id BIGINT NOT NULL REFERENCES letter_templates(id),
    purpose VARCHAR(500) NOT NULL,
    addressee VARCHAR(500),
    status VARCHAR(20) NOT NULL,
    decision_comment VARCHAR(500),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    issued_letter_id BIGINT REFERENCES issued_letters(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_letter_requests_staff ON letter_requests(staff_profile_id, created_at);
CREATE INDEX idx_letter_requests_status ON letter_requests(status);

INSERT INTO permissions (name) VALUES ('LETTER_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'LETTER_MANAGE'
ON CONFLICT DO NOTHING;

INSERT INTO letter_templates (code, name, heading, addressee, body, closing, self_service, created_at, updated_at) VALUES
('INTRODUCTION', 'Letter of introduction', 'LETTER OF INTRODUCTION', 'To whom it may concern',
 'This is to introduce {{staffName}} (Staff No. {{staffNumber}}), {{designation}} in {{department}}, {{university}}.

{{staffName}} has been in the service of the University since {{dateOfFirstAppointment}} and is currently in our employment.

This letter is issued at the request of the staff member for the purpose of {{purpose}}. We would be grateful for any assistance you can give.',
 'Yours faithfully,', TRUE, NOW(), NOW()),

('SERVICE_CERTIFICATE', 'Certificate of service', 'CERTIFICATE OF SERVICE', 'To whom it may concern',
 'This is to certify that {{staffName}} (Staff No. {{staffNumber}}) has been in the service of {{university}} since {{dateOfFirstAppointment}}.

{{staffName}} currently holds the post of {{designation}} in {{department}} on {{salaryScale}}, as a {{employmentType}} member of staff.

This certificate is issued at the request of the staff member for the purpose of {{purpose}}.',
 'Yours faithfully,', TRUE, NOW(), NOW()),

('EMPLOYMENT_VERIFICATION', 'Employment verification', 'CONFIRMATION OF EMPLOYMENT', 'To whom it may concern',
 'We confirm that {{staffName}} (Staff No. {{staffNumber}}) is a {{employmentType}} member of staff of {{university}}, employed since {{dateOfFirstAppointment}}.

Present post: {{designation}}, {{department}}.
Grade level: {{gradeLevel}}, step {{gradeStep}} ({{salaryScale}}).

This confirmation is issued at the request of the staff member for the purpose of {{purpose}}. It does not create any liability on the part of the University.',
 'Yours faithfully,', TRUE, NOW(), NOW()),

('CONFIRMATION', 'Confirmation of appointment', 'CONFIRMATION OF APPOINTMENT', '{{staffName}}
{{designation}}
{{department}}',
 'Dear {{staffName}},

I am pleased to inform you that, having satisfactorily completed your period of probation, your appointment as {{designation}} has been confirmed with effect from {{confirmedOn}}.

All other terms and conditions of your appointment remain unchanged.

Please accept my congratulations.',
 'Yours faithfully,', FALSE, NOW(), NOW()),

('PROMOTION', 'Promotion', 'PROMOTION', '{{staffName}}
{{designation}}
{{department}}',
 'Dear {{staffName}},

I am pleased to inform you that you have been promoted to the post of {{designation}} on grade level {{gradeLevel}}, step {{gradeStep}}, with effect from {{lastPromotionDate}}.

The promotion carries the salary and allowances of the new grade. All other terms and conditions of your appointment remain unchanged.

Congratulations, and best wishes for continued success.',
 'Yours faithfully,', FALSE, NOW(), NOW()),

('APPOINTMENT', 'Appointment', 'OFFER OF APPOINTMENT', '{{staffName}}',
 'Dear {{staffName}},

I am pleased to offer you appointment as {{designation}} in {{department}} of {{university}} on grade level {{gradeLevel}}, step {{gradeStep}}, with effect from {{dateOfHire}}.

The appointment is {{employmentType}} and is subject to the conditions of service of the University in force from time to time, including a period of probation.

If you accept this offer, please sign the attached acceptance form and return it to the Registry within two weeks of the date of this letter.',
 'Yours faithfully,', FALSE, NOW(), NOW());
