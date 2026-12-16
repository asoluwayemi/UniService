-- Temporary lockout after repeated failed sign-ins. The count resets on a successful sign-in, a password reset or
-- when the lock is applied; locked_until is when sign-in is allowed again.
ALTER TABLE users ADD COLUMN failed_login_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN locked_until TIMESTAMP;
