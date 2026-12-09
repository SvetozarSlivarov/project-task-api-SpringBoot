# Current state — 2026-11-30

## Verified implementation

The API review fixes and complete Angular/TypeScript frontend are implemented. Maven verification passed 115 tests with zero failures, errors, or skips. Frontend lint, 11 unit/component tests, the production build, and nine real-backend Chromium workflows passed. A separate browser smoke check passed against the deployed Minikube UI. JaCoCo recorded 98.1% line coverage and 88.6% branch coverage. The earlier API review also passed all 28 Bruno requests and status checks on 2026-11-27.

The runtime image was verified using its platform configuration digest. The local overlay pins the verified artifact tag. Minikube image loading uses the Docker daemon explicitly to avoid reusing an older cached image.

## Local cluster

All Kubernetes commands target context task-manager. Minikube was started with --keep-context, preserving the previous default context.

| Component | Namespace | Verified state |
|---|---|---|
| API | task-manager | Healthy, two containers ready, current tested image |
| Web UI | task-manager | Healthy, one container ready, same-origin API proxy and SPA routes |
| MySQL | task-manager-db | Healthy, persistent data, rotated credentials |
| Vault server | vault | Healthy, initialized and unsealed, TLS and UI enabled |
| Vault injector | vault | Healthy, application authentication verified |

Vault uses Helm release task-manager-vault and the API endpoint https://task-manager-vault.vault.svc:8200. The UI is available through service task-manager-vault-ui. See [VAULT.md](VAULT.md) for the port-forward and HTTPS trust instructions.

The original Vault cluster identity, policies, secrets, root token, and unseal key were preserved. The old Vault release in task-manager was retired. Its original data-vault-0 PVC remains as an encrypted recovery copy. A private encrypted archive and resource/configuration backups are under .local-secrets.

The database application and root passwords that matched the removed plaintext manifest were replaced, and Kubernetes and Vault were updated together. MySQL and API restarted successfully. Recovery credentials are private in .local-secrets/mysql-credentials-recovery.json.

## User decisions

The frontend uses Angular 22.3, TypeScript 6, Angular Material/CDK, and an English interface. Project/team/task/comment/account flows, filters, a paginated status board, summaries, conflict review, cookie-session recovery, and responsive layouts are delivered. See [FRONTEND.md](FRONTEND.md).

The local overlay pins API image task-manager-api:0.0.1-f5282a7957fe and web image task-manager-web:0.0.1-0fc7740bbb0c. Both running artifact checksums matched the tested image files. The UI is available at http://127.0.0.1:4300 while the task-manager-web port-forward is active. Its Service IP is 10.106.198.196; browser access uses the forwarded port. To restart the forward, follow [frontend/README.md](../frontend/README.md).

The API rollout initially hit an expired Vault injector webhook leaf certificate. Restarting the injector regenerated its admission TLS certificate; recreating the API pod then restored injection and completed startup. This did not rotate Vault unseal or root credentials. The temporary Minikube verification projects and both smoke accounts were removed.

Logout keeps all-device scope and now revokes access tokens immediately. Existing resource edits/deletes require If-Match. Vault has an enabled UI and its own Kubernetes namespace. The user requested retaining the supplied Vault unseal key and root token, and those credentials remain valid.

## Operational follow-up

The local UI now has a persistent demo dataset for the main account: four visible projects, 100 tasks, four example colleagues, and 87 added comments. The existing Website Redesign records were preserved. The seed and its repeatability/browser checks are documented in [DEMO_DATA.md](DEMO_DATA.md). Private backups and demo account access are in .local-secrets. The active frontend port-forward is http://127.0.0.1:4300.

Hosted GitHub Actions requires a repository push. Production ingress, certificate issuance, storage provisioning, remote monitoring, and recovery objectives remain environment-specific operational configuration. The local deployment uses standalone file storage; production Raft HA values are supplied separately.
