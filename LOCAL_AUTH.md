# Database accounts

Restart the backend and frontend after updating. Flyway applies `V14__local_accounts.sql` automatically to the configured database. PostgreSQL remains the default; the `local` profile uses the existing H2 file.

Run `./run-postgres.ps1` and set frontend `VITE_API_BASE_URL=http://localhost:8080`, `VITE_USE_MOCK=false`. No Firebase configuration is required.

## API

| Method | Path | JSON body |
|---|---|---|
| POST | /api/auth/register | name, email, password |
| POST | /api/auth/login | email, password |
| POST | /api/auth/logout | none |
| POST | /api/auth/password | currentPassword, newPassword |
| POST | /api/auth/onboarding | none |
| DELETE | /api/me | password |

Registration returns 201; login returns `{token, expiresAt, user}`. Send `Authorization: Bearer <token>` on authenticated requests. Tokens contain 256 random bits; only their SHA-256 hashes are stored in `account_sessions`. Sessions expire after seven days. Logout revokes the current session and changing a password revokes all previous sessions. The browser keeps the token in sessionStorage. Use HTTPS outside localhost.

`app_users.login_email` is normalized to lowercase and uniquely indexed. Passwords use BCrypt cost 12, with 8-character minimum and 72-byte UTF-8 maximum. Public authentication requests are limited per server-observed IP to 20 per minute per application instance. Configure a shared limiter when deploying multiple instances.

## Existing data

Existing profiles and learning data are preserved. `firebase_uid` remains an internal legacy identifier so existing relationships and fixtures continue to work; new accounts receive a random `local-...` identifier. No Firebase service is contacted. Legacy accounts have no local password and cannot log in through the new endpoint. They are not linked automatically by email: migration needs verified ownership and a separate password enrollment process. Registering creates a new account and does not transfer old progress.

Google sign-in is removed. Email verification is not required or claimed. Email password recovery remains unavailable until a mail provider and expiring recovery-token flow are configured; the UI states this explicitly.
