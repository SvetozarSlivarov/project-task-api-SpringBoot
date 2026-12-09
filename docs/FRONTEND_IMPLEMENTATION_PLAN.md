# Frontend implementation plan

Status: implemented, 2026-11-30. Delivered behavior and startup instructions are recorded in [FRONTEND.md](FRONTEND.md); executed checks and local deployment results are in [VERIFICATION.md](VERIFICATION.md).

Confirmed choices are Angular + TypeScript and an English interface. This plan covers the current project, membership, task, comment, summary, and authentication API. The component library is Angular Material with Angular CDK. The backend contract is documented in [API_REFERENCE.md](API_REFERENCE.md), and the current authentication behavior in [SECURITY.md](SECURITY.md).

## 1. Product scope

The home page is My Projects. Each project opens a workspace containing Overview, Tasks, Team, and owner-only Settings. Tasks support a table/list and a status board. A task detail page contains metadata, status actions, and its discussion. The account page displays the current profile.

| Area | Included behavior |
|---|---|
| Authentication | Register, login, session recovery, logout from all devices |
| Projects | Paginated project list, create, read, edit, delete |
| Team | List members, email lookup, add/remove registered members |
| Tasks | Create, read, edit, delete, assign/unassign, optional due date, priority, status |
| Discovery | All current server filters, search, sorting, pagination, shareable query URLs |
| Discussion | Paginated comments, create, author-only edit/delete |
| Overview | Total/completed/overdue/undated/my-open counts and completion ratio |
| Account | Current display name, email, and account creation date |
| Reliability | Loading/empty/error states, access changes, version conflicts, responsive layout |

The existing summary is project-specific. My Projects is the initial home. Cross-project My Tasks and historical charts require additional API support and belong to a later extension.

The proposed visual direction is a light workspace theme, Inter typography, restrained neutral surfaces, one primary accent, and text/icon indicators for statuses and priorities. Product copy and validation messages are English. Desktop, tablet, and mobile layouts use the same routes.

## 2. Technology and code structure

Use the current stable Angular release and its supported Node LTS version, pinning Angular, Material, and CDK to compatible versions when implementation starts. Build with Angular CLI, standalone components, strict TypeScript, Angular Router, HttpClient, Reactive Forms, signals, and RxJS.

Use Angular services and feature stores with signals for state. RxJS handles request cancellation, debounced filtering, and shared authentication recovery. Additional state libraries can be evaluated if implementation demonstrates a need.

```text
frontend/
  src/app/
    core/
      api/          # DTO types, API client, error mapping
      auth/         # AuthStore, CSRF service, interceptors, guards
      layout/       # application shell and navigation
    shared/
      ui/           # dialogs, pagination, status/priority indicators
      validation/   # nonblank, byte length, date-range validators
    features/
      auth/
      projects/
      team/
      tasks/
      comments/
      account/
  e2e/
```

Feature stores track data, loading, errors, and pagination. Cache keys include the user, project, resource, filters, sorting, and page. Logout and account changes clear private feature state. Editor drafts are separate from refreshed server data.

## 3. Routes and screens

| Route | Screen and actions |
|---|---|
| /login | Email/password login, registration link |
| /register | Display name, email, password, confirmation validation |
| /projects | My Projects, pagination, create action, owner/member badges |
| /projects/new | Create project form |
| /projects/:projectId/overview | Project metadata and current summary |
| /projects/:projectId/tasks | List/board view, filtering, sorting, pagination, create action |
| /projects/:projectId/tasks/new | New task form |
| /projects/:projectId/tasks/:taskId | Task details, status actions, comments |
| /projects/:projectId/tasks/:taskId/edit | Task fields editor |
| /projects/:projectId/team | Member list and owner-only member management |
| /projects/:projectId/settings | Owner-only project edit and deletion |
| /account | Current profile information |
| fallback route | Friendly missing/unavailable page |

Authentication guards wait for session initialization. Project children load the visible project before rendering private content. The owner guard checks ownerId against the current user. Comment controls check authorId against the current user. The backend remains authoritative for every operation.

## 4. Cookie authentication and CSRF

All API requests use a relative /api base and withCredentials. HttpOnly authentication cookies remain browser-managed. The frontend stores the current user and masked CSRF response token in memory.

Angular's default cookie-reading XSRF behavior does not match the existing backend: XSRF-TOKEN is HttpOnly, and /api/csrf returns a masked token. Configure HttpClient with a custom CSRF interceptor and disable its default cookie-reading XSRF interceptor. The custom interceptor obtains token/headerName from /api/csrf and applies the returned header to POST, PUT, PATCH, and DELETE.

