-- Counts attempts per window. Temporary data without a link to an account: expired rows are deleted every hour.
CREATE TABLE auth_throttle (
    -- Which limit, such as REGISTRATION_ADDRESS. The values and limits themselves are settings of the application.
    scope text NOT NULL CONSTRAINT auth_throttle_scope_length CHECK (char_length(scope) BETWEEN 1 AND 40),
    -- SHA-256, so no readable address is stored. A pseudonym, not anonymous: all addresses can be tried.
    key_hash bytea NOT NULL CONSTRAINT auth_throttle_key_hash_length CHECK (octet_length(key_hash) = 32),
    window_start timestamptz NOT NULL,
    attempts integer NOT NULL CONSTRAINT auth_throttle_attempts_positive CHECK (attempts > 0),
    CONSTRAINT auth_throttle_pkey PRIMARY KEY (scope, key_hash)
);

GRANT INSERT, UPDATE, DELETE ON auth_throttle TO cun_app;
