-- MediChannel PostgreSQL Database Schema
-- Enforces BR-01 to BR-11, encryption at rest columns, and blind-index columns

CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- 1. USERS (Authentication & Role Management)
CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    email_encrypted TEXT NOT NULL,
    email_hash VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name_encrypted TEXT NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('CUSTOMER', 'DOCTOR', 'MANAGER', 'ADMIN')),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    failed_login_attempts INT NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0),
    locked_until TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. PATIENTS (Extended PII encrypted with AES-256-GCM)
CREATE TABLE patients (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE RESTRICT,
    nic_encrypted TEXT NOT NULL,
    nic_hash VARCHAR(64) NOT NULL UNIQUE,
    dob_encrypted TEXT NOT NULL,
    gender VARCHAR(15) NOT NULL CHECK (gender IN ('MALE', 'FEMALE', 'OTHER')),
    phone_encrypted TEXT NOT NULL,
    address_encrypted TEXT NOT NULL
);

-- 3. SPECIALISATIONS
CREATE TABLE specialisations (
    id SERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

-- 4. DOCTORS
CREATE TABLE doctors (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID UNIQUE REFERENCES users(id) ON DELETE RESTRICT,
    slmc_reg_no VARCHAR(30) NOT NULL UNIQUE,
    display_name VARCHAR(150) NOT NULL,
    specialisation_id INT NOT NULL REFERENCES specialisations(id),
    qualifications VARCHAR(255) NOT NULL,
    consultation_fee NUMERIC(10, 2) NOT NULL CHECK (consultation_fee >= 0),
    bio TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

-- 5. ROOMS
CREATE TABLE rooms (
    id SERIAL PRIMARY KEY,
    room_number VARCHAR(20) NOT NULL UNIQUE,
    floor VARCHAR(30) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

-- 6. SESSIONS (BR-01, BR-02)
CREATE TABLE sessions (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    doctor_id UUID NOT NULL REFERENCES doctors(id),
    room_id INT REFERENCES rooms(id),
    session_date DATE NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    session_type VARCHAR(15) NOT NULL CHECK (session_type IN ('PHYSICAL', 'ONLINE')),
    max_patients INT NOT NULL CHECK (max_patients BETWEEN 1 AND 60),
    minutes_per_patient INT NOT NULL CHECK (minutes_per_patient BETWEEN 5 AND 30),
    fee NUMERIC(10, 2) NOT NULL CHECK (fee >= 0),
    delay_minutes INT NOT NULL DEFAULT 0 CHECK (delay_minutes >= 0),
    current_serving_number INT NOT NULL DEFAULT 0 CHECK (current_serving_number >= 0),
    next_appointment_number INT NOT NULL DEFAULT 1 CHECK (next_appointment_number >= 1),
    status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED'
        CHECK (status IN ('SCHEDULED', 'OPEN', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_session_time CHECK (end_time > start_time),
    CONSTRAINT chk_physical_room CHECK (
        (session_type = 'PHYSICAL' AND room_id IS NOT NULL) OR
        (session_type = 'ONLINE' AND room_id IS NULL)
    )
);

-- 7. APPOINTMENTS (BR-03, BR-04, BR-07, BR-08)
CREATE TABLE appointments (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_reference VARCHAR(20) NOT NULL UNIQUE,
    session_id UUID NOT NULL REFERENCES sessions(id),
    patient_id UUID NOT NULL REFERENCES patients(user_id),
    appointment_number INT NOT NULL CHECK (appointment_number >= 1),
    estimated_time TIME NOT NULL,
    reason_encrypted TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'BOOKED'
        CHECK (status IN ('BOOKED', 'ARRIVED', 'IN_CONSULTATION', 'COMPLETED', 'NO_SHOW', 'CANCELLED')),
    payment_status VARCHAR(15) NOT NULL DEFAULT 'PENDING'
        CHECK (payment_status IN ('PENDING', 'PAID')),
    payment_method VARCHAR(15) CHECK (payment_method IN ('CASH', 'CARD')),
    amount_paid NUMERIC(10, 2) CHECK (amount_paid >= 0),
    booked_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    cancelled_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_session_appointment_number UNIQUE (session_id, appointment_number)
);

-- Prevent duplicate active appointments for the same patient in the same session (BR-04)
CREATE UNIQUE INDEX uq_active_patient_session
    ON appointments (session_id, patient_id)
    WHERE status NOT IN ('CANCELLED');

-- 8. CONSULTATIONS (Medical records encrypted at rest - BR-09)
CREATE TABLE consultations (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    appointment_id UUID NOT NULL UNIQUE REFERENCES appointments(id),
    diagnosis_encrypted TEXT,
    advice_encrypted TEXT,
    prescription_encrypted TEXT,
    is_locked BOOLEAN NOT NULL DEFAULT FALSE,
    started_at TIMESTAMP WITH TIME ZONE,
    ended_at TIMESTAMP WITH TIME ZONE
);

-- 9. CHAT MESSAGES (Online consultation chat encrypted at rest - RT-03)
CREATE TABLE chat_messages (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    appointment_id UUID NOT NULL REFERENCES appointments(id),
    sender_id UUID NOT NULL REFERENCES users(id),
    message_encrypted TEXT NOT NULL,
    sent_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 10. NOTIFICATIONS (RT-04)
CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users(id),
    title VARCHAR(150) NOT NULL,
    message TEXT NOT NULL,
    type VARCHAR(30) NOT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 11. FEEDBACK
CREATE TABLE feedback (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    appointment_id UUID NOT NULL UNIQUE REFERENCES appointments(id),
    doctor_id UUID NOT NULL REFERENCES doctors(id),
    patient_id UUID NOT NULL REFERENCES patients(user_id),
    rating INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment TEXT,
    status VARCHAR(15) NOT NULL DEFAULT 'APPROVED' CHECK (status IN ('APPROVED', 'HIDDEN', 'DELETED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 12. NOTICES
CREATE TABLE notices (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    is_published BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 13. AUDIT LOGS (Immutable, never contains medical data)
CREATE TABLE audit_logs (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    actor_user_id UUID REFERENCES users(id),
    action VARCHAR(80) NOT NULL,
    target_entity VARCHAR(50),
    target_id VARCHAR(64),
    ip_address VARCHAR(45),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Performance Indexes
CREATE INDEX idx_sessions_search ON sessions (session_date, session_type, status);
CREATE INDEX idx_sessions_doctor ON sessions (doctor_id, session_date);
CREATE INDEX idx_appointments_patient ON appointments (patient_id, status);
CREATE INDEX idx_chat_appointment ON chat_messages (appointment_id, sent_at);
CREATE INDEX idx_notifications_user ON notifications (user_id, is_read, created_at DESC);
CREATE INDEX idx_audit_logs_created ON audit_logs (created_at DESC);