Session initialization calls /api/users/me. A protected request receiving 401 can perform one refresh and retry once. Login credential failures and failed refresh requests do not recursively trigger refresh. Logout and login invalidate the cached CSRF token, and subsequent mutations obtain a fresh one.

Within one tab, share a single refresh operation across concurrent requests. Across tabs, coordinate refresh with Web Locks and BroadcastChannel. Recheck /users/me after acquiring the lock because another tab may already have refreshed the shared cookies. For a fallback browser path, a failed concurrent refresh waits for an authentication update and rechecks /users/me before clearing the session.

Broadcast login/logout changes to other tabs. Authentication loss clears private stores and returns the user to login with a safe internal return route.

Automatic transport retries apply to appropriate reads. An ambiguous mutation failure preserves the form and prompts the user to check the updated server state before submitting again.

## 5. API integration and proposed small backend additions

The current API can support the core frontend. For readable historical authors and creators, the implementation adds three response fields:

| Response | Added field | Reason |
|---|---|---|
| ProjectResponse | ownerDisplayName | Show project owners without per-card member requests |
| TaskResponse | createdByDisplayName | Creator remains identifiable after leaving the project |
| CommentResponse | authorDisplayName | Historical authors remain identifiable after membership removal |

Existing IDs and versions remain. Fetch/projection changes must preserve bounded query counts, and regression tests must cover removed members' retained comments and task creator names. These additive response fields and bounded-fetch regression tests are implemented as part of the frontend delivery.

Static summary cards can display every current count. Compatible navigation links can open all tasks, DONE tasks, or overdue tasks. Direct undated/open list filtering and a global My Tasks page need additional filters/endpoints, so they are optional extensions.

During development, Angular's proxy forwards /api to the Spring Boot process or the Minikube API port-forward. Deployment uses one browser origin, with the web server forwarding /api to the API Service. A separate-origin deployment would need an explicit credentialed CORS policy.

## 6. Project and team behavior

Create/edit forms enforce required nonblank names and the server's length limits. Project deletion explains that its tasks, comments, and memberships are removed. After successful deletion, clear the workspace state and navigate to My Projects.

Team management searches an exact email and previews the registered user's identity. The action is Add Member, because membership becomes active immediately. Duplicate members receive a field-level conflict message. Removal explains that the member's tasks become unassigned. The owner has no remove action.

After membership changes, refresh members, project member counts, assignee options, affected tasks, and relevant summary data. A removed user's next denied request clears the unavailable project state and returns to My Projects.

## 7. Task list, board, and detail

The task form contains title, description, priority, assignee, and due date. Creation defaults to TODO. Status changes use the separate PATCH action on the detail page or board, matching the existing API's separate update contracts.

Task list state is represented in URL query parameters: view, status, priority, assigneeId, dueDateFrom, dueDateTo, overdue, search, sort, page, and size. Filter changes reset pagination. Search is debounced and superseded requests are cancelled. Sorting and pagination remain server-driven.

Board columns correspond to TODO, IN_PROGRESS, IN_REVIEW, and DONE. A selected status restricts the visible columns; the other filters apply to every visible column. Each column uses its own status-filtered paginated request, total count, and Load More state. Column totals and loading states represent the complete status-filtered result, including additional pages. Dragging between columns changes status with the current version. The persisted sort order controls order within a column. A keyboard-accessible status control provides the equivalent action.

After successful task mutations, refresh the detail, relevant list/board queries, and summary. Optimistic status movement is allowed only with rollback and conflict handling. General edits preserve the draft until the server confirms success.

Due dates remain YYYY-MM-DD calendar values and are not converted through UTC ISO timestamps. Display timestamps in the user's timezone with English formatting. Overdue badges use the server's overdue value so they agree with summary counts.

## 8. Comments, validation, and conflicts

Comments render as plain text with line breaks. The component preserves the server's oldest-first ordering and paginated envelope. Posting can navigate to the last discussion page so the new comment is visible. Edit/delete actions appear for the current author while the project is accessible.

Reactive Forms mirror field constraints. Password validation includes TextEncoder byte length, with a maximum of 72 UTF-8 bytes. Backend fieldErrors map to controls. Text rendering uses Angular's escaping and avoids unsafe HTML bypasses.

| Response | Frontend behavior |
|---|---|
| 400 | Display field/form validation errors |
| 401 | One coordinated refresh, then login if recovery fails |
| 403 | Explain unavailable permission/security state, refresh relevant access context |
| 404 | Show unavailable resource/access state and clear stale context |
| 409 | Show duplicate membership/email, invalid assignment, or concurrency conflict |
| 412 | Keep the draft, fetch updated data, and offer explicit conflict review |
| 428 | Reload the resource/version and surface the missing-precondition error |
| network/5xx | Preserve input, show service error, offer an appropriate retry |

