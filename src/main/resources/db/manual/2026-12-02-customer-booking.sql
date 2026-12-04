-- Nobatik customer dashboard / booking / payment simulation migration
-- 2026-12-02
--
-- This project manages schema changes with manual, idempotent SQL scripts
-- (no Flyway/Liquibase). Run this file once per environment:
--
--   psql -U postgres -d booking_db      -v ON_ERROR_STOP=1 -f <this file>
--   psql -U postgres -d booking_db_test -v ON_ERROR_STOP=1 -f <this file>
--
-- The script never deletes or rewrites business records. The only UPDATE it
-- performs is a best-effort backfill of providers.city_id from the existing
-- free-text providers.city value.
--
-- Pre-checks (both must return no rows before applying):
--
--   SELECT appointment_id FROM public.payments
--   WHERE status = 'SUCCEEDED'
--   GROUP BY appointment_id HAVING count(*) > 1;
--
--   SELECT provider_id, lower(btrim(city)), count(*)
--   FROM public.providers GROUP BY 1,2 HAVING count(*) > 1;

-- ---------------------------------------------------------------------------
-- 1. Provinces and cities (database-backed reference data)
-- ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS public.provinces (
    province_id bigserial PRIMARY KEY,
    name        character varying(100) NOT NULL,
    CONSTRAINT uq_provinces_name UNIQUE (name)
);

CREATE TABLE IF NOT EXISTS public.cities (
    city_id     bigserial PRIMARY KEY,
    province_id bigint NOT NULL,
    name        character varying(100) NOT NULL,
    CONSTRAINT uq_cities_province_name UNIQUE (province_id, name)
);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_cities_province'
    ) THEN
        ALTER TABLE public.cities
            ADD CONSTRAINT fk_cities_province
            FOREIGN KEY (province_id)
            REFERENCES public.provinces (province_id)
            ON DELETE CASCADE;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_cities_province
    ON public.cities (province_id);

-- Stable identifiers for the 31 official provinces of Iran.
INSERT INTO public.provinces (province_id, name) VALUES
    (1,  'تهران'),
    (2,  'البرز'),
    (3,  'اصفهان'),
    (4,  'خراسان رضوی'),
    (5,  'فارس'),
    (6,  'خوزستان'),
    (7,  'آذربایجان شرقی'),
    (8,  'آذربایجان غربی'),
    (9,  'اردبیل'),
    (10, 'بوشهر'),
    (11, 'چهارمحال و بختیاری'),
    (12, 'خراسان جنوبی'),
    (13, 'خراسان شمالی'),
    (14, 'زنجان'),
    (15, 'سمنان'),
    (16, 'سیستان و بلوچستان'),
    (17, 'قزوین'),
    (18, 'قم'),
    (19, 'کردستان'),
    (20, 'کرمان'),
    (21, 'کرمانشاه'),
    (22, 'کهگیلویه و بویراحمد'),
    (23, 'گلستان'),
    (24, 'گیلان'),
    (25, 'لرستان'),
    (26, 'مازندران'),
    (27, 'مرکزی'),
    (28, 'هرمزگان'),
    (29, 'همدان'),
    (30, 'یزد'),
    (31, 'ایلام')
ON CONFLICT DO NOTHING;

SELECT setval(
    pg_get_serial_sequence('public.provinces', 'province_id'),
    GREATEST((SELECT max(province_id) FROM public.provinces), 1),
    true
);

