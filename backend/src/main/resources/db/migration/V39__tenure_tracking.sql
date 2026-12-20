-- Probation, confirmation of appointment, contract renewal and retirement tracking.
-- probation_end_date: when the probation period ends (null = not tracked here, e.g. staff confirmed before this system).
-- confirmed_on: date the appointment was confirmed.
ALTER TABLE staff_profiles ADD COLUMN probation_end_date DATE;
ALTER TABLE staff_profiles ADD COLUMN confirmed_on DATE;

-- Every confirmation, probation extension, contract renewal and advance notice, with who recorded it and why.
CREATE TABLE tenure_events (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    event_type VARCHAR(30) NOT NULL,
    previous_date DATE,
    new_date DATE,
    comment VARCHAR(1000),
    recorded_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_tenure_events_staff ON tenure_events(staff_profile_id, created_at);
-- Advance notices are sent once per staff member, kind and due date.
CREATE UNIQUE INDEX uq_tenure_events_notice ON tenure_events(staff_profile_id, event_type, new_date)
    WHERE event_type IN ('RETIREMENT_NOTICE', 'CONTRACT_NOTICE', 'PROBATION_NOTICE');
