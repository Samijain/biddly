-- Challenge 11d: Google's account ID ("sub" in its ID token). It never changes, unlike the email, so a Google
-- sign-in finds the account by it (R30). Null for password accounts; the unique index allows any number of nulls.
ALTER TABLE users ADD COLUMN google_subject VARCHAR(255);
CREATE UNIQUE INDEX uq_users_google_subject ON users (google_subject);