Every project/task/comment update and delete sends one quoted If-Match version. A 412 never silently replaces the expected version and overwrites the resource. A conflict view shows current server values alongside the user's draft. Deletes require renewed confirmation if the resource changed.

Comment conflict review reloads the discussion page; a dedicated nested GET comment endpoint can be considered if efficient single-comment recovery is needed later.

## 9. Implementation stages and acceptance gates

| Stage | Deliverables | Acceptance gate |
|---|---|---|
| 0. UX and contracts | Wireframes, routes, API-action matrix, component theme, typed DTO contract | Every current business/auth API action has a screen/action and access rule |
| 1. Foundation | Angular workspace, strict typing, linting, Material theme, responsive shell, routing, dev proxy | Routes load directly and layouts work at desktop/mobile sizes |
| 2. Auth and read contracts | Registration/login/account, CSRF/refresh interceptors, auth guards, proposed display-name fields | Refresh, expired login, multiple requests/tabs, logout, and account switching verified |
| 3. Projects and team | My Projects, CRUD, owner settings, member lookup/add/remove | Owner/member/outsider paths match backend permissions |
| 4. Task list and detail | Task CRUD, assignment, dates, priority, status, filters/sort/page URL state | All current task operations work and refresh restores filters |
| 5. Board and discussion | Paginated status columns, accessible status movement, comment CRUD | Correct totals beyond one page, author rules, historical names, and conflict rollback |
| 6. Overview and UX completion | Summary cards, completion ratio, loading/empty/error states, conflict review | Counts update after task/member changes and drafts survive failures |
| 7. Verification | Unit/component tests, Playwright workflows, accessibility and responsive checks | Critical workflows pass through the normal browser entry points |
| 8. Deployment and handoff | Web image, same-origin proxy, Kubernetes Service/Deployment, CI jobs, user/developer docs | Browser workflows pass against Minikube and deep-link reload works |

Each stage should leave a working browser flow. An initial usable release is reached after task list/detail; the full planned frontend includes the board, discussion, summary, reliability, and deployment stages.

## 10. Test strategy

Use Angular's supported unit test setup with HttpTestingController for request contracts and interceptors. Test concurrent 401 handling, CSRF invalidation, version headers, and validation boundaries. Component tests cover form errors, permissions, loading, and draft preservation.

Playwright exercises owner A, member B, and outsider C through registration/login, project creation, membership, task assignment/status, comments, filters, summaries, removal, and deletion. Additional cases cover 412 conflicts, access expiry, multi-tab refresh, all-device logout, pagination beyond one page, keyboard actions, mobile layouts, and direct route reload.

CI end-to-end tests use an isolated API/MySQL/web stack with test secrets and a disposable database. The development and Minikube databases are separate from that test fixture. A final Minikube smoke check validates the real routing, cookies, and deployment.

## 11. Build and deployment

Create a static Angular production bundle and a web image using an unprivileged server. Serve index.html for SPA routes and proxy /api to the existing API Service. Forward cookies, CSRF, and If-Match headers, preserving JSON API errors. Public frontend configuration contains the API path and UI settings.

Deploy task-manager-web in namespace task-manager alongside the API, with a ClusterIP Service, resource limits, readiness, and a writable temporary volume when required by the web server. Production HTTPS is terminated at the deployment ingress. Vault remains in its dedicated namespace and supplies secrets to the backend.

Extend CI with npm ci, lint, supported Angular unit tests, production build, and Playwright. Upload relevant reports and document proxy settings, local startup, browser flows, and deployment.

## 12. Completion criteria

- Every existing business and authentication API operation has a usable browser flow; operational health endpoints are covered by deployment smoke checks.
- English UI copy is consistent and forms meet desktop/mobile accessibility requirements.
- Owner/member/author restrictions match the backend, including membership removal.
- CSRF, coordinated refresh, all-device logout, and account-cache clearing work.
- Pagination/filter totals are correct, including board columns with more than one page.
- Dates and overdue indicators agree with the server.
- Version conflicts preserve drafts and require explicit resolution.
- Critical Playwright workflows pass against a real isolated backend.
- The web image works in Minikube through one browser origin and supports deep links.
- Documentation and verification results cover the delivered behavior.

Estimated effort is approximately 3–5 development weeks for one developer, subject to the design review, agreed backend read additions, and testing/deployment work. The estimate will be refined after the UX and contract stage.
