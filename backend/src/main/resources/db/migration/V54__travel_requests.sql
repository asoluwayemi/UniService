-- Duty travel: staff ask to travel (conference, fieldwork, meetings, training), their head of unit and then HR or
-- finance approve it with an amount, and the traveller files a trip report within 14 days of coming back.

CREATE TABLE travel_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    purpose VARCHAR(30) NOT NULL,
    purpose_details VARCHAR(1000) NOT NULL,
    destination VARCHAR(200) NOT NULL,
    international BOOLEAN NOT NULL DEFAULT FALSE,
    departure_date DATE NOT NULL,
    return_date DATE NOT NULL,
    transport_mode VARCHAR(20) NOT NULL,
    funding_source VARCHAR(200) NOT NULL,
    estimated_cost NUMERIC(14, 2) NOT NULL,
    supporting_document_id BIGINT REFERENCES stored_documents(id),
    status VARCHAR(20) NOT NULL,
    head_approver_id BIGINT REFERENCES users(id),
    head_decided_by VARCHAR(255),
    head_decided_at TIMESTAMP,
    head_amount NUMERIC(14, 2),
    head_comment VARCHAR(1000),
    final_decided_by VARCHAR(255),
    final_decided_at TIMESTAMP,
    approved_amount NUMERIC(14, 2),
    final_comment VARCHAR(1000),
    withdrawn_at TIMESTAMP,
    report_summary VARCHAR(4000),
    report_actual_cost NUMERIC(14, 2),
    report_document_id BIGINT REFERENCES stored_documents(id),
    report_submitted_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_travel_requests_staff ON travel_requests(staff_profile_id, departure_date);
CREATE INDEX idx_travel_requests_status ON travel_requests(status);

CREATE TABLE travel_cost_lines (
    travel_request_id BIGINT NOT NULL REFERENCES travel_requests(id) ON DELETE CASCADE,
    line_no INT NOT NULL,
    category VARCHAR(20) NOT NULL,
    description VARCHAR(200),
    amount NUMERIC(14, 2) NOT NULL,
    PRIMARY KEY (travel_request_id, line_no)
);

INSERT INTO permissions (name) VALUES ('TRAVEL_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN', 'FINANCE_OFFICER') AND p.name = 'TRAVEL_MANAGE'
ON CONFLICT DO NOTHING;
