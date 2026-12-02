CREATE EXTENSION IF NOT EXISTS btree_gist;
CREATE TABLE IF NOT EXISTS users (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 role text NOT NULL CHECK(role IN ('ADMIN','MANAGER','CUSTOMER','DOCTOR')),
 name_enc text NOT NULL, email_enc text NOT NULL, email_hash text NOT NULL UNIQUE,
 password_hash text NOT NULL, active boolean NOT NULL DEFAULT true, temporary boolean NOT NULL DEFAULT false,
 failures int NOT NULL DEFAULT 0, locked_until timestamptz, version int NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS patients (
 id bigint PRIMARY KEY REFERENCES users, nic_hash text UNIQUE NOT NULL,
 nic_enc text NOT NULL, dob_enc text NOT NULL, gender_enc text NOT NULL, phone_enc text NOT NULL,address_enc text NOT NULL
);
CREATE TABLE IF NOT EXISTS specialisations(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,name text UNIQUE NOT NULL,active boolean NOT NULL DEFAULT true);
CREATE TABLE IF NOT EXISTS rooms(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,name text UNIQUE NOT NULL,active boolean NOT NULL DEFAULT true);
CREATE TABLE IF NOT EXISTS doctors(id bigint PRIMARY KEY REFERENCES users, name text NOT NULL, slmc text UNIQUE NOT NULL,spec bigint NOT NULL REFERENCES specialisations,qualifications text NOT NULL, fee numeric(12,2) NOT NULL CHECK(fee>=0),bio text NOT NULL);
CREATE TABLE IF NOT EXISTS sessions (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, doctor bigint NOT NULL REFERENCES doctors, room bigint REFERENCES rooms,
 start_at timestamptz NOT NULL,end_at timestamptz NOT NULL,kind text NOT NULL CHECK(kind IN ('PHYSICAL','ONLINE')),
 capacity int NOT NULL CHECK(capacity BETWEEN 1 AND 60),minutes int NOT NULL CHECK(minutes BETWEEN 5 AND 30),
 fee numeric(12,2) NOT NULL CHECK(fee>=0),delay int NOT NULL DEFAULT 0 CHECK(delay>=0),
 issued int NOT NULL DEFAULT 0 CHECK(issued BETWEEN 0 AND capacity), serving int NOT NULL DEFAULT 0,
 status text NOT NULL DEFAULT 'OPEN' CHECK(status IN ('SCHEDULED','OPEN','IN_PROGRESS','COMPLETED','CANCELLED')),
 CHECK(start_at<end_at), CHECK((kind='PHYSICAL')=(room IS NOT NULL)),
 EXCLUDE USING gist(doctor WITH =, tstzrange(start_at,end_at,'[)') WITH &&) WHERE(status<>'CANCELLED'),
 EXCLUDE USING gist(room WITH =, tstzrange(start_at,end_at,'[)') WITH &&) WHERE(status<>'CANCELLED')
);
CREATE TABLE IF NOT EXISTS appointments (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,session_id bigint NOT NULL REFERENCES sessions,patient bigint NOT NULL REFERENCES patients,
 number int NOT NULL CHECK(number>0), ref text UNIQUE NOT NULL,reason_enc text NOT NULL,
 status text NOT NULL DEFAULT 'BOOKED' CHECK(status IN ('BOOKED','ARRIVED','IN_CONSULTATION','COMPLETED','NO_SHOW','CANCELLED')),
 payment text NOT NULL DEFAULT 'PENDING' CHECK(payment IN ('PAID','PENDING')),method text CHECK(method IN ('CASH','CARD')),amount numeric(12,2) NOT NULL CHECK(amount>=0),
 CHECK((payment='PAID')=(method IS NOT NULL)),UNIQUE(session_id,number)
);
CREATE UNIQUE INDEX IF NOT EXISTS one_active_booking ON appointments(session_id,patient) WHERE status IN ('BOOKED','ARRIVED','IN_CONSULTATION');
CREATE INDEX IF NOT EXISTS appt_patient ON appointments(patient);
CREATE INDEX IF NOT EXISTS session_date ON sessions(start_at);
CREATE TABLE IF NOT EXISTS consultations(id bigint PRIMARY KEY REFERENCES appointments,diagnosis_enc text NOT NULL,advice_enc text NOT NULL,prescription_enc text NOT NULL);
CREATE TABLE IF NOT EXISTS chat_messages(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,appointment bigint NOT NULL REFERENCES appointments,sender bigint NOT NULL REFERENCES users,body_enc text NOT NULL,created timestamptz NOT NULL DEFAULT now());
CREATE TABLE IF NOT EXISTS notifications(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,recipient bigint NOT NULL REFERENCES users,appointment bigint REFERENCES appointments,message text NOT NULL,created timestamptz NOT NULL DEFAULT now(),UNIQUE(recipient,appointment,message));
CREATE TABLE IF NOT EXISTS feedback(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,appointment bigint UNIQUE NOT NULL REFERENCES appointments,rating int NOT NULL CHECK(rating BETWEEN 1 AND 5),comment text NOT NULL,status text NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','HIDDEN','DELETED')));
CREATE TABLE IF NOT EXISTS notices(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,body text NOT NULL,created timestamptz NOT NULL DEFAULT now());
CREATE TABLE IF NOT EXISTS audit_logs(id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,actor bigint REFERENCES users,action text NOT NULL,ip text NOT NULL,created timestamptz NOT NULL DEFAULT now());
CREATE OR REPLACE FUNCTION reject_audit_mutation() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN RAISE EXCEPTION ''Append-only table''; END';
DROP TRIGGER IF EXISTS immutable_audit ON audit_logs;
CREATE TRIGGER immutable_audit BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_logs FOR EACH STATEMENT EXECUTE FUNCTION reject_audit_mutation();
