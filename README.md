# Biddly

**Live auctions where every second counts.** Biddly is a real-time auction marketplace: sellers create timed auctions, and registered bidders compete until the auction closes. The server guarantees that only valid bids are accepted and that each auction has exactly one winner.

> Learning project, built milestone by milestone. See [docs/DEVELOPMENT_LOG.md](docs/DEVELOPMENT_LOG.md) for what was built, when and why.

## Tech stack

| Layer | Technology |
|---|---|
| Frontend | React 19, TypeScript 6, Vite 8, MUI 9, TanStack Query, React Router, React Hook Form + Zod |
| Backend | Java 21, Spring Boot 4.1 (Web MVC, Data JPA, Validation, Actuator), Flyway |
| Database | PostgreSQL 17 |
| Testing | JUnit 5, Mockito, Testcontainers, Vitest, Testing Library |
| Infrastructure | Docker Compose (now), Kubernetes (Milestone 11), GitHub Actions (Milestone 10) |

## Repository layout

```
biddly/
├── backend/                 Spring Boot API (com.biddly)
├── frontend/                React + TypeScript single-page app
├── infrastructure/
│   ├── docker/              Supporting files for Docker Compose
│   └── kubernetes/          Kubernetes manifests (Milestone 11)
├── exercises/               Stand-alone learning exercises (JS / TS)
├── docs/                    Product, architecture, database and learning docs
├── docker-compose.yml       Local PostgreSQL (+ optional pgAdmin)
└── CHANGELOG.md
```

## Prerequisites

- Java 21, Node.js 22+ (tested on 24), Docker Desktop (running)
- No local PostgreSQL install is needed: it runs in Docker.

## Run it locally

```powershell
# 1. Start PostgreSQL (first time downloads the image)
docker compose up -d

# 2. Start the backend (http://localhost:8081). Flyway creates the tables and loads sample data.
cd backend
.\mvnw.cmd spring-boot:run

# 3. In a second terminal, start the frontend (http://localhost:5180)
cd frontend
npm install
npm run dev
```

Open <http://localhost:5180>.

**Frontend only, no backend:** `npm run dev:mock` serves the UI from in-memory sample data.

**Explore the database visually:** `docker compose --profile tools up -d`, then open <http://localhost:5050> (pgAdmin). The server "Biddly (local)" is pre-registered; the password is `biddly`.

### Ports

| Service | Port | Why this port |
|---|---|---|
| Frontend (Vite) | 5180 | 5173 is often taken by other Vite apps |
| Backend (Spring Boot) | 8081 | 8080 is often taken by other Spring apps |
| PostgreSQL | 5432 | Default |
| pgAdmin | 5050 | Optional |

