-- Public holidays & work calendar: the public holidays, university closures and other non-working days HR lists.
-- A day with no units applies to everyone; units include their sub-units (local closures).
-- Leave requests gain a working-day count (weekends and listed days skipped) that the annual balance now uses;
-- existing requests keep their old count so nobody's balance changes.

CREATE TABLE public_holidays (
    id BIGSERIAL PRIMARY KEY,
    holiday_date DATE NOT NULL,
    name VARCHAR(150) NOT NULL,
    holiday_type VARCHAR(30) NOT NULL,
    fixed_date BOOLEAN NOT NULL DEFAULT FALSE,
    notes VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_public_holiday_date_name UNIQUE (holiday_date, name)
);
CREATE INDEX idx_public_holidays_date ON public_holidays(holiday_date);

CREATE TABLE public_holiday_units (
    public_holiday_id BIGINT NOT NULL REFERENCES public_holidays(id) ON DELETE CASCADE,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    PRIMARY KEY (public_holiday_id, org_unit_id)
);

ALTER TABLE leave_requests ADD COLUMN working_days INT;
UPDATE leave_requests SET working_days = number_of_days;

INSERT INTO permissions (name) VALUES ('CALENDAR_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'CALENDAR_MANAGE'
ON CONFLICT DO NOTHING;
