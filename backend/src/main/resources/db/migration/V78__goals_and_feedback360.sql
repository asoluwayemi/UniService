-- Performance goals and 360 feedback, both feeding the yearly appraisal.
--
-- Goals: each appraisal year a staff member drafts 3-8 weighted goals (weights add up to 100) and submits them to
-- their supervisor (the head the appraisal would send them to), who agrees them or sends them back. During the year
-- the staff member records progress (with optional evidence) and the supervisor may comment; both record a mid-year
-- check-in. At year end the supervisor rates each goal 1-5; the weighted score can be carried into the appraisal form.
--
-- 360 feedback: HR (FEEDBACK360_MANAGE) opens a round with a short question set. Each included person nominates
-- 3-8 raters, the supervisor approves the list (and may add raters), and raters answer. Answers are stored without
-- any link to the rater: feedback360_raters only records that someone has answered, feedback360_responses holds what
-- was said, so nobody (HR included) can tie an answer to a person.

CREATE TABLE goal_plans (
    id BIGSERIAL PRIMARY KEY,
    staff_profile_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    year INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    supervisor_id BIGINT REFERENCES users(id),
    supervisor_comment VARCHAR(2000),
    submitted_at TIMESTAMP,
    agreed_at TIMESTAMP,
    mid_year_staff_note VARCHAR(2000),
    mid_year_staff_at TIMESTAMP,
    mid_year_supervisor_note VARCHAR(2000),
    mid_year_supervisor_at TIMESTAMP,
    final_score NUMERIC(4, 2),
    scored_at TIMESTAMP,
    carried_to_appraisal_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (staff_profile_id, year)
);
CREATE INDEX idx_goal_plans_supervisor ON goal_plans(supervisor_id, status);

CREATE TABLE goals (
    id BIGSERIAL PRIMARY KEY,
    plan_id BIGINT NOT NULL REFERENCES goal_plans(id) ON DELETE CASCADE,
    sort_order INT NOT NULL,
    title VARCHAR(200) NOT NULL,
    description VARCHAR(2000),
    measure VARCHAR(1000) NOT NULL,
    weight INT NOT NULL,
    due_date DATE NOT NULL,
    progress_percent INT NOT NULL DEFAULT 0,
    supervisor_rating INT,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_goals_plan ON goals(plan_id, sort_order);

CREATE TABLE goal_updates (
    id BIGSERIAL PRIMARY KEY,
    goal_id BIGINT NOT NULL REFERENCES goals(id) ON DELETE CASCADE,
    author_id BIGINT NOT NULL REFERENCES users(id),
    by_supervisor BOOLEAN NOT NULL,
    percent INT,
    note VARCHAR(2000) NOT NULL,
    document_id BIGINT REFERENCES stored_documents(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);
CREATE INDEX idx_goal_updates_goal ON goal_updates(goal_id, created_at);

-- The supervisor's weighted goal score (1-5), carried in from the goal plan.
ALTER TABLE appraisal_forms ADD COLUMN goal_score NUMERIC(4, 2);

CREATE TABLE feedback360_rounds (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    opens_on DATE NOT NULL,
    closes_on DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE feedback360_questions (
    id BIGSERIAL PRIMARY KEY,
    round_id BIGINT NOT NULL REFERENCES feedback360_rounds(id) ON DELETE CASCADE,
    sort_order INT NOT NULL,
    text VARCHAR(300) NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE feedback360_participants (
    id BIGSERIAL PRIMARY KEY,
    round_id BIGINT NOT NULL REFERENCES feedback360_rounds(id) ON DELETE CASCADE,
    subject_id BIGINT NOT NULL REFERENCES staff_profiles(id),
    supervisor_id BIGINT REFERENCES users(id),
    status VARCHAR(20) NOT NULL,
    supervisor_comment VARCHAR(1000),
    appraisal_form_id BIGINT REFERENCES appraisal_forms(id),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (round_id, subject_id)
);
CREATE INDEX idx_feedback360_participants_supervisor ON feedback360_participants(supervisor_id, status);
CREATE INDEX idx_feedback360_participants_form ON feedback360_participants(appraisal_form_id);

CREATE TABLE feedback360_raters (
    id BIGSERIAL PRIMARY KEY,
    participant_id BIGINT NOT NULL REFERENCES feedback360_participants(id) ON DELETE CASCADE,
    rater_id BIGINT NOT NULL REFERENCES users(id),
    relationship VARCHAR(20) NOT NULL,
    added_by_supervisor BOOLEAN NOT NULL DEFAULT FALSE,
    answered_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255),
    UNIQUE (participant_id, rater_id)
);
CREATE INDEX idx_feedback360_raters_rater ON feedback360_raters(rater_id);

-- No rater column on purpose; self_rating marks the subject's own answers.
CREATE TABLE feedback360_responses (
    id BIGSERIAL PRIMARY KEY,
    participant_id BIGINT NOT NULL REFERENCES feedback360_participants(id) ON DELETE CASCADE,
    self_rating BOOLEAN NOT NULL,
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

CREATE TABLE feedback360_answers (
    id BIGSERIAL PRIMARY KEY,
    response_id BIGINT NOT NULL REFERENCES feedback360_responses(id) ON DELETE CASCADE,
    question_id BIGINT NOT NULL REFERENCES feedback360_questions(id) ON DELETE CASCADE,
    score INT NOT NULL,
    comment VARCHAR(2000),
    created_at TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(255),
    updated_by VARCHAR(255)
);

INSERT INTO permissions (name) VALUES ('FEEDBACK360_MANAGE') ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name IN ('HR_ADMIN', 'SYSTEM_ADMIN') AND p.name = 'FEEDBACK360_MANAGE'
ON CONFLICT DO NOTHING;
