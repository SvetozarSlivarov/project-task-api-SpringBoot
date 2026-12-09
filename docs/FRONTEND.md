# Frontend

The Angular + TypeScript implementation provides an English browser interface for the current API. It lives in frontend/ in the Spring Boot repository and uses Angular Material/CDK, Reactive Forms, signals, RxJS, and lazy route components. The original acceptance plan is [FRONTEND_IMPLEMENTATION_PLAN.md](FRONTEND_IMPLEMENTATION_PLAN.md).

## Supported browser flows

| Area | Delivered behavior |
|---|---|
| Accounts | Registration, login, current profile, session recovery, all-device logout |
| My Projects | Paginated membership-scoped list, owner/member badges, project creation |
| Workspace | Overview, Tasks, Team, owner-only Settings, direct route reload |
| Projects | Owner edits/deletion, version-aware conflict review, permanent deletion confirmation |
| Team | Registered-user email lookup and preview, immediate Add Member, removal with unassignment explanation |
| Tasks | Create/read/edit/delete, assignment/unassignment, priority, calendar due dates, separate status action |
| Discovery | Search, status/priority/assignee/date/overdue filters, server sorting/pagination, shareable query URLs |
| Board | Four status queries, independent totals and Load More, drag status movement, accessible status menu |
| Discussion | Oldest-first paginated comments, posting to the final page, author-only edits/deletes, retained historical author names |
| Reliability | Loading/empty/error states, preserved editor input, explicit concurrent-change review, permission loss handling |
| Layout | Desktop, tablet, mobile, labeled controls, keyboard navigation, skip link, reduced-motion support |

Overview displays all current project-summary counts and the completion ratio. Counts may overlap. My open tasks and undated totals are informational because the API has no direct open/undated filters. The home is My Projects. Cross-project My Tasks, historical charts, profile editing, email invitations, and password recovery require API extensions.

## Authentication and access

All requests use relative /api URLs and browser credentials. The custom CSRF service reads the masked token/headerName from GET /api/csrf. Angular's cookie-reading XSRF extractor is disabled because the server's CSRF cookie is HttpOnly. Login/logout clear the cached handshake; credentials are never stored in localStorage.

Protected requests coordinate one refresh in each tab and retry a rejected 401 once. Web Locks serialize rotation across tabs, with /users/me rechecked after lock acquisition. The fallback waits for another tab's result and rechecks shared cookies; a rejected CSRF handshake can be refreshed once. BroadcastChannel propagates login/logout. Account switches destroy the previous workspace and return to My Projects. A denied nested operation rechecks project access, clearing the workspace when membership was revoked.

The browser follows backend permissions: the owner manages project settings and membership; any member may manage tasks; only a comment author who remains a member may change their comments. The owner has no override for another author's comment. The owner cannot be removed.

## Data and concurrent changes

ProjectResponse includes ownerDisplayName, TaskResponse includes createdByDisplayName, and CommentResponse includes authorDisplayName. The existing IDs and versions remain. Entity graphs fetch the referenced users without per-row lookups; backend tests verify bounded queries and names retained after membership removal.

Edits/deletes send quoted If-Match versions. On 412, editors retain the draft and show current values alongside it. Continuing with the draft explicitly accepts the latest base; saving still requires a separate action. A deletion rejected by a changed version needs review and renewed confirmation. Board status moves wait for success before reloading; rejected moves leave the saved board state intact and explain the conflict.

Filter changes debounce for 300 ms, reset pagination, and update URL query parameters. Superseded reads are cancelled. Board columns query their own status-filtered pages, not a shared first page. Due dates remain YYYY-MM-DD values. Overdue comes from the server; timestamps use the browser's timezone and English formatting. Text is rendered with Angular escaping and preserved line breaks.

## Code and delivery

core/api contains DTOs, request methods, error mapping, and access notifications. core/auth contains cookie-session recovery, CSRF, interceptors, and guards. Workspace state is scoped to its route; feature data and drafts are scoped to components. shared provides validation, indicators, error/conflict UI, and confirmation dialogs. features contains the screen components; e2e contains browser workflows.

The web image contains the static bundle and an unprivileged Nginx server. Its /api proxy keeps the browser on one origin and forwards to the existing API Service. It has SPA fallback, static asset caching, gzip, Content Security Policy, and health checks. Production critical CSS inlining is disabled so loading requires no inline JavaScript handler.

Kubernetes deploys task-manager-web in namespace task-manager, with a ClusterIP Service, resource limits, probes, a read-only root filesystem, and a writable temporary volume. Vault remains in namespace vault. HTTPS termination and public ingress are configured for the target deployment environment.

## Run and verify

Use [frontend/README.md](../frontend/README.md) for development commands. For the deployed local UI:

```bash
kubectl --context task-manager -n task-manager port-forward svc/task-manager-web 4300:8080
```

Open http://127.0.0.1:4300 and register or log in with an application account. Vault root tokens are unrelated to application login.

The disposable browser fixture is compose.e2e.yaml. It uses its own MySQL database in tmpfs and test-only secrets; it does not mount development data or use Vault. Verification records and the final deployed state are maintained in [VERIFICATION.md](VERIFICATION.md) and [CURRENT_STATE.md](CURRENT_STATE.md). Browser automation currently targets Chromium. Hosted CI requires a repository push.
