-- Links for a forgotten password. A row disappears when a newer link replaces it or, at the latest, some time after its end.
CREATE TABLE password_reset_token (
    id uuid NOT NULL DEFAULT uuidv7() CONSTRAINT password_reset_token_pkey PRIMARY KEY,
    user_id uuid NOT NULL CONSTRAINT password_reset_token_user_id_fkey REFERENCES user_account,
    -- SHA-256 of the token. The token itself is only in the email. A fast hash is enough, because nobody can guess 256 random bits.
    token_hash bytea NOT NULL CONSTRAINT password_reset_token_token_hash_key UNIQUE
        CONSTRAINT password_reset_token_token_hash_length CHECK (octet_length(token_hash) = 32),
    expires_at timestamptz NOT NULL,
    -- Set by the one successful use.
    used_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT password_reset_token_expires_later CHECK (expires_at > created_at)
);

-- All links of one account are ended together.
CREATE INDEX password_reset_token_user_id_idx ON password_reset_token (user_id);

-- Reading is granted by default (V1). A link never changes its account, hash or end, so only used_at may be updated.
GRANT INSERT (user_id, token_hash, expires_at), UPDATE (used_at), DELETE ON password_reset_token TO cun_app;