-- Starter city dataset: capital + major cities of each province.
-- It is intentionally a curated subset; more cities can be added later
-- without touching application code.
INSERT INTO public.cities (province_id, name)
SELECT p.province_id, v.city_name
FROM (VALUES
    ('تهران', 'تهران'), ('تهران', 'اسلامشهر'), ('تهران', 'شهریار'),
    ('تهران', 'ورامین'), ('تهران', 'رباط کریم'), ('تهران', 'پردیس'),
    ('البرز', 'کرج'), ('البرز', 'فردیس'), ('البرز', 'نظرآباد'),
    ('البرز', 'هشتگرد'),
    ('اصفهان', 'اصفهان'), ('اصفهان', 'کاشان'), ('اصفهان', 'خمینی شهر'),
    ('اصفهان', 'نجف آباد'), ('اصفهان', 'شاهین شهر'),
    ('خراسان رضوی', 'مشهد'), ('خراسان رضوی', 'نیشابور'),
    ('خراسان رضوی', 'سبزوار'), ('خراسان رضوی', 'تربت حیدریه'),
    ('خراسان رضوی', 'قوچان'),
    ('فارس', 'شیراز'), ('فارس', 'مرودشت'), ('فارس', 'کازرون'),
    ('فارس', 'جهرم'), ('فارس', 'فسا'),
    ('خوزستان', 'اهواز'), ('خوزستان', 'آبادان'), ('خوزستان', 'خرمشهر'),
    ('خوزستان', 'دزفول'), ('خوزستان', 'بهبهان'),
    ('آذربایجان شرقی', 'تبریز'), ('آذربایجان شرقی', 'مراغه'),
    ('آذربایجان شرقی', 'مرند'), ('آذربایجان شرقی', 'اهر'),
    ('آذربایجان شرقی', 'میانه'),
    ('آذربایجان غربی', 'ارومیه'), ('آذربایجان غربی', 'خوی'),
    ('آذربایجان غربی', 'میاندوآب'), ('آذربایجان غربی', 'مهاباد'),
    ('آذربایجان غربی', 'بوکان'),
    ('اردبیل', 'اردبیل'), ('اردبیل', 'پارس آباد'),
    ('اردبیل', 'مشگین شهر'), ('اردبیل', 'خلخال'),
    ('بوشهر', 'بوشهر'), ('بوشهر', 'برازجان'), ('بوشهر', 'گناوه'),
    ('بوشهر', 'خورموج'), ('بوشهر', 'کنگان'),
    ('چهارمحال و بختیاری', 'شهرکرد'), ('چهارمحال و بختیاری', 'بروجن'),
    ('چهارمحال و بختیاری', 'فارسان'), ('چهارمحال و بختیاری', 'سامان'),
    ('خراسان جنوبی', 'بیرجند'), ('خراسان جنوبی', 'قائن'),
    ('خراسان جنوبی', 'طبس'), ('خراسان جنوبی', 'فردوس'),
    ('خراسان شمالی', 'بجنورد'), ('خراسان شمالی', 'شیروان'),
    ('خراسان شمالی', 'اسفراین'), ('خراسان شمالی', 'آشخانه'),
    ('زنجان', 'زنجان'), ('زنجان', 'ابهر'), ('زنجان', 'خرمدره'),
    ('زنجان', 'قیدار'),
    ('سمنان', 'سمنان'), ('سمنان', 'شاهرود'), ('سمنان', 'گرمسار'),
    ('سمنان', 'دامغان'),
    ('سیستان و بلوچستان', 'زاهدان'), ('سیستان و بلوچستان', 'زابل'),
    ('سیستان و بلوچستان', 'ایرانشهر'), ('سیستان و بلوچستان', 'چابهار'),
    ('سیستان و بلوچستان', 'سراوان'),
    ('قزوین', 'قزوین'), ('قزوین', 'تاکستان'), ('قزوین', 'آبیک'),
    ('قزوین', 'بوئین زهرا'),
    ('قم', 'قم'),
    ('کردستان', 'سنندج'), ('کردستان', 'سقز'), ('کردستان', 'مریوان'),
    ('کردستان', 'بانه'), ('کردستان', 'قروه'),
    ('کرمان', 'کرمان'), ('کرمان', 'سیرجان'), ('کرمان', 'رفسنجان'),
    ('کرمان', 'بم'), ('کرمان', 'جیرفت'),
    ('کرمانشاه', 'کرمانشاه'), ('کرمانشاه', 'اسلام آباد غرب'),
    ('کرمانشاه', 'هرسین'), ('کرمانشاه', 'سنقر'), ('کرمانشاه', 'پاوه'),
    ('کهگیلویه و بویراحمد', 'یاسوج'), ('کهگیلویه و بویراحمد', 'دوگنبدان'),
    ('کهگیلویه و بویراحمد', 'دهدشت'), ('کهگیلویه و بویراحمد', 'لیکک'),
    ('گلستان', 'گرگان'), ('گلستان', 'گنبد کاووس'),
    ('گلستان', 'علی آباد کتول'), ('گلستان', 'بندر ترکمن'),
    ('گلستان', 'آزادشهر'),
    ('گیلان', 'رشت'), ('گیلان', 'لاهیجان'), ('گیلان', 'بندر انزلی'),
    ('گیلان', 'آستارا'), ('گیلان', 'لنگرود'),
    ('لرستان', 'خرم آباد'), ('لرستان', 'بروجرد'), ('لرستان', 'دورود'),
    ('لرستان', 'الیگودرز'), ('لرستان', 'کوهدشت'),
    ('مازندران', 'ساری'), ('مازندران', 'بابل'), ('مازندران', 'آمل'),
    ('مازندران', 'قائم شهر'), ('مازندران', 'نوشهر'), ('مازندران', 'چالوس'),
    ('مرکزی', 'اراک'), ('مرکزی', 'ساوه'), ('مرکزی', 'خمین'),
    ('مرکزی', 'محلات'),
    ('هرمزگان', 'بندرعباس'), ('هرمزگان', 'قشم'), ('هرمزگان', 'میناب'),
    ('هرمزگان', 'بندرلنگه'),
    ('همدان', 'همدان'), ('همدان', 'ملایر'), ('همدان', 'نهاوند'),
    ('همدان', 'تویسرکان'),
    ('یزد', 'یزد'), ('یزد', 'میبد'), ('یزد', 'اردکان'), ('یزد', 'بافق'),
    ('ایلام', 'ایلام'), ('ایلام', 'ایوان'), ('ایلام', 'دهلران'),
    ('ایلام', 'آبدانان')
) AS v(province_name, city_name)
JOIN public.provinces p ON p.name = v.province_name
ON CONFLICT (province_id, name) DO NOTHING;

