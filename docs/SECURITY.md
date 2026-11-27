# Security behavior and decisions

## Authentication

Login verifies a normalized email and BCrypt password and returns a user response with HttpOnly access and refresh cookies. Access JWTs include the user ID, issuer, token ID, email, expiration, and the user's authentication version. Each authenticated request verifies the signature and expiration and checks the persisted authentication version.

JWT_SECRET is required and must contain at least 32 UTF-8 bytes. Blank, weak, and the previous change-me fallback values fail startup. Token TTLs must be positive and fit cookie Max-Age. Default access lifetime is 900 seconds and refresh lifetime is 604800 seconds.

Refresh tokens contain 32 random bytes. Only SHA-256 hashes are stored. Rotation locks the user and token, consumes the old token, and issues the complete new token pair inside one transaction. Concurrent requests using the same token have one successful rotation. Missing, expired, invalid, or reused refresh tokens return JSON 401. Expired-token deletion commits and scheduled cleanup removes abandoned expired rows.

Logout is idempotent and supports a refresh cookie after access expiry. It increments the user's authentication version, removes all refresh tokens, and clears browser authentication and CSRF cookies. This invalidates every device immediately. Independent logins remain valid until logout. All-device logout retains the application's existing scope and adds immediate access revocation.

## Browser protection

Authentication and CSRF cookies use HttpOnly, SameSite=Lax, and Secure by default. The local profile explicitly permits HTTP development. State-changing methods require a CSRF token, including register, login, refresh, and logout.

Clients fetch /api/csrf, retain its cookie, and send the masked response token in X-XSRF-TOKEN. Login and logout clear the CSRF cookie, so clients fetch a new token afterward. The server uses cookie CSRF storage and explicit stateless security-context and request-cache repositories. Implicit session management is disabled to preserve CSRF tokens across ordinary authenticated reads and mutations.

The JWT filter runs once inside the Spring Security chain. Servlet auto-registration is disabled. Form login, Basic authentication, and Spring's default logout flow are disabled. Authentication and authorization failures use JSON 401 and 403.

## Input and error handling

Registration requires a display name, valid email, and a password of at least eight characters and at most 72 UTF-8 bytes. The byte limit matches BCrypt, including non-ASCII passwords. Field violations return 400 with fieldErrors. Missing parameters, malformed JSON, invalid enum values, and unsupported HTTP requests retain suitable HTTP statuses. Unique-data and concurrency conflicts return 409. Unexpected exceptions are logged and produce a generic JSON 500.

Resource update and delete requests require a quoted numeric If-Match version. Missing headers return 428, stale versions return 412, and malformed headers return 400. Version checks occur after access checks so hidden resources still return 404.

## Secret handling

Plaintext credentials were removed from the MySQL manifest. The active database application and root passwords were rotated, with Kubernetes and Vault updated consistently. Secret values are supplied through Kubernetes and Vault. Environment files, local recovery material, certificates' private keys, and database backups are ignored by Git and excluded from the Docker context. Local recovery files use private permissions.

The user supplied the local Vault unseal key and root token to enable verification. The user explicitly requested keeping those Vault recovery credentials. Their values are excluded from this documentation. The retained credentials remain valid. Local copies are under the ignored .local-secrets directory.

Unexpected-error logging must not be expanded to include request bodies, Cookie headers, Authorization headers, passwords, or token values.

## Operational boundaries

The local cluster uses TLS-enabled standalone Vault with file storage in namespace vault. Its UI is enabled through an internal service. The production Vault values use TLS and Raft HA. HTTPS termination, trusted certificates, backup retention, and remote metrics authentication depend on the deployment environment. See OPERATIONS.md for the concrete procedures and CURRENT_STATE.md for the verification status.
