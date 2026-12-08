\set ON_ERROR_STOP on

BEGIN;

SELECT pg_advisory_xact_lock(20261209, 8180);

INSERT INTO specialisations (name)
VALUES ('Cardiology'), ('Paediatrics'), ('Dermatology'), ('Orthopaedics')
ON CONFLICT (name) DO NOTHING;

INSERT INTO rooms (name)
VALUES
  ('Consultation Room 1'),
  ('Consultation Room 2'),
  ('Consultation Room 3'),
  ('Consultation Room 4')
ON CONFLICT (name) DO NOTHING;

WITH seed_doctors AS (
  SELECT *
  FROM jsonb_to_recordset(
    convert_from(decode(:'seed_data_b64', 'base64'), 'UTF8')::jsonb->'doctors'
  ) AS d(
    name text,
    email text,
    slmc text,
    specialisation text,
    qualifications text,
    bio text,
    fee numeric,
    name_enc text,
    email_enc text,
    email_hash text,
    password_hash text
  )
)
INSERT INTO users (role, name_enc, email_enc, email_hash, password_hash, temporary)
SELECT 'DOCTOR', name_enc, email_enc, email_hash, password_hash, true
FROM seed_doctors
ON CONFLICT (email_hash) DO NOTHING;

WITH seed_doctors AS (
  SELECT *
  FROM jsonb_to_recordset(
    convert_from(decode(:'seed_data_b64', 'base64'), 'UTF8')::jsonb->'doctors'
  ) AS d(
    name text,
    email text,
    slmc text,
    specialisation text,
    qualifications text,
    bio text,
    fee numeric,
    name_enc text,
    email_enc text,
    email_hash text,
    password_hash text
  )
)
INSERT INTO doctors (id, name, slmc, spec, qualifications, fee, bio)
SELECT u.id, d.name, d.slmc, s.id, d.qualifications, d.fee, d.bio
FROM seed_doctors d
JOIN users u ON u.email_hash = d.email_hash AND u.role = 'DOCTOR'
JOIN specialisations s ON s.name = d.specialisation
ON CONFLICT DO NOTHING;

WITH seed_sessions AS (
  SELECT *
  FROM jsonb_to_recordset(
    convert_from(decode(:'seed_data_b64', 'base64'), 'UTF8')::jsonb->'sessions'
  ) AS s(
    email text,
    room text,
    days_ahead integer,
    start_time text,
    kind text
  )
),
scheduled AS (
  SELECT
    d.id AS doctor_id,
    CASE WHEN s.kind = 'PHYSICAL' THEN r.id END AS room_id,
    (
      date_trunc('day', statement_timestamp() AT TIME ZONE 'Asia/Colombo')
      + s.days_ahead * interval '1 day'
      + s.start_time::time
    ) AT TIME ZONE 'Asia/Colombo' AS starts_at,
    s.kind
  FROM seed_sessions s
  JOIN jsonb_to_recordset(
    convert_from(decode(:'seed_data_b64', 'base64'), 'UTF8')::jsonb->'doctors'
  ) AS demo(
    email text,
    email_hash text
  ) ON demo.email = s.email
  JOIN users u ON u.email_hash = demo.email_hash AND u.role = 'DOCTOR'
  JOIN doctors d ON d.id = u.id
  LEFT JOIN rooms r ON r.name = s.room
  WHERE (s.kind = 'PHYSICAL' AND r.id IS NOT NULL)
     OR (s.kind = 'ONLINE' AND s.room IS NULL)
)
INSERT INTO sessions (
  doctor, room, start_at, end_at, kind, capacity, minutes, fee, status
)
SELECT
  s.doctor_id,
  s.room_id,
  s.starts_at,
  s.starts_at + interval '3 hours',
  s.kind,
  12,
  15,
  d.fee,
  'OPEN'
FROM scheduled s
JOIN doctors d ON d.id = s.doctor_id
WHERE NOT EXISTS (
  SELECT 1
  FROM sessions existing
  WHERE existing.doctor = s.doctor_id
    AND existing.start_at = s.starts_at
    AND existing.kind = s.kind
);

INSERT INTO notices (body)
SELECT notice.body
FROM jsonb_array_elements_text(
  convert_from(decode(:'seed_data_b64', 'base64'), 'UTF8')::jsonb->'notices'
) AS notice(body)
WHERE NOT EXISTS (
  SELECT 1 FROM notices existing WHERE existing.body = notice.body
);

COMMIT;

SELECT 'doctors' AS record_type, count(*) AS seeded_count
FROM doctors
WHERE slmc LIKE 'DEMO-SLMC-%'
UNION ALL
SELECT 'sessions', count(*)
FROM sessions s
JOIN doctors d ON d.id = s.doctor
WHERE d.slmc LIKE 'DEMO-SLMC-%'
  AND s.start_at > now()
UNION ALL
SELECT 'notices', count(*)
FROM notices
WHERE body LIKE 'Demo notice:%';
