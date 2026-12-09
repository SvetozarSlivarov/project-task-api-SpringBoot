# Verification record

## Baseline

On 2026-11-25, ./mvnw verify passed 97 tests with no failures, errors, or skips. Diagnostic probes separately reproduced valid-refresh 500, long-password 500, missing-parameter 500, stale task timestamps, insecure cookie attributes, access-token replay after logout, and expired-token retention.

## Regression coverage

SecurityRegressionTest covers working refresh cookies, single-use and concurrent rotation, expiry cleanup, refresh-only logout, all-device replay rejection, missing/invalid CSRF, invalid/expired JWTs, secure cookie attributes, key validation, password byte boundaries, HTTP error status, version preconditions, and protected metrics.

ConcurrencyAndQueryTest verifies bounded SQL statement counts as projects and members grow, assignment blocked by membership removal, and comment posting blocked by membership removal. Real lock waits are observed before releasing the removal transaction.

WorkflowHttpTest uses a real HTTP server and separate cookie stores. It covers collaboration, access revocation, nested resource isolation, summaries, deletion, malformed bodies, authentication, logout, and the CSRF cookie/header handshake. The reuse regression sends one CSRF token across authenticated reads and multiple mutations and passed.

Existing persistence, project, task, comment, and query-flow tests retain their business assertions and use valid CSRF and current versions through test client defaults.

## Executed checks

| Check | Recorded result |
|---|---|
| Final clean full suite | 113 tests, no failures/errors/skips |
| Concurrency and query tests | Three tests passed |
| Docker build | Passed with non-root runtime and optional ephemeral Maven settings |
| Isolated backup/restore | Passed private permissions, overwrite refusal, target confirmation, and data restoration |
| Read-only runtime | Passed Flyway V3, CRUD, CSRF, timestamps, stale edits, refresh, and logout replay |
| Database outage | Readiness returned 503 while liveness remained UP |
| Kubernetes base/local rendering | Passed |
| Server-side local manifest validation | Passed before application rollout |
| Minikube application rollout | Verified image available against Vault in namespace vault |
| Bruno collection | 28 requests and 28 status checks passed |

JaCoCo writes HTML and XML coverage under target/site/jacoco. The final clean run recorded 98.1% line coverage (686 covered, 13 missed) and 88.6% branch coverage (140 covered, 18 missed). GitHub Actions runs clean verify, Kubernetes rendering, and the image build and uploads reports. The workflow has been supplied locally; a hosted Actions run requires a repository push.

## Validation limits

The isolated checks and local Minikube verification exercise development deployment behavior. Production ingress, certificate provisioning, storage class, remote monitoring, and recovery objectives require the target environment. Vault HA values are separate from the standalone local deployment. Hosted CI execution and a production workload test have not been performed in this session.

## Final local verification — 2026-11-27

The deployed runtime configuration digest matched the tested Docker build. All 28 request collection checks passed. Vault UI returned HTTPS 200 with certificate validation. Vault was initialized and unsealed, its cluster identity and KV contents matched the source, and the API authenticated through the destination Kubernetes service account configuration.

The old Vault release was retired after verification, while the original encrypted PVC was retained. The final verification users were removed after the collection deleted its own project. No secret headers or request/response bodies were included in collection reports.

The local UI, dedicated namespace, TLS, preserved recovery credentials, and recovery/archive locations are documented in VAULT.md and CURRENT_STATE.md.

## Frontend integration and release — 2026-11-30

| Check | Result |
|---|---|
| Maven verification with additive display-name DTOs | 115 tests, no failures/errors/skips; 98.1% line and 88.6% branch coverage |
| Historical names and bounded queries | Five ConcurrencyAndQueryTest cases passed |
| Angular lint | Passed |
| Angular unit/component tests | 11 passed: CSRF, concurrent refresh, login invalidation, request versions, validation, preserved conflict drafts |
| Angular production build | Passed; initial bundle about 346 kB raw / 91 kB estimated transfer |
| Isolated real-backend Playwright suite | Nine Chromium workflows passed |
| Desktop/mobile accessibility | No serious or critical axe violations on the checked screens; styles and page overflow checked |
| Visual verification | Desktop overview/board and populated mobile board inspected |
| Container stack | Read-only API/web filesystems, same-origin proxy, healthy disposable MySQL/API/web services |
| Kubernetes | Base/local rendering, server dry run, API and web rollouts passed |
| Minikube browser smoke | Registration/login, task/comment/status, summaries, styles, deep-link reload, deletion and logout passed |
| Deployed artifacts | API jar and web index SHA-256 values matched the tested image files |
| Verification cleanup | Temporary Minikube projects and both smoke accounts removed; remaining smoke-user count zero |

Browser workflows exercise owner/member/outsider permissions, membership removal and unassignment, safe comment text, author controls, task/comment version conflicts, more than one board/discussion page, literal search/date filters, transport failure draft preservation, multiple tabs, a separate browser device, account switching, and refresh fallback with Web Locks disabled.

The browser fixture uses compose.e2e.yaml with a disposable MySQL tmpfs and test-only secrets. It does not use the development or Minikube database. The Minikube smoke uses only its own temporary resources. Reports and screenshots are in frontend/playwright-report and frontend/test-results, both ignored by Git. The deployment smoke script is frontend/scripts/smoke.mjs.

The first Minikube API replacement was not injected because the injector leaf certificate had expired on 2026-11-27. The previous API remained available while the new pod failed startup. Restarting the injector renewed admission TLS, and restarting the API restored its required Vault configuration. The final API pod has two ready containers; the web pod has one. Vault remained initialized and unsealed, with the original cluster ID and recovery credentials.

Hosted GitHub Actions is configured for backend checks, frontend lint/tests/build, and the isolated browser suite. A hosted run still requires a repository push. Automated browser coverage currently targets Chromium; public production ingress/TLS and other production-environment configuration remain external deployment tasks.
