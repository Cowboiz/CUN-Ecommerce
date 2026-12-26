-- Every constraint has a name, because the name is what remains visible in logs and errors.

CREATE TABLE user_account (
    -- The application creates the ID. The check keeps other versions out, for example from a script.
    id uuid CONSTRAINT user_account_pkey PRIMARY KEY
        CONSTRAINT user_account_id_version CHECK (uuid_extract_version(id) IS NOT DISTINCT FROM 7),
    -- Stored only in its normal form, so the plain unique constraint is enough: printable ASCII without spaces, lower case.
    email text NOT NULL CONSTRAINT user_account_email_key UNIQUE
        CONSTRAINT user_account_email_normalized CHECK (email ~ '^[!-~]+$' AND email = lower(email))
        CONSTRAINT user_account_email_length CHECK (char_length(email) <= 254),
    -- Only a check of the format: {name}value, as DelegatingPasswordEncoder writes it, but not {noop}. It refuses ordinary plain text.
    -- It does not know whether the encoder exists, or whether the rest is a correct or strong hash.
    password_hash text NOT NULL
        CONSTRAINT user_account_password_hash_encoded CHECK (password_hash ~ '^\{[^{}]+\}.' AND password_hash NOT LIKE '{noop}%'),
    display_name text NOT NULL CONSTRAINT user_account_display_name_length CHECK (char_length(display_name) BETWEEN 1 AND 100),
    status text NOT NULL DEFAULT 'ACTIVE' CONSTRAINT user_account_status_known CHECK (status IN ('ACTIVE', 'LOCKED')),
    -- Ends sessions from M2-03 on. Not a version for optimistic locking.
    security_version integer NOT NULL DEFAULT 0 CONSTRAINT user_account_security_version_not_negative CHECK (security_version >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE user_role (
    user_id uuid NOT NULL CONSTRAINT user_role_user_id_fkey REFERENCES user_account,
    role text NOT NULL CONSTRAINT user_role_role_known CHECK (role IN ('CUSTOMER', 'SELLER', 'ADMIN')),
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT user_role_pkey PRIMARY KEY (user_id, role)
);

-- Reading is granted by default (V1). No DELETE: accounts are locked, not deleted, and nothing removes a role yet.
GRANT INSERT, UPDATE ON user_account TO cun_app;
GRANT INSERT ON user_role TO cun_app;
