-- Casual & contract staff. Temporary workers are ordinary staff records (staff_profiles, employment type CONTRACT or
-- ADJUNCT); an engagement is one spell of temporary work for one of them: its type (casual daily-paid, fixed-term
-- contract, visiting/adjunct, consultant), unit, dates, pay basis and amount, and who pays for it. A renewal is a new
-- engagement pointing at the one it renews. Days (or sessions) worked are entered per month; for casual daily-paid
-- workers without an entry the days are taken from attendance. Reminders go out 60, 30 and 7 days before the end date
-- to the unit head and HR; an engagement that ends without renewal disables the person's access as separation does.

CREATE TABLE staff_engagements (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    engagement_type VARCHAR(20) NOT NULL,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    role_title VARCHAR(150) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    pay_basis VARCHAR(20) NOT NULL,
    rate NUMERIC(14, 2) NOT NULL,
    funding_source VARCHAR(200) NOT NULL,
    cost_centre VARCHAR(50),
    status VARCHAR(20) NOT NULL,
    renewed_from_id BIGINT UNIQUE REFERENCES staff_engagements(id),
    let_expire BOOLEAN NOT NULL DEFAULT FALSE,
    decision_note VARCHAR(1000),
    decided_by VARCHAR(255),
    decided_at TIMESTAMP,
    head_recommendation VARCHAR(20),
    head_comment VARCHAR(1000),
    head_recommended_by VARCHAR(255),
    head_recommended_at TIMESTAMP,
    access_deactivated BOOLEAN NOT NULL DEFAULT FALSE,
    ended_at TIMESTAMP,
    notes VARCHAR(1000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT chk_staff_engagements_dates CHECK (end_date >= start_date),
    CONSTRAINT chk_staff_engagements_rate CHECK (rate >= 0)
);
CREATE INDEX idx_staff_engagements_staff ON staff_engagements(staff_profile_id, start_date);
CREATE INDEX idx_staff_engagements_status_end ON staff_engagements(status, end_date);
CREATE INDEX idx_staff_engagements_unit ON staff_engagements(org_unit_id);

CREATE TABLE staff_engagement_work (
    id BIGSERIAL PRIMARY KEY,
    engagement_id BIGINT NOT NULL REFERENCES staff_engagements(id) ON DELETE CASCADE,
    period VARCHAR(7) NOT NULL,
    units NUMERIC(6, 2) NOT NULL,
    note VARCHAR(500),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_staff_engagement_work UNIQUE (engagement_id, period),
    CONSTRAINT chk_staff_engagement_work_units CHECK (units >= 0)
);

CREATE TABLE staff_engagement_reminders (
    id BIGSERIAL PRIMARY KEY,
    engagement_id BIGINT NOT NULL REFERENCES staff_engagements(id) ON DELETE CASCADE,
    days_before INT NOT NULL,
    sent_on DATE NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    CONSTRAINT uq_staff_engagement_reminders UNIQUE (engagement_id, days_before)
);

INSERT INTO permissions (name) VALUES ('ENGAGEMENT_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'ENGAGEMENT_MANAGE'
ON CONFLICT DO NOTHING;
