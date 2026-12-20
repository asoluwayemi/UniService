-- The university's own name, logo and colour, shown on the sign-in page, in the app, in emails and on printouts.
-- A single row (id = 1); system administrators edit it from Settings.
CREATE TABLE institution_settings (
    id BIGINT PRIMARY KEY CHECK (id = 1),
    name VARCHAR(150) NOT NULL,
    short_name VARCHAR(30) NOT NULL,
    tagline VARCHAR(200),
    primary_color VARCHAR(7) NOT NULL,
    address VARCHAR(300),
    contact_email VARCHAR(150),
    website VARCHAR(200),
    logo BYTEA,
    logo_content_type VARCHAR(50),
    logo_updated_at TIMESTAMP,
    updated_at TIMESTAMP,
    updated_by VARCHAR(255)
);

INSERT INTO institution_settings (id, name, short_name, tagline, primary_color, updated_at)
VALUES (1, 'UniService', 'UniService', 'University Staff Management', '#1d4ed8', CURRENT_TIMESTAMP);
