# MediChannel: Hospital Channelling and Appointment System

A secure, real-time full-stack hospital channelling and online consultation platform for **Lanka Care Hospital, Colombo**, built with **Next.js 15 (App Router)**, **Spring Boot 3.5 (REST + WebSockets)**, and **PostgreSQL**.

## Architecture Overview
- **Database (`backend/src/main/resources/schema.sql`)**: PostgreSQL schema with constraints and indexes. The project does not include clinic session or notice seed data.
- **Backend (`backend/`)**: Java 17 / Spring Boot 3.5 REST API, AES-256-GCM field-level encryption, HMAC-SHA256 blind indexing, Spring Security + JWT validation, and a `/live` WebSocket endpoint.
- **Frontend (`frontend/`)**: Next.js 15 App Router with role-based routes (`public`, `patient`, `doctor`, `manager`, `admin`), Node.js Route Handlers for HTTP-only JWT cookies, and a WebSocket client.

## Environment Variables
Generate a private root `.env` with `node scripts/setup.mjs`; it preserves an existing `.env`. `.env.example` documents the supported variable names. For a local frontend, set `API_BASE_URL`, `FRONTEND_URL`, and `NEXT_PUBLIC_WS_URL` in `frontend/.env.local`. Never commit real secrets to Git.

### Backend (`backend`)
- `DATABASE_URL`: JDBC PostgreSQL URL (e.g., `jdbc:postgresql://localhost:5432/medichannel`)
- `DB_USERNAME`: Database user
- `DB_PASSWORD`: Database password
- `JWT_SECRET`: Base64-encoded 256-bit secret key for signing/verifying JWTs
- `AES_KEY`: Base64-encoded 32-byte (256-bit) AES key for PII/medical data at rest
- `HMAC_KEY`: Secret key for HMAC-SHA256 deterministic search hashes (email and NIC)
- `FRONTEND_URL`: Allowed CORS origin (e.g., `http://localhost:3000` or live Vercel URL)

### Frontend (`frontend`)
- `API_BASE_URL`: Spring Boot API origin (`http://localhost:8180` locally; `http://api:8080` in Compose)
- `FRONTEND_URL`: Frontend origin, used for same-origin request validation
- `NEXT_PUBLIC_WS_URL`: Spring Boot WebSocket endpoint (`ws://localhost:8180/live` locally)

## Running Locally
On Windows, run `.\scripts\Start-MediChannel.ps1` from the repository root. It creates `.env` if needed and starts the database, API, and frontend with Docker Compose.

For manual startup, configure PostgreSQL and load the variables from `.env` into the backend process before running `mvn spring-boot:run`. Set `PORT=8180` on this machine (port 8080 is reserved). Spring Boot initializes tables from `backend/src/main/resources/schema.sql`. Set the frontend variables in `frontend/.env.local` before running `npm run dev`. The repository does not include clinic session or notice seed data, so those lists stay empty until actual clinic data is added.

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
3. Open the frontend at `http://localhost:3000` and the API at `http://localhost:8180`.

The API receives its database and cryptographic secrets from `.env` at runtime. The frontend receives its public API and WebSocket URLs as build arguments; `API_BASE_URL` points to the API service on the Compose network. The API is published on `http://localhost:8180` because port 8080 is reserved on some Windows installations.

## Seeding Demo Clinic Data
With the Compose database, API, and `.env` already configured, run this from PowerShell in the repository root:

```powershell
.\scripts\seed-demo.ps1
```

The script uses the existing `.env` encryption and HMAC keys to create valid temporary demo doctor accounts, then runs the repeatable SQL in `scripts/seed-demo.sql`. It adds missing specialties, rooms, future sessions, and notices without deleting or overwriting existing records, restarts only the API to refresh its catalog cache, and verifies the public API responses. Demo doctor accounts use the password in the private `.env` `DEMO_PASSWORD` setting and require a password change at sign-in. Do not use demo accounts or demo data for real patient care.
