-- Research grants & publications. Staff already record publications in academic_publications (V20); this extends
-- that table with the full reference (authors in order, volume, pages, indexing), the research office's verification
-- and the staff member's choice to show verified entries on their profile. Co-authors who are university staff are
-- linked through academic_publication_authors and see the entry on their own list. Grants and research projects are
-- new, with their investigators and the interim and final reports the research office asks for.

ALTER TABLE academic_publications DROP CONSTRAINT IF EXISTS academic_publications_category_check;
ALTER TABLE academic_publications ADD CONSTRAINT academic_publications_category_check
    CHECK (category IN ('JOURNAL', 'BOOK', 'BOOK_CHAPTER', 'CONFERENCE', 'PATENT', 'OTHER'));
ALTER TABLE academic_publications ALTER COLUMN journal_publisher DROP NOT NULL;
ALTER TABLE academic_publications ALTER COLUMN title TYPE VARCHAR(500);
ALTER TABLE academic_publications ADD COLUMN volume VARCHAR(50);
ALTER TABLE academic_publications ADD COLUMN issue VARCHAR(50);
ALTER TABLE academic_publications ADD COLUMN pages VARCHAR(50);
ALTER TABLE academic_publications ADD COLUMN url VARCHAR(500);
ALTER TABLE academic_publications ADD COLUMN indexed_scopus BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE academic_publications ADD COLUMN indexed_wos BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE academic_publications ADD COLUMN indexed_other VARCHAR(100);
ALTER TABLE academic_publications ADD COLUMN verified_at TIMESTAMP;
ALTER TABLE academic_publications ADD COLUMN verified_by_name VARCHAR(200);
ALTER TABLE academic_publications ADD COLUMN show_on_profile BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX idx_academic_publications_staff ON academic_publications(staff_profile_id);

CREATE TABLE academic_publication_authors (
    id BIGSERIAL PRIMARY KEY,
    publication_id BIGINT NOT NULL REFERENCES academic_publications(id) ON DELETE CASCADE,
    position INT NOT NULL,
    name VARCHAR(200) NOT NULL,
    staff_profile_id BIGINT REFERENCES staff_profiles(id),
    show_on_profile BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (publication_id, position)
);
CREATE INDEX idx_publication_authors_staff ON academic_publication_authors(staff_profile_id);

CREATE TABLE research_grants (
    id BIGSERIAL PRIMARY KEY,
    recorded_by_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    title VARCHAR(300) NOT NULL,
    funder VARCHAR(200) NOT NULL,
    funder_type VARCHAR(20) NOT NULL CHECK (funder_type IN ('TETFUND', 'INTERNATIONAL', 'INDUSTRY', 'INTERNAL', 'OTHER')),
    amount NUMERIC(18,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    rate_to_naira NUMERIC(18,6) NOT NULL DEFAULT 1,
    start_date DATE,
    end_date DATE,
    status VARCHAR(20) NOT NULL CHECK (status IN ('APPLIED', 'AWARDED', 'ONGOING', 'COMPLETED', 'DECLINED')),
    external_pi_name VARCHAR(200),
    description VARCHAR(2000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_research_grants_recorded_by ON research_grants(recorded_by_id);

CREATE TABLE research_grant_investigators (
    id BIGSERIAL PRIMARY KEY,
    grant_id BIGINT NOT NULL REFERENCES research_grants(id) ON DELETE CASCADE,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    role VARCHAR(30) NOT NULL CHECK (role IN ('PRINCIPAL_INVESTIGATOR', 'CO_INVESTIGATOR')),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (grant_id, staff_profile_id)
);
CREATE INDEX idx_grant_investigators_staff ON research_grant_investigators(staff_profile_id);

CREATE TABLE research_grant_reports (
    id BIGSERIAL PRIMARY KEY,
    grant_id BIGINT NOT NULL REFERENCES research_grants(id) ON DELETE CASCADE,
    kind VARCHAR(10) NOT NULL CHECK (kind IN ('INTERIM', 'FINAL')),
    due_date DATE NOT NULL,
    summary VARCHAR(4000),
    document_id BIGINT REFERENCES stored_documents(id),
    submitted_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_grant_reports_grant ON research_grant_reports(grant_id);

INSERT INTO roles (name, description) VALUES
    ('RESEARCH_OFFICE', 'Research office: verifies publications, sets grant reporting dates and reads research output')
ON CONFLICT DO NOTHING;

INSERT INTO permissions (name) VALUES ('RESEARCH_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('RESEARCH_OFFICE', 'HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'RESEARCH_MANAGE'
ON CONFLICT DO NOTHING;

-- Research officers reach their pages through the staff portal's verified (step-up) mode.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'RESEARCH_OFFICE' AND p.name = 'HR_PORTAL_ACCESS'
ON CONFLICT DO NOTHING;
