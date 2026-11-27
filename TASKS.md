# Build Tasks

## Stage 0 — Inspect and prepare
- [x] Inspect pom.xml, Java version, generated source/tests, configuration, git status
- [x] Fix pom.xml: correct Spring Boot version, web/test starters, add Flyway + Testcontainers MySQL modules
- [x] Fix main() missing `public` modifier
- [x] Confirm Maven Wrapper present and executable (`./mvnw -v` passes)
- [x] Baseline compile passes; Spring Security auto-config error expected until DB is present
- [x] Create TASKS.md and README.md skeleton

**Baseline failures recorded:**
- App fails to start: `Unknown database 'project_task_manager'` — expected, no DB yet
- Flyway, spring-security-test, testcontainers/mysql not in local cache — downloaded from Artifactory

---

## Stage 1 — Application and database infrastructure
- [x] Add compose.yaml for MySQL with health check, utf8mb4, named volume
- [x] Configure datasource URL/username/password via environment variables
- [x] Add .env.example; document how JVM receives variables separately from Compose
- [x] Configure Flyway; set spring.jpa.hibernate.ddl-auto=validate
- [x] Add GET /api/health (public); require auth for all other routes; disable form login/redirects/Basic
- [x] Document startup, shutdown, volume behavior in README

**Verify:** MySQL healthy; app connects; protected routes return 401 not redirect

---

## Stage 2 — Schema, entities, and repositories
- [x] Flyway migrations: users, projects, project_members, tasks, comments
- [x] Foreign keys, unique constraints, indexes
- [x] JPA entities and repositories (lazy, minimal bidirectional)
- [x] Enums as strings, generated numeric IDs, UTC timestamps
- [x] Transactional deletion behavior
- [x] Testcontainers persistence tests

**Verify:** migrations run; Hibernate validation passes; tests cover constraints/relationships/enums/deletion. 7 persistence tests pass. (Note: Testcontainers requires `-Dapi.version=1.44` on Docker Desktop 29.x — wired into surefire argLine.)

---

## Stage 3 — JSON errors, registration, JWT cookies, and CSRF
- [x] Consistent JSON error format (code, message, fieldErrors, timestamp)
- [x] Registration: validate, normalize email, BCrypt, return 201
- [x] JSON login via AuthenticationManager; JWT cookies with required signing key
- [x] Logout: invalidate every device through auth_version, revoke refresh tokens, expire cookies
- [x] CSRF on all state-changing endpoints; GET /api/csrf endpoint
- [x] HttpOnly, SameSite=Lax authentication and CSRF cookies; Secure by default, HTTP local profile
- [x] GET /api/users/me; GET /api/users/lookup?email=

**Verify:** 8 AuthFlowTest cases and 11 SecurityRegressionTest cases cover login, atomic refresh rotation, simultaneous refresh, expiry, immediate logout revocation, CSRF, cookie attributes, password byte limits, and version preconditions. The cookie handshake is also verified over real HTTP.

---

