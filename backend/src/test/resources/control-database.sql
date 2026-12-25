-- A second database without a mark, where the application could destroy data. The tests must never reach it.
-- Its schema cun is empty, so Flyway would migrate it if TestDatabaseGuard let it pass.
-- Used by com.cun.fixture.TestDatabase and scripts/test-database.ps1, as the administrator, connected to "control".
CREATE SCHEMA cun AUTHORIZATION cun_migration;
CREATE TABLE public.precious AS SELECT generate_series(1, 100) AS id;
GRANT ALL ON SCHEMA cun, public TO cun_app, cun_migration;
GRANT ALL ON public.precious TO cun_app, cun_migration;
