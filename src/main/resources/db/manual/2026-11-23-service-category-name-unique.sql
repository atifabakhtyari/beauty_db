-- Nobatik migration (2026-11-23)
-- Adds database-level duplicate protection for service category names.
-- This project does not use Flyway/Liquibase; run this script manually
-- against each environment exactly once (it is idempotent).
--
-- No existing row is modified or deleted. Run the pre-check first; it must
-- return no rows before applying the index:
--
--   SELECT lower(btrim(name)), count(*)
--   FROM public.service_categories
--   GROUP BY 1
--   HAVING count(*) > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uq_service_categories_name_ci
    ON public.service_categories (lower(btrim(name)));
