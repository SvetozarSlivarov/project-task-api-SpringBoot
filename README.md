# Project Task Manager API

A REST API for managing projects, tasks, and team collaboration, built with Spring Boot 3.4, MySQL, Flyway, and Spring Security.

The English Angular + TypeScript web interface lives in [frontend/](frontend/README.md). It covers accounts, projects, membership, tasks, the status board, discussion, and project summaries. See [the frontend guide](docs/FRONTEND.md) for startup and deployment.

## Prerequisites

| Tool | Version |
|---|---|
| Java (SapMachine) | 25 |
| Maven Wrapper | bundled (`./mvnw`) |
| Docker + Docker Compose | 24+ |
| MySQL | provided via Docker Compose |

> **Note:** This project uses `./mvnw` (Maven Wrapper). Do not use a system `mvn` directly unless you know versions match.

## Environment configuration

Copy `.env.example` to `.env` and fill in values:

```bash
cp .env.example .env
# Fill MYSQL_ROOT_PASSWORD, MYSQL_PASSWORD and JWT_SECRET with unique values.
# Generate each separately with: openssl rand -hex 32
```

The `.env` file is read by Docker Compose automatically to expand variables in `compose.yaml`. It does **not** inject variables into a separately launched JVM. When running the app outside of `docker compose up`, export variables manually or use an IDE run configuration.

## Startup

```bash
# 1. Start MySQL
docker compose up -d

# 2. Wait for MySQL to be healthy
docker compose ps

# 3. Export the filled environment file and run the application
set -a
source .env
set +a
./mvnw spring-boot:run
```

The app starts on **http://localhost:8080**.

## Shutdown

```bash
# Stop the app (Ctrl+C in the terminal running spring-boot:run)

# Stop MySQL (data persists in named volume)
docker compose down

# To also remove the volume (destroys all data):
docker compose down -v   # use only when you want a clean slate
```

> **Volume persistence:** MySQL data is stored in a named Docker volume. Routine `docker compose down` does NOT delete it. Your data survives container restarts.

## Running tests

```bash
# Unit + integration tests (requires Docker for Testcontainers)
./mvnw verify
```

Docker must be available for the isolated Testcontainers databases. JaCoCo writes coverage to `target/site/jacoco/index.html` during verify. GitHub Actions runs the suite, validates Kubernetes rendering, builds the container, and uploads reports.

`WorkflowHttpTest` starts the application on a random port and exercises the API over HTTP with separate cookie stores for three users. It obtains CSRF tokens from `/api/csrf` and checks collaboration, access revocation, summaries, deletion, invalid requests, JWT cookies, and logout. Testcontainers starts MySQL automatically; the development database and a separately running application are not required.

To run only these workflow tests:

```bash
./mvnw verify -Dtest=WorkflowHttpTest
```

## Endpoints

The routes below describe the current API. Deployment and recovery are documented in [docs/OPERATIONS.md](docs/OPERATIONS.md).

### Health check (public)
```
GET /api/health  →  200 OK
```

### Auth
```
GET  /api/csrf                       →  200  { token, headerName }
POST /api/auth/register              →  201
POST /api/auth/login                 →  200
POST /api/auth/refresh               →  204
POST /api/auth/logout                →  204
GET  /api/users/me                   →  200
GET  /api/users/lookup?email=...     →  200
```

For a browser or cookie-based client, first fetch `/api/csrf` and retain its `XSRF-TOKEN` cookie. Send the returned token in the returned header (`X-XSRF-TOKEN`) on every POST, PUT, PATCH, and DELETE, including registration, login, refresh, and logout. The token is masked, so use the endpoint's returned value rather than reading the cookie. Registration does not log the user in.

Login returns the user and sets HttpOnly `access_token` and `refresh_token` cookies. Fetch a fresh CSRF token after login because login clears the old CSRF cookie. Access tokens expire after 15 minutes by default. Refresh uses its cookie, rotates the refresh token once, and returns new cookies. Missing, expired, or reused refresh tokens return JSON 401.

Logout is idempotent and works with a refresh cookie after access-token expiry. It invalidates all devices' access and refresh tokens immediately, clears authentication and CSRF cookies, and returns 204. A second login creates another valid device login without revoking the first. Every authenticated request checks the user's persisted authentication version. No HTTP session is created.

