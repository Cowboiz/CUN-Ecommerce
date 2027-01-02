-- Each granted role gets an identity of its own. A session remembers the one that it logged in with, so a role that is granted later,
-- or removed and granted again, gives nothing to sessions that are open already (E4 in docs/M3_DECISIONS.md).
-- The default is calculated for every existing row too, and for the application of M2, which does not know this column.
ALTER TABLE user_role
    ADD COLUMN grant_id uuid NOT NULL DEFAULT gen_random_uuid() CONSTRAINT user_role_grant_id_key UNIQUE;