-- ---------------------------------------------------------------------------
-- 2. Structured provider -> city link (nullable; existing rows are untouched)
-- ---------------------------------------------------------------------------

ALTER TABLE public.providers
    ADD COLUMN IF NOT EXISTS city_id bigint;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_providers_city'
    ) THEN
        ALTER TABLE public.providers
            ADD CONSTRAINT fk_providers_city
            FOREIGN KEY (city_id)
            REFERENCES public.cities (city_id)
            ON DELETE SET NULL;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_providers_city
    ON public.providers (city_id);

-- Best-effort backfill only. Providers keep their free-text city, and the
-- customer search accepts either the structured city_id or the legacy text.
UPDATE public.providers p
SET city_id = (
    SELECT min(c.city_id)
    FROM public.cities c
    WHERE lower(btrim(c.name)) = lower(btrim(p.city))
)
WHERE p.city_id IS NULL;

-- ---------------------------------------------------------------------------
-- 3. Service audiences (reference data)
-- ---------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS public.service_audiences (
    audience_id bigserial PRIMARY KEY,
    code        character varying(30) NOT NULL,
    name        character varying(100) NOT NULL,
    CONSTRAINT uq_service_audiences_code UNIQUE (code)
);

INSERT INTO public.service_audiences (code, name) VALUES
    ('WOMEN', 'خانم'),
    ('MEN', 'آقا'),
    ('CHILDREN', 'کودک')
ON CONFLICT (code) DO NOTHING;

ALTER TABLE public.services
    ADD COLUMN IF NOT EXISTS audience_id bigint;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_services_audience'
    ) THEN
        ALTER TABLE public.services
            ADD CONSTRAINT fk_services_audience
            FOREIGN KEY (audience_id)
            REFERENCES public.service_audiences (audience_id)
            ON DELETE SET NULL;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_services_audience
    ON public.services (audience_id);

-- ---------------------------------------------------------------------------
-- 4. Booking / quote / payment lifecycle
-- ---------------------------------------------------------------------------

-- A quote is an appointment in PENDING_PAYMENT. It does not reserve the slot,
-- so the existing overlap constraint (which only covers BOOKED) is unchanged.
ALTER TYPE public.appointment_status
    ADD VALUE IF NOT EXISTS 'PENDING_PAYMENT';

ALTER TABLE public.appointments
    ADD COLUMN IF NOT EXISTS expires_at timestamp with time zone;

CREATE INDEX IF NOT EXISTS idx_appointments_provider_status_start
    ON public.appointments (provider_id, status, start_at);

-- Database-level protection against double successful payment. The string
-- literal is safe here because the enum value existed before this script.
CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_one_success_per_appointment
    ON public.payments (appointment_id)
    WHERE status = 'SUCCEEDED';

-- ---------------------------------------------------------------------------
-- 5. Customer search indexes
-- ---------------------------------------------------------------------------

CREATE INDEX IF NOT EXISTS idx_services_active_category
    ON public.services (is_active, category_id);

CREATE INDEX IF NOT EXISTS idx_services_active_price
    ON public.services (is_active, price);

CREATE INDEX IF NOT EXISTS idx_providers_approved_active
    ON public.providers (approval_status, is_active);