Authentication and CSRF cookies have SameSite=Lax. Secure cookies are enabled by default. Activate the `local` profile for HTTP development. Production must use HTTPS and a unique `JWT_SECRET` of at least 32 UTF-8 bytes.

Missing or invalid CSRF tokens return `403`. Missing or malformed JSON bodies and invalid enum values return a JSON `400` response with code `BAD_REQUEST`; field-validation errors use `VALIDATION_FAILED` and include `fieldErrors`.

### Projects
```
POST   /api/projects                              →  201
GET    /api/projects                              →  200  (paginated, caller's only)
GET    /api/projects/{projectId}                  →  200
PUT    /api/projects/{projectId}                  →  200  (owner only)
DELETE /api/projects/{projectId}                  →  204  (owner only)
GET    /api/projects/{projectId}/members          →  200
POST   /api/projects/{projectId}/members          →  201  (owner only)
DELETE /api/projects/{projectId}/members/{userId} →  204  (owner only)
GET    /api/projects/{projectId}/summary          →  200
```

### Tasks
```
POST   /api/projects/{projectId}/tasks                      →  201
GET    /api/projects/{projectId}/tasks                      →  200  (paginated, filterable)
GET    /api/projects/{projectId}/tasks/{taskId}             →  200
PUT    /api/projects/{projectId}/tasks/{taskId}             →  200
DELETE /api/projects/{projectId}/tasks/{taskId}             →  204
PATCH  /api/projects/{projectId}/tasks/{taskId}/status      →  200
```

Task listing accepts these optional query parameters. Filters are combined with AND and apply only to the requested project.

| Parameter | Meaning |
|---|---|
| `status` | `TODO`, `IN_PROGRESS`, `IN_REVIEW`, or `DONE` |
| `priority` | `LOW`, `MEDIUM`, or `HIGH` |
| `assigneeId` | Positive user ID; a user with no matching assignments yields an empty page |
| `dueDateFrom` / `dueDateTo` | Inclusive bounds in `YYYY-MM-DD` format; either bound may be omitted; undated tasks are excluded when a bound is supplied |
| `overdue` | `true` selects tasks due before today's UTC date with status other than `DONE`; `false` selects all other tasks, including undated and completed tasks |
| `search` | Case-insensitive literal substring in title or description; surrounding whitespace is trimmed and blank search is ignored |
| `sort` | `createdAt`, `dueDate`, `priority`, or `title`, optionally followed by `,asc` or `,desc`; default `createdAt,desc`; a field without a direction uses ascending order |
| `page` / `size` | Zero-based page (default `0`, minimum `0`) and page size (default `20`, clamped to `1–100`) |

Priority sorts in LOW → MEDIUM → HIGH order ascending, and the reverse descending. Title sorting ignores case. Every sort uses `id` in the same direction to break ties. Undated tasks always come last when sorting by due date. Pagination metadata counts the filtered results.

SQL wildcard characters such as `%` and `_` are treated as literal search text. URL-encode search values when constructing a URL. Invalid query values, unsupported sorts, and reversed date ranges return JSON `400` errors.

Example:

```text
GET /api/projects/1/tasks?status=IN_PROGRESS&priority=HIGH&assigneeId=3&dueDateFrom=2026-10-01&overdue=true&search=review&sort=dueDate,asc&page=0&size=20
```

### Project summary

`GET /api/projects/{projectId}/summary` returns counts for the whole project, independently of task-list filters. All current members can read it; non-members receive `404`.

```json
{
  "projectId": 1,
  "totalTasks": 6,
  "completedTasks": 2,
  "overdueTasks": 1,
  "undatedTasks": 2,
  "myOpenTasks": 2
}
```

`completedTasks` counts `DONE` tasks. `overdueTasks` uses the same UTC rule as task listing. `undatedTasks` counts all tasks without a due date, including completed ones. `myOpenTasks` counts tasks assigned to the caller whose status is not `DONE`. These counts can overlap; an empty project returns zero for every count.

### Comments
```
POST   /api/projects/{projectId}/tasks/{taskId}/comments              →  201
GET    /api/projects/{projectId}/tasks/{taskId}/comments              →  200  (paginated)
PUT    /api/projects/{projectId}/tasks/{taskId}/comments/{commentId}  →  200  (author only)
DELETE /api/projects/{projectId}/tasks/{taskId}/comments/{commentId}  →  204  (author only)
```

