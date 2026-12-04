-- Nobatik hardening migration (2026-11-20)
-- This project does not use Flyway/Liquibase; run this script manually
-- against each environment exactly once (it is idempotent).

-- 1) Support invalidation of JWTs issued before a password reset.
ALTER TABLE public.users
    ADD COLUMN IF NOT EXISTS password_changed_at timestamp with time zone;

-- 2) Reliable, case-insensitive and whitespace-insensitive duplicate
--    prevention for service names within the same provider.
--    Run the check below first; it must return no rows:
--
--    SELECT provider_id, lower(btrim(service_name)), count(*)
--    FROM public.services
--    GROUP BY provider_id, lower(btrim(service_name))
--    HAVING count(*) > 1;
CREATE UNIQUE INDEX IF NOT EXISTS uq_services_provider_name_ci
    ON public.services (provider_id, lower(btrim(service_name)));

-- 3) Enforce the draft policy for pre-existing data: services belonging to
--    providers that are not APPROVED must not stay published.
UPDATE public.services s
SET is_active = FALSE
FROM public.providers p
WHERE p.provider_id = s.provider_id
  AND p.approval_status <> 'APPROVED'
  AND s.is_active = TRUE;
