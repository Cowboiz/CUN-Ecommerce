-- V2 let the application change every column of an account, but it never changes the ID, the address or the time of the creation.
-- PostgreSQL ignores REVOKE UPDATE (column) while the right on the table exists, so that one goes first.
REVOKE UPDATE ON user_account FROM cun_app;
GRANT UPDATE (display_name, password_hash, status, security_version, updated_at) ON user_account TO cun_app;
