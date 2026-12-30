-- Run against the test database with psql -X and ON_ERROR_STOP.
BEGIN READ ONLY;
WITH checks AS (
    SELECT current_database() AS db,
           EXISTS (SELECT 1 FROM public.flyway_schema_history
                   WHERE version = '4' AND success) AS v4_ok,
           to_regclass('public.repair_verifications') IS NOT NULL AS repairs_table,
           EXISTS (SELECT 1 FROM public.flyway_schema_history
                   WHERE version = '6' AND success) AS v6_ok,
           to_regclass('public.alertmanager_events') IS NOT NULL AS events_table
)
SELECT *, (db = 'adivex_migration_test' AND v4_ok AND repairs_table
           AND v6_ok AND events_table) AS ready
FROM checks
\gset
\echo Database :db
\echo V4 :v4_ok | repair_verifications :repairs_table
\echo V6 :v6_ok | alertmanager_events :events_table
\if :ready
    COMMIT;
\else
    DO $$ BEGIN RAISE EXCEPTION 'Check the test database, V4/V6 history and tables. No changes made.'; END $$;
\endif
