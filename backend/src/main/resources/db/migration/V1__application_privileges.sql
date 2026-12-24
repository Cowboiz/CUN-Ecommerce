-- The application role may use the schema, but not create anything in it.
GRANT USAGE ON SCHEMA cun TO cun_app;

-- Tables created later by the migration role are readable by the application.
-- Writing is never a default: each migration grants INSERT, UPDATE or DELETE for its own tables, so that
-- append-only tables such as the audit log stay append-only.
ALTER DEFAULT PRIVILEGES FOR ROLE cun_migration IN SCHEMA cun GRANT SELECT ON TABLES TO cun_app;

-- PostgreSQL lets every role execute new functions. This default can only be removed for all schemas at once.
ALTER DEFAULT PRIVILEGES FOR ROLE cun_migration REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
