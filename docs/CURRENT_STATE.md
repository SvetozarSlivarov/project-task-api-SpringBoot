# Current state — 2026-11-27

## Verified implementation

All review fixes are implemented and verified. The clean Maven suite passed 113 tests with zero failures, errors, or skips. All 28 Bruno requests and their status checks passed against the deployed API. JaCoCo recorded 98.1% line coverage and 88.6% branch coverage.

The runtime image was verified using its platform configuration digest. The local overlay pins the verified artifact tag. Minikube image loading uses the Docker daemon explicitly to avoid reusing an older cached image.

## Local cluster

All Kubernetes commands target context task-manager. Minikube was started with --keep-context, preserving the previous default context.

| Component | Namespace | Verified state |
|---|---|---|
| API | task-manager | Healthy, two containers ready, current tested image |
| MySQL | task-manager-db | Healthy, persistent data, rotated credentials |
| Vault server | vault | Healthy, initialized and unsealed, TLS and UI enabled |
| Vault injector | vault | Healthy, application authentication verified |

Vault uses Helm release task-manager-vault and the API endpoint https://task-manager-vault.vault.svc:8200. The UI is available through service task-manager-vault-ui. See [VAULT.md](VAULT.md) for the port-forward and HTTPS trust instructions.

The original Vault cluster identity, policies, secrets, root token, and unseal key were preserved. The old Vault release in task-manager was retired. Its original data-vault-0 PVC remains as an encrypted recovery copy. A private encrypted archive and resource/configuration backups are under .local-secrets.

The database application and root passwords that matched the removed plaintext manifest were replaced, and Kubernetes and Vault were updated together. MySQL and API restarted successfully. Recovery credentials are private in .local-secrets/mysql-credentials-recovery.json.

## User decisions

Logout keeps all-device scope and now revokes access tokens immediately. Existing resource edits/deletes require If-Match. Vault has an enabled UI and its own Kubernetes namespace. The user requested retaining the supplied Vault unseal key and root token, and those credentials remain valid.

## Operational follow-up

Hosted GitHub Actions requires a repository push. Production ingress, certificate issuance, storage provisioning, remote monitoring, and recovery objectives remain environment-specific operational configuration. The local deployment uses standalone file storage; production Raft HA values are supplied separately.