Override the backend port with `SERVER_PORT`; all backend settings can be overridden with environment variables (see `backend/src/main/resources/application.yml`). Outside the `dev` profile, `JWT_SECRET` (at least 32 bytes) is required: it signs the access tokens, and every backend copy needs the same one. In dev, the seed accounts (`asha@biddly.dev`, `rohan@biddly.dev`, `meera@biddly.dev`) use the password `biddly-demo`. Sign in with Google needs your own OAuth client ID twice: `GOOGLE_CLIENT_ID=<id>` in `backend/.env.local` (read by the `dev` profile, or set the variable in the terminal) and `VITE_GOOGLE_CLIENT_ID=<id>` in `frontend/.env.local`. Both files are ignored by Git. Without the frontend one the Google button is hidden; without the backend one every Google sign-in fails with `INVALID_GOOGLE_TOKEN`, and the backend log says so at startup. Setup steps: [Challenge 11d](docs/CHALLENGES.md#google-cloud-setup-once-about-10-minutes). To make yourself an admin, sign up, then start the backend with `BIDDLY_BOOTSTRAP_ADMIN_EMAIL` set to your email; there is no admin password anywhere. Creating auctions needs an admin-approved seller (R32); the dev seed accounts are already approved.

## Tests

```powershell
cd backend;  .\mvnw.cmd test      # needs Docker running (Testcontainers starts a throwaway PostgreSQL)
cd frontend; npm test             # Vitest
cd frontend; npm run lint; npm run typecheck
```

## API (current)

| Method | Path | Status |
|---|---|---|
| GET | `/api/v1/auctions?status=ACTIVE&page=0&size=20` | Done (`SCHEDULED`, `ACTIVE` or `COMPLETED`; anything else is `400 STATUS_NOT_PUBLIC`, R34) |
| GET | `/api/v1/auctions/{id}` | Done (a draft is `404` unless you're its seller or an admin, R33, R35) |
| POST | `/api/v1/auctions` | Done (creates a `DRAFT`; the seller is the signed-in user, who must be an approved seller: `403 SELLER_NOT_APPROVED`, R32) |
| PUT | `/api/v1/auctions/{id}` | Done (edits a `DRAFT`; owner only, `403 NOT_AUCTION_OWNER`) |
| POST | `/api/v1/auctions/{id}/publish` | Done (`DRAFT` to `ACTIVE` or `SCHEDULED`; owner only) |
| POST | `/api/v1/auctions/{id}/cancel` | Done (to `CANCELLED`; owner only) |
| GET | `/api/v1/auctions/{id}/bids` | Done (newest first) |
| POST | `/api/v1/auctions/{id}/bids` | Done (the bidder is the signed-in user; rules R3-R5; concurrent bids are serialised by a row lock) |
| GET | `/api/v1/me/bids` | Done (auctions I've bid on, my highest bid, whether I'm leading; newest first) |
| GET | `/api/v1/me/auctions` | Done (my auctions in every status, drafts included; newest first) |
| GET | `/api/v1/admin/auctions` | Done (admins only: every auction in every status; newest first, R35) |
| GET | `/api/v1/categories` | Done |
| POST | `/api/v1/auth/register` | Done (BCrypt hash; `409 EMAIL_TAKEN`, `422 PASSWORD_TOO_LONG`) |
| POST | `/api/v1/auth/login` | Done (access token in the body, refresh token in an `HttpOnly` cookie; `401 INVALID_CREDENTIALS`, `403 ACCOUNT_SUSPENDED`) |
| POST | `/api/v1/auth/google` | Done (checks a Google ID token and starts the same session as `/login`; `401 INVALID_GOOGLE_TOKEN`, `409 ACCOUNT_EXISTS`, `403 ACCOUNT_SUSPENDED`) |
| POST | `/api/v1/auth/refresh` | Done (rotates the refresh cookie; a reused token ends every session) |
| POST | `/api/v1/auth/logout` | Done (`204`, revokes the token and deletes the cookie) |
| GET | `/api/v1/auth/me` | Done (needs `Authorization: Bearer <access token>`; includes `role` and `sellerStatus`) |
| POST | `/api/v1/me/seller-request` | Done (ask to become a seller: `PENDING`; `422 SELLER_REQUEST_ALREADY_PENDING`, `422 ALREADY_A_SELLER`) |
| GET | `/api/v1/admin/seller-requests` | Done (`ADMIN` only; pending requests, oldest first) |
| POST | `/api/v1/admin/seller-requests/{userId}/approve` | Done (`ADMIN` only; `422 SELLER_REQUEST_NOT_PENDING`, `404`) |
| POST | `/api/v1/admin/seller-requests/{userId}/reject` | Done (`ADMIN` only; the user may ask again) |
| GET | `/actuator/health` | Done |

Only the `GET` endpoints for auctions, bids and categories, the auth endpoints (except `/me`) and the health check work without a token. Everything else needs `Authorization: Bearer <access token>` and answers `401` without one. Details: [docs/authentication.md](docs/authentication.md).

Errors always use the same JSON shape:

```json
{ "code": "NOT_FOUND", "message": "Auction 9999 was not found.", "timestamp": "2026-10-13T15:09:31Z", "fieldErrors": {} }
```

## Documentation

- [Roadmap and milestone status](docs/ROADMAP.md)
- [Development log](docs/DEVELOPMENT_LOG.md): step-by-step history of how the app was built
- [Challenges](docs/CHALLENGES.md): the business logic you implement yourself
- [Product requirements](docs/product-requirements.md) · [Business rules](docs/business-rules.md) · [User stories](docs/user-stories.md)
- [Architecture](docs/architecture.md) · [Database design](docs/database-design.md)
- [PostgreSQL primer](docs/learning/postgresql-primer.md)