Create and update requests accept a required, nonblank `content` string of at most 10,000 characters. Leading and trailing whitespace is trimmed. The author is taken from the authenticated user.

Example request body:

```json
{
  "content": "Implementation is ready for review."
}
```

Example response:

```json
{
  "id": 42,
  "version": 0,
  "taskId": 7,
  "authorId": 3,
  "content": "Implementation is ready for review.",
  "createdAt": "2026-10-29T10:00:00Z",
  "updatedAt": "2026-10-29T10:00:00Z"
}
```

Listing accepts `page` (zero-based, default `0`) and `size` (default `20`, clamped to `1–100`); negative pages become `0`. Comments are ordered oldest first by `createdAt`, then `id`, and returned in a `{ content, page, size, totalElements, totalPages }` envelope.

All project members can read and post comments. Only the author can edit or delete a comment, including when another member is the project owner (`403` otherwise). Removing a member immediately revokes access through their existing JWT while retaining their comments. Non-members and mismatched project/task/comment URLs receive `404`. Mutations require a CSRF token.

## Decisions and assumptions

- JWT authentication uses HttpOnly, SameSite=Lax cookies, with Secure enabled by default. CSRF protection is enabled for all state-changing endpoints.
- Passwords are hashed with BCrypt and never returned or logged.
- All timestamps are stored and returned in UTC.
- Enums (status, priority) are stored as strings in the database.
- Deleting a project cascades to tasks, comments, and memberships but preserves user records.
- Flyway manages schema; Hibernate is set to `validate` (it never auto-creates or alters tables).
- "Overdue" means dueDate is before today's UTC date and status is not DONE.

## Version preconditions

Project, task, and comment responses include numeric `version`. Send that value as one quoted `If-Match` header on PUT, PATCH, and DELETE requests for those resources. Membership changes do not require this header. For comments, obtain the version from the paginated comment list.

```text
If-Match: "0"
```

A missing header returns 428 `PRECONDITION_REQUIRED`. A stale version returns 412 `PRECONDITION_FAILED`. A malformed header returns 400. Reload and resolve a 412 conflict before submitting another edit. An edit that changes persisted data increments the version and returns the persisted `updatedAt` value. Removing a member increments affected task versions when unassigning their tasks.

Passwords must have at least 8 characters and at most 72 UTF-8 bytes. Non-ASCII characters can use multiple bytes. Invalid input returns 400 with field errors. Unique-data conflicts and concurrent database conflicts return 409. Unexpected errors return a generic JSON 500 and are logged server-side.

## Deployment and recovery

See [docs/OPERATIONS.md](docs/OPERATIONS.md) for TLS, Vault provisioning, health probes, metrics, backups, restore, and V3 migration requirements. The base Kubernetes manifests use internal services and a release image tag. The Minikube overlay is in `deploy/local`.

## Bruno collection

Open the `bruno` directory in Bruno, select environment `Local`, and enable its cookie jar. Set fresh owner and member emails before running all 28 requests in sequence. The collection captures CSRF tokens, IDs, and resource versions. Request 05 fetches a new CSRF token after login. Run a CSRF request again after logout or whenever its cookie has been cleared.

The collection includes all authentication, project, membership, task, comment, filter, and summary routes. Destructive requests operate on the project created by the collection. For repeated runs, use fresh emails or an isolated disposable database. The request bodies and responses in the collection are also API examples.

Build the runtime image with `docker build -t task-manager-api:0.0.1 .` after verification. If your Maven repositories require the local mirror configuration, supply it with `--secret id=maven-settings,src=/path/to/settings.xml`. BuildKit mounts the settings only during the build.

Vault runs in Kubernetes namespace `vault` with its UI enabled. See [docs/VAULT.md](docs/VAULT.md) for the HTTPS UI and migration/recovery instructions. The complete documentation index is [docs/README.md](docs/README.md).

The verified Minikube overlay pins an artifact tag in deploy/local/kustomization.yaml. When rebuilding, tag and load the new artifact explicitly from the Docker daemon with --daemon=true --overwrite=true, update that overlay tag, and apply it. The final recorded verification passed 113 Maven tests and all 28 Bruno requests.
