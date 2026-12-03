# MediChannel: Hospital Channelling and Appointment System

A secure, real-time full-stack hospital channelling and online consultation platform for **Lanka Care Hospital, Colombo**, built with **Next.js (App Router)**, **Spring Boot (REST + STOMP WebSockets)**, and **PostgreSQL**.

## Architecture Overview
- **Database (`database/`)**: PostgreSQL schema (`schema.sql`) with strict constraints (`CHECK`, `UNIQUE`, `FK`), indexes, and fictional seed data (`seed.sql`).
- **Backend (`backend/`)**: Java 21 / Spring Boot 3.x layered API (`controller`, `service`, `repository`, `entity`, `dto`), AES-256-GCM field-level encryption, HMAC-SHA256 blind indexing, Spring Security + JWT validation, and STOMP over WebSockets.
- **Frontend (`frontend/`)**: Next.js 14+ App Router with role-based routes (`public`, `patient`, `doctor`, `manager`, `admin`), Node.js Route Handlers for HTTP-only `Secure` JWT cookies, and STOMP WebSocket client.

## Environment Variables
Copy `.env.example` to `.env` (for backend/local scripts) and `frontend/.env.local` (for Next.js). Never commit real secrets to Git.

### Backend (`backend`)
- `DB_URL`: JDBC PostgreSQL URL (e.g., `jdbc:postgresql://localhost:5432/medichannel`)
- `DB_USERNAME`: Database user
- `DB_PASSWORD`: Database password
- `JWT_SECRET`: Base64-encoded 256-bit secret key for signing/verifying JWTs
- `AES_ENCRYPTION_KEY`: Base64-encoded 32-byte (256-bit) AES key for PII/Medical data at rest
- `HMAC_SECRET_KEY`: Secret key for HMAC-SHA256 deterministic search hashes (email & NIC)
- `FRONTEND_URL`: Allowed CORS origin (e.g., `http://localhost:3000` or live Vercel URL)
- `ADMIN_INITIAL_EMAIL`: Initial ADMIN email created on startup
- `ADMIN_INITIAL_PASSWORD`: Initial ADMIN password created on startup
- `ADMIN_INITIAL_NAME`: Initial ADMIN full name

### Frontend (`frontend`)
- `NEXT_PUBLIC_API_URL`: Spring Boot REST API base URL (e.g., `http://localhost:8080/api`)
- `NEXT_PUBLIC_WS_URL`: Spring Boot WebSocket endpoint URL (e.g., `ws://localhost:8080/ws`)
- `JWT_SECRET`: Same secret used by Next.js Route Handlers if verifying token claims

## Running Locally
1. **PostgreSQL**: Create database `medichannel` and run `database/schema.sql` followed by `database/seed.sql`.
2. **Backend**:
   ```bash
   cd backend
   ./mvnw spring-boot:run
   ```
3. **Frontend**:
   ```bash
   cd frontend
   npm install
   npm run dev
   ```

## Running with Docker Compose
1. Generate a local `.env` file if you do not already have one:
   ```bash
   node scripts/setup.mjs
   ```
   The setup script preserves an existing `.env`; keep this file private and out of Git.
2. Build and start the services:
   ```bash
   docker compose up --build
   ```
3. Open the frontend at `http://localhost:3000` and the API at `http://localhost:8080`.

The API receives its database and cryptographic secrets from `.env` at runtime. The frontend receives only its public API and WebSocket URLs as build arguments; `API_BASE_URL` points to the API service on the Compose network.