## Stage 4 — Projects and membership
- [x] Project CRUD + paginated listing (caller's projects only)
- [x] Create project + owner membership atomically
- [x] Owner-only edit/delete/member management
- [x] Reject duplicate membership (409) and owner removal (409)
- [x] Member removal: unassign tasks in same transaction
- [x] Access re-check on each operation

**Verify:** owner/member/outsider scenarios; atomic removal; project deletion preserves users. 8 ProjectFlowTest cases pass. (Outsiders get 404 not 403 on projects they can't see; owner-only mutations on a visible project return 403.)

---

## Stage 5 — Tasks and assignment
- [x] Task CRUD within project; all members can manage
- [x] Assign only to project member; null to unassign
- [x] createdBy from auth user; never trust client
- [x] Status: TODO/IN_PROGRESS/IN_REVIEW/DONE; Priority: LOW/MEDIUM/HIGH; defaults TODO/MEDIUM
- [x] PATCH status endpoint
- [x] Pagination: createdAt DESC, id DESC
- [x] Overdue logic with injected Clock

**Verify:** CRUD, assignment/unassignment, validation, member perms, outsider isolation, pagination. 9 TaskFlowTest cases pass. (Assigning a non-member returns 409; overdue tested via a fixed Clock bean.)

---

## Stage 6 — Comments
- [x] Comment CRUD under project→task
- [x] Author from auth user; members read/post; only author can edit/delete
- [x] Full nested URL validation
- [x] Chronological listing with id tie-breaker, pagination

**Verify:** 16 CommentFlowTest cases pass, covering author permissions (including owner restrictions), removed-member access through an existing JWT, nested URL mismatches, missing resources, validation, stable chronological pagination, CSRF/authentication, persisted update timestamps, and task deletion. Full `./mvnw verify` passes: 50 tests, no failures, errors, or skips (2026-10-29).

---

## Stage 7 — Filters, search, sorting, project summaries
- [x] Task listing filters: status, priority, assigneeId, dueDateFrom/To, overdue, search
- [x] Search: case-insensitive literal substring (escape SQL wildcards)
- [x] Date filters inclusive; reject reversed ranges
- [x] Sort: createdAt/dueDate/priority/title + id tie-breaker; null due dates last
- [x] GET /api/projects/{projectId}/summary

**Verify:** 40 TaskQueryFlowTest cases pass, covering combined filters, project isolation, inclusive and reversed date ranges, UTC boundaries, overdue=false with null dates, literal wildcard/escape searches, all four sorts in both directions across pages, filtered pagination totals, invalid query parameters, empty and changing summaries, caller-specific counts, and membership removal. Full `./mvnw verify` passes: 90 tests, no failures, errors, or skips (2026-10-30).

---

## Stage 8 — End-to-end workflow test
- [x] Full REST test: users A, B, C with separate cookie stores
- [x] A creates project, adds B; A creates task assigned to B; B updates, comments
- [x] A reads B's comment; C gets 404/403 on everything
- [x] Remove B: unassigns tasks, revokes project access through existing JWTs
- [x] Summaries: completed/overdue/undated/caller-assigned open
- [x] Project deletion: removes children, preserves users
- [x] Edge cases: duplicate email/membership, invalid input, missing CSRF, etc.

**Verify:** 10 WorkflowHttpTest cases use a real HTTP server and independent cookie stores. The workflow covers membership revocation, project/task/comment isolation, deletion, summaries, invalid JSON/enums, authentication cookies, immediate logout replay rejection, and the real CSRF cookie/header handshake. Mutations use the current resource version in If-Match.

Historical Stage 8 verification on 2026-11-02 recorded 98 tests. The current suite is described in the review-fix section below.

---

## Stage 9 — Documentation and handoff
- [x] Complete README
- [x] Endpoint reference with request/response examples
- [x] Bruno collection
- [x] TASKS.md verification results

---

## Verification Results
- 2026-10-29, through Stage 6: `./mvnw verify` — BUILD SUCCESS; 50 tests, 0 failures, 0 errors, 0 skipped, using Docker/Testcontainers MySQL 8.4 and Java 25.
- 2026-10-30, through Stage 7: `./mvnw verify` — BUILD SUCCESS; 90 tests, 0 failures, 0 errors, 0 skipped, using Docker/Testcontainers MySQL 8.4 and Java 25.
- 2026-11-02, through Stage 8: `./mvnw verify` — BUILD SUCCESS; 98 tests, 0 failures, 0 errors, 0 skipped, using Docker/Testcontainers MySQL 8.4 and Java 25. Includes 8 real HTTP workflow/security regression cases.

## Review fixes — 2026-11-25

- [x] Refresh returns immutable token values from one transaction; rotation is serialized and single-use
- [x] Remove default JWT key; validate signing key and TTLs
- [x] CSRF handshake and secure cookie defaults; explicit local profile
- [x] Logout with refresh-only authentication; immediate all-device access-token revocation
- [x] Commit expired-token deletion and schedule cleanup with an expiry index
- [x] Password UTF-8 byte validation; framework errors retain HTTP status; log unexpected exceptions
- [x] Flush updates before mapping timestamps
- [x] Entity versions and If-Match preconditions prevent stale updates and deletes
- [x] Project locks serialize membership changes, assignment, and comment mutations
- [x] Batch project member counts; fetch member users together; single-query summaries
- [x] Actuator readiness/liveness, internal metrics, CI and JaCoCo reporting
- [x] Non-root runtime, resource limits, internal Kubernetes services, TLS Vault configuration
- [x] Remove plaintext credentials; document live rotation and provisioning
- [x] Backup/restore scripts and operational runbook
- [x] Update the current JWT and versioned API documentation

Final verification: clean Maven build passed 113 tests with zero failures/errors/skips; JaCoCo line coverage 98.1%, branch coverage 88.6%. The isolated runtime and backup/restore checks passed. All 28 Bruno requests passed against the deployed API. Vault moved to namespace vault with TLS and UI, retaining identity, secrets, and recovery credentials. The old release was retired and its original PVC retained.

- 2026-11-27: final deployed verification passed all 28 Bruno requests and status checks. Vault UI HTTPS, dedicated namespace, Kubernetes authentication, preserved Vault identity/KV data, and retained backup PVC verified.
