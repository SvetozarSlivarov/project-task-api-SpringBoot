# API reference

All paths start with /api. JSON responses use DTOs. Registration returns 201, successful reads and updates return 200, and successful deletes/logout/refresh return 204. Field validation returns 400 with fieldErrors. Missing authentication returns 401, visible-resource permission failure returns 403, and hidden or mismatched resources return 404.

## Authentication flow

1. GET /api/csrf and retain the cookie. Read token and headerName from the response.
2. Send the returned token in X-XSRF-TOKEN for every state-changing request.
3. Register a user. Registration does not log in.
4. Login and retain access_token and refresh_token cookies.
5. Fetch a new CSRF token after login.
6. Refresh after access expiry. The refresh cookie rotates once.
7. Logout invalidates every device and clears cookies. Fetch a new CSRF token for subsequent anonymous mutations.

```json
{"displayName":"Alice","email":"alice@example.com","password":"password123"}
```

Login accepts email and password. Passwords require at least eight characters and at most 72 UTF-8 bytes. The server normalizes email using Locale.ROOT. Secure cookies are enabled by default, with the local profile allowing HTTP development.

| Method | Path | Purpose |
|---|---|---|
| GET | /health | Compatibility health check |
| GET | /csrf | CSRF cookie/token handshake |
| POST | /auth/register | Create account |
| POST | /auth/login | Issue JWT and refresh cookies |
| POST | /auth/refresh | Rotate refresh cookie and issue access JWT |
| POST | /auth/logout | Idempotent all-device logout |
| GET | /users/me | Current user |
| GET | /users/lookup?email=... | Find user by email while authenticated |

## Projects and membership

| Method | Path | Permission |
|---|---|---|
| POST | /projects | Authenticated user |
| GET | /projects | Caller projects only, paginated |
| GET | /projects/{projectId} | Member |
| PUT | /projects/{projectId} | Owner and If-Match |
| DELETE | /projects/{projectId} | Owner and If-Match |
| GET | /projects/{projectId}/members | Member |
| POST | /projects/{projectId}/members | Owner |
| DELETE | /projects/{projectId}/members/{userId} | Owner |
| GET | /projects/{projectId}/summary | Member |

Create/update bodies contain required name up to 200 characters and optional description up to 5000. Membership creation accepts email. Duplicate membership and owner removal return 409. Removing a member unassigns their tasks in this project and revokes their project access immediately.

```json
{"name":"Release API","description":"Project description"}
```

## Tasks

| Method | Path under /projects/{projectId} | Purpose |
|---|---|---|
| POST | /tasks | Create task |
| GET | /tasks | Filtered, sorted, paginated list |
| GET | /tasks/{taskId} | Read task |
| PUT | /tasks/{taskId} | Update with If-Match |
| PATCH | /tasks/{taskId}/status | Change status with If-Match |
| DELETE | /tasks/{taskId} | Delete with If-Match |

All current project members may manage tasks. Assignment is limited to current members. Null assigneeId unassigns a task. Creator identity comes from authentication. Creation defaults to TODO and MEDIUM. Updates require priority.

```json
{"title":"Review API","description":"Check endpoints","priority":"HIGH","assigneeId":3,"dueDate":"2026-12-01"}
```

Status is TODO, IN_PROGRESS, IN_REVIEW, or DONE. Priority is LOW, MEDIUM, or HIGH. Title is required and limited to 300 characters. Description is limited to 10000.

| Query parameter | Meaning |
|---|---|
| status, priority | Enum filters |
| assigneeId | Positive user ID |
| dueDateFrom, dueDateTo | Inclusive ISO date bounds |
| overdue | True selects late unfinished tasks; false selects all others |
| search | Case-insensitive literal substring in title/description |
| sort | createdAt, dueDate, priority, or title with optional asc/desc |
| page, size | Zero-based page and size clamped to 1–100 |

Filters combine with AND. Reversed date ranges and unsupported sorts return 400. Default ordering is createdAt descending, then ID descending. Every sort includes an ID tie-breaker. Undated tasks sort last by dueDate. Priority uses logical LOW/MEDIUM/HIGH order. Search trims whitespace and treats percent and underscore literally.

Summary returns projectId, totalTasks, completedTasks, overdueTasks, undatedTasks, and myOpenTasks. Counts apply to the entire project and can overlap. myOpenTasks uses the current caller. Overdue uses the UTC date.

## Comments

| Method | Path under /projects/{projectId}/tasks/{taskId} | Permission |
|---|---|---|
| POST | /comments | Member |
| GET | /comments | Member, paginated |
| PUT | /comments/{commentId} | Author and current member, with If-Match |
| DELETE | /comments/{commentId} | Author and current member, with If-Match |

Content is required, nonblank, trimmed, and limited to 10000 characters. Comments are listed oldest first by createdAt and ID. Removing membership retains comments but revokes access. The owner cannot edit another author's comment.

```json
{"content":"Ready for review"}
```

## Versions and errors

Project, task, and comment responses include numeric version. Send it as a quoted If-Match header, such as `If-Match: "0"`. For comments, obtain the version from their list response. Membership mutations do not require this header.

| Status/code | Meaning |
|---|---|
| 400 VALIDATION_FAILED | Invalid field/query value |
| 400 BAD_REQUEST | Invalid body, missing parameter, malformed precondition |
| 401 UNAUTHORIZED / INVALID_CREDENTIALS | Missing/invalid authentication or login failure |
| 403 FORBIDDEN | CSRF or visible-resource authorization failure |
| 404 NOT_FOUND | Missing, hidden, or mismatched nested resource |
| 409 CONFLICT | Duplicate data, invalid assignment, or database concurrency conflict |
| 412 PRECONDITION_FAILED | Resource changed, reload and resolve the conflict |
| 428 PRECONDITION_REQUIRED | Missing If-Match |
| 500 INTERNAL_ERROR | Unexpected server failure, logged internally |

List responses use content, page, size, totalElements, and totalPages. Error responses use code, message, timestamp, and optional fieldErrors. Examples and the current response fields are available in the repository README and Bruno collection.

Project responses include ownerDisplayName, task responses include createdByDisplayName, and comment responses include authorDisplayName. These additive fields retain readable attribution when a creator/author is no longer a project member. Existing IDs and numeric versions are unchanged.
