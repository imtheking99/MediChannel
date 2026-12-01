-- Fictional Seed Data for MediChannel (Lanka Care Hospital, Colombo)
-- Note: Encrypted fields in production are populated via Spring Boot startup DataSeeder
-- using the configured AES_ENCRYPTION_KEY and HMAC_SECRET_KEY.

INSERT INTO specialisations (name, description) VALUES
('Cardiology', 'Heart and cardiovascular system consultations'),
('Dermatology', 'Skin, hair, and nail disorders'),
('Pediatrics', 'Medical care for infants, children, and adolescents'),
('Neurology', 'Brain, spinal cord, and nervous system care'),
('General Medicine', 'Primary adult healthcare and chronic disease management');

INSERT INTO rooms (room_number, floor) VALUES
('R-101', '1st Floor - Wing A'),
('R-102', '1st Floor - Wing A'),
('R-201', '2nd Floor - Wing B'),
('R-202', '2nd Floor - Wing B');
