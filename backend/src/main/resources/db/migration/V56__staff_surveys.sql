-- Staff surveys and quick polls. HR writes the questions and chooses the audience (all staff, academic or non-academic
-- staff, and/or chosen units with their sub-units) and an open and close date. A survey is either named (each response
-- records who gave it) or anonymous: then survey_responses holds no user, no time and no author, and only
-- survey_participations records that a person has answered, so each person answers once.

CREATE TABLE surveys (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    kind VARCHAR(20) NOT NULL,
    audience_category VARCHAR(20),
    anonymous BOOLEAN NOT NULL DEFAULT FALSE,
    opens_on DATE NOT NULL,
    closes_on DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    published_at TIMESTAMP,
    published_by VARCHAR(255),
    closed_at TIMESTAMP,
    closed_by VARCHAR(255),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_surveys_status ON surveys(status, closes_on);

CREATE TABLE survey_units (
    survey_id BIGINT NOT NULL REFERENCES surveys(id) ON DELETE CASCADE,
    org_unit_id BIGINT NOT NULL REFERENCES org_units(id),
    PRIMARY KEY (survey_id, org_unit_id)
);

CREATE TABLE survey_questions (
    id BIGSERIAL PRIMARY KEY,
    survey_id BIGINT NOT NULL REFERENCES surveys(id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    type VARCHAR(20) NOT NULL,
    prompt VARCHAR(500) NOT NULL,
    required BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_survey_questions_survey ON survey_questions(survey_id, position);

CREATE TABLE survey_question_options (
    question_id BIGINT NOT NULL REFERENCES survey_questions(id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    label VARCHAR(300) NOT NULL,
    PRIMARY KEY (question_id, position)
);

CREATE TABLE survey_participations (
    id BIGSERIAL PRIMARY KEY,
    survey_id BIGINT NOT NULL REFERENCES surveys(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id),
    responded_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (survey_id, user_id)
);
CREATE INDEX idx_survey_participations_user ON survey_participations(user_id);

-- user_id and submitted_at stay NULL for anonymous surveys.
CREATE TABLE survey_responses (
    id BIGSERIAL PRIMARY KEY,
    survey_id BIGINT NOT NULL REFERENCES surveys(id) ON DELETE CASCADE,
    user_id BIGINT REFERENCES users(id),
    submitted_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_survey_responses_survey ON survey_responses(survey_id);

-- One row per answer; a multiple-choice question has one row per option ticked. Yes/no is choice 0 (yes) or 1 (no).
CREATE TABLE survey_answers (
    id BIGSERIAL PRIMARY KEY,
    response_id BIGINT NOT NULL REFERENCES survey_responses(id) ON DELETE CASCADE,
    question_id BIGINT NOT NULL REFERENCES survey_questions(id) ON DELETE CASCADE,
    choice INTEGER,
    rating INTEGER,
    text_value TEXT,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_survey_answers_response ON survey_answers(response_id);
CREATE INDEX idx_survey_answers_question ON survey_answers(question_id);

INSERT INTO permissions (name) VALUES ('SURVEY_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'SURVEY_MANAGE'
ON CONFLICT DO NOTHING;
