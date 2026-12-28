-- Who did what, and when. Written in the transaction of the action itself. No personal data: only IDs, fixed names and values
-- that the module audit chooses. No foreign keys: an entry is evidence of its own and must not depend on other rows.
CREATE TABLE audit_log (
    -- The database creates the ID and the time, and the application has no right to choose them.
    id uuid NOT NULL DEFAULT uuidv7() CONSTRAINT audit_log_pkey PRIMARY KEY,
    actor_type text NOT NULL CONSTRAINT audit_log_actor_type_known CHECK (actor_type IN ('ACCOUNT', 'COMMAND')),
    actor_id uuid,
    action text NOT NULL CONSTRAINT audit_log_action_known CHECK (action IN ('PASSWORD_CHANGED', 'PASSWORD_RESET', 'ROLE_GRANTED')),
    target_type text NOT NULL CONSTRAINT audit_log_target_type_known CHECK (target_type IN ('ACCOUNT')),
    target_id uuid NOT NULL,
    details jsonb NOT NULL CONSTRAINT audit_log_details_object CHECK (jsonb_typeof(details) = 'object'),
    -- Empty for a command. Finds the lines of the technical log. Created by the server for each request. Not the request ID of the
    -- API: a client can choose that one, and what it writes there could never be deleted here.
    correlation_id uuid,
    -- The start of the transaction.
    created_at timestamptz NOT NULL DEFAULT now(),
    -- An entry of an account without its ID is a mistake, not a command.
    CONSTRAINT audit_log_actor_complete CHECK ((actor_type = 'ACCOUNT') = (actor_id IS NOT NULL))
);

CREATE INDEX audit_log_created_at_idx ON audit_log (created_at);
CREATE INDEX audit_log_target_idx ON audit_log (target_type, target_id);

-- Reading is granted by default (V1). Append-only for the application: nothing else, and not for id and created_at.
GRANT INSERT (actor_type, actor_id, action, target_type, target_id, details, correlation_id) ON audit_log TO cun_app;
