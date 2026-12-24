-- Sabbatical leave and study fellowships for academic staff. An application goes to the head of department, then the
-- dean, then appointments & promotions / HR (SABBATICAL_MANAGE). Approved study fellowships carry a bond to return
-- and serve; staff file progress reports while away; HR records the resumption date, from which the return of
-- service owed is counted. The approved period is also recorded as STUDY leave.

CREATE TABLE sabbatical_applications (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    kind VARCHAR(20) NOT NULL,
    host_institution VARCHAR(200) NOT NULL,
    country VARCHAR(100) NOT NULL,
    programme VARCHAR(200),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    months INT NOT NULL,
    work_plan VARCHAR(4000) NOT NULL,
    funding VARCHAR(500) NOT NULL,
    supporting_document_id BIGINT REFERENCES stored_documents(id),
    status VARCHAR(20) NOT NULL,
    head_approver_id BIGINT REFERENCES users(id),
    head_decided_by VARCHAR(255),
    head_decided_at TIMESTAMP,
    head_comment VARCHAR(1000),
    dean_approver_id BIGINT REFERENCES users(id),
    dean_decided_by VARCHAR(255),
    dean_decided_at TIMESTAMP,
    dean_comment VARCHAR(1000),
    hr_decided_by VARCHAR(255),
    hr_decided_at TIMESTAMP,
    hr_comment VARCHAR(1000),
    withdrawn_at TIMESTAMP,
    leave_request_id BIGINT REFERENCES leave_requests(id),
    bond_months INT,
    bond_signed_on DATE,
    bond_document_id BIGINT REFERENCES stored_documents(id),
    bond_recorded_by VARCHAR(255),
    resumption_date DATE,
    resumption_recorded_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_sabbatical_applications_staff ON sabbatical_applications(staff_profile_id, start_date);
CREATE INDEX idx_sabbatical_applications_status ON sabbatical_applications(status);

CREATE TABLE sabbatical_progress_reports (
    id BIGSERIAL PRIMARY KEY,
    application_id BIGINT NOT NULL REFERENCES sabbatical_applications(id) ON DELETE CASCADE,
    period_no INT NOT NULL,
    summary VARCHAR(4000) NOT NULL,
    document_id BIGINT REFERENCES stored_documents(id),
    host_report_document_id BIGINT REFERENCES stored_documents(id),
    submitted_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (application_id, period_no)
);

INSERT INTO permissions (name) VALUES ('SABBATICAL_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'SABBATICAL_MANAGE'
ON CONFLICT DO NOTHING;
