-- A parent may add an authenticator app and unlock with its 6-digit code as well as
-- their 4-digit PIN (user, 2026-11-30). Secrets are stored encrypted with the token
-- encryption key, like Google tokens; the last used step stops a code working twice.
ALTER TABLE family_member
    ADD COLUMN totp_secret VARCHAR(255),
    ADD COLUMN totp_pending_secret VARCHAR(255),
    ADD COLUMN totp_last_step BIGINT;
