# RTMS Backend

Spring Boot 3.4 (Java 21) + MySQL 8 + JWT.

## Run

1. Copy `application-local.yml.example` to `application-local.yml` and set your MySQL user and password
   (or set the `DB_USERNAME` / `DB_PASSWORD` environment variables).
   The `rtms` database is created on first start.
2. Start: `mvn spring-boot:run` (or run `RtmsApplication` in IntelliJ).
3. Swagger UI: http://localhost:8080/swagger-ui.html

Seeded first account (must change password at first log-in): `admin@rtms.local` / `Admin@123`
(override with `ADMIN_EMAIL` / `ADMIN_PASSWORD`).

## Auth API

| Method | Path | Auth | Description |
|---|---|---|---|
| POST | `/api/auth/login` | – | `{ "email", "password" }` → JWT + user info + `mustChangePassword` |
| GET | `/api/auth/me` | Bearer | Current account |
| POST | `/api/auth/change-password` | Bearer | `{ currentPassword, newPassword, confirmPassword }` → new JWT |
| POST | `/api/auth/logout` | Bearer | Discards the token |

Rules (SRS): same message for wrong email or password; 5 wrong tries lock the account for 5 minutes;
inactive accounts and Horse Owners with an unverified email cannot log in; while `mustChangePassword`
is true, only `/me`, `/change-password` and `/logout` are allowed.

## Environment variables

`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (Base64, ≥ 256 bit), `JWT_EXPIRATION_MINUTES`,
`CORS_ORIGINS`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `PORT`.

## Test

`mvn test` (uses in-memory H2, no MySQL needed).
