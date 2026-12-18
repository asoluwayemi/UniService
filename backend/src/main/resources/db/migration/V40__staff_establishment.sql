-- Staff establishment: the number of approved posts for each rank in each department or unit.
-- A post is "filled" by active staff in that unit whose designation matches the post's designation.
CREATE TABLE establishment_posts (
    id BIGSERIAL PRIMARY KEY,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    category VARCHAR(20) NOT NULL,
    designation VARCHAR(150) NOT NULL,
    grade_level INTEGER,
    approved_count INTEGER NOT NULL CHECK (approved_count >= 0),
    notes VARCHAR(1000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE UNIQUE INDEX uq_establishment_posts_unit_designation
    ON establishment_posts(org_unit_id, LOWER(designation));

-- A vacancy can be raised against an approved post; publishing it then checks that a post is free.
ALTER TABLE job_vacancies ADD COLUMN establishment_post_id BIGINT REFERENCES establishment_posts(id);
CREATE INDEX idx_job_vacancies_post ON job_vacancies(establishment_post_id);
