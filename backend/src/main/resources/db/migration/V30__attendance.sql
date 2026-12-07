-- Attendance and timekeeping (com.uniservice.attendance).

CREATE TABLE attendance_records (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    work_date DATE NOT NULL,
    clock_in TIMESTAMP NOT NULL,
    clock_out TIMESTAMP,
    late BOOLEAN NOT NULL DEFAULT FALSE,
    manual_entry BOOLEAN NOT NULL DEFAULT FALSE,
    note VARCHAR(500),
    created_at TIMESTAMP, updated_at TIMESTAMP, created_by VARCHAR(255), updated_by VARCHAR(255),
    CONSTRAINT uq_attendance_staff_date UNIQUE (staff_profile_id, work_date)
);

CREATE INDEX ix_attendance_date ON attendance_records (work_date);

INSERT INTO permissions (name) VALUES ('ATTENDANCE_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'ATTENDANCE_MANAGE'
ON CONFLICT DO NOTHING;
