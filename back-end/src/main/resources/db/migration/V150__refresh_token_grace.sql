-- A renewed sign-in whose answer never reached the device (the app closed, the Wi-Fi dropped) left the device with the
-- token just replaced, and its next renewal signed the person out (2026-11-30). The replaced token now stays good for a few
-- minutes while the new one hasn't been used (app.security.session.refresh-grace-minutes).
ALTER TABLE user_sessions ADD COLUMN previous_token_id uuid;
ALTER TABLE user_sessions ADD COLUMN previous_refresh_token_hash text;
ALTER TABLE user_sessions ADD COLUMN rotated_at timestamptz;
CREATE INDEX idx_user_sessions_previous_token_id ON user_sessions (previous_token_id) WHERE previous_token_id IS NOT NULL;
