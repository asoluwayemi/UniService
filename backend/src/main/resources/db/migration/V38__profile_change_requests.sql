-- Staff ask HR to change sensitive record details (bank account, legal name, date of birth, gender, nationality, NIN,
-- TIN). HR approves or rejects; an approved request applies the change and keeps the before and after values, so
-- every change to these details is on record with who asked, who approved and why.
CREATE TABLE profile_change_requests (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    requested_by_user_id BIGINT NOT NULL REFERENCES users(id),
    change_type VARCHAR(30) NOT NULL,
    requested_values VARCHAR(2000) NOT NULL,
    previous_values VARCHAR(2000),
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reviewed_by VARCHAR(255),
    reviewed_at TIMESTAMP,
    review_comment VARCHAR(1000),
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255)
);

CREATE INDEX ix_profile_change_requests_staff ON profile_change_requests (staff_profile_id, created_at);
CREATE INDEX ix_profile_change_requests_status ON profile_change_requests (status, created_at);
-- At most one open request of each kind per person.
CREATE UNIQUE INDEX uq_profile_change_requests_open ON profile_change_requests (staff_profile_id, change_type)
    WHERE status = 'PENDING';
