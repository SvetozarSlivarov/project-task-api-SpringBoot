# Deployment and recovery

## Configuration and secrets

The application requires a unique JWT signing secret of at least 32 UTF-8 bytes. Generate one with `openssl rand -hex 32` and supply it through `JWT_SECRET` or Vault. The test profile uses a separate test-only key. Secure cookies are enabled by default. The `local` profile permits HTTP development.

The previous MySQL Secret manifest contained plaintext credentials. It now contains provisioning instructions and is excluded from Kustomize. If the previous values were deployed or shared, rotate the actual MySQL accounts and update Kubernetes and Vault. Changing a Secret or `MYSQL_PASSWORD` does not change an existing account password on a persistent volume. Coordinate the rotation with dependent applications.

Create namespaces with `kubectl apply -f k8s/namespaces.yaml`. Provision `mysql-credentials` in `task-manager-db` through your secret manager or a private env file containing these keys.

```text
root-password=<unique root password>
username=taskuser
password=<unique application password>
database=taskmanager
```

```bash
kubectl -n task-manager-db create secret generic mysql-credentials --from-env-file=/secure/path/mysql.env
```

Keep the env file outside the repository with mode 0600. The API reads Vault KV v2 at `secret/data/task-manager/database` with fields `url`, `username`, `password`, and `jwt-secret`. The injected config file is required at startup. The database hostname is `mysql.task-manager-db.svc.cluster.local`. For connections across untrusted networks, configure MySQL TLS with `sslMode=VERIFY_IDENTITY` and a trusted certificate and JVM truststore.

## Kubernetes and Vault

Render the base with `kubectl kustomize k8s`. Render the Minikube overlay with `kubectl kustomize deploy/local`. The local overlay selects the local image and HTTP API cookies. Vault runs with verified TLS in namespace vault, using Helm release task-manager-vault. The application uses the same namespace and endpoint configuration as the base.

The base uses ClusterIP, resource requests and limits, non-root containers, a read-only API filesystem, and writable `/tmp`. Configure a StorageClass for the PVC and verify the database image's UID and volume permissions for your platform.

Build and push an immutable release image and set its registry reference or digest in a deployment-specific Kustomize overlay. The base image `task-manager-api:0.0.1` is the local build tag. For Minikube, build or load that tag with `minikube -p task-manager image load --daemon=true --overwrite=true task-manager-api:0.0.1`.

Terminate HTTPS at the deployment's ingress or load balancer. Supply the real hostname and certificate in that deployment's overlay. Keep MySQL and Vault on internal services.

Vault Helm values in `k8s/vault/values.yaml` configure three Raft replicas, TLS, persistent storage, and an internal service. Complete the following provisioning steps before starting the API.

1. Create namespace `vault` and Secret `vault-tls` containing `tls.crt`, `tls.key`, and `ca.crt`. Certificate SANs must cover `task-manager-vault.vault.svc`, `task-manager-vault-0.task-manager-vault-internal`, and the peer service names used by the installation.
2. Install Helm release task-manager-vault in namespace vault using a pinned, reviewed version of the official HashiCorp Vault chart with those values. Initialize and unseal Vault or configure the approved auto-unseal mechanism. Join and unseal the peers and retain recovery material outside the cluster.
3. Enable Kubernetes authentication and bind role `task-manager-app` to service account `task-manager-app` in namespace `task-manager`, with policy `k8s/vault/task-manager-app-policy.hcl`.
4. Create Secret `vault-ca` in `task-manager` containing trusted `ca.crt`. Populate the KV entry before starting the API.
5. Apply the manifests after the image and secrets are available. Confirm the injected file, Flyway migration results, and readiness.

## Health, metrics, and logs

`/api/health` remains the compatibility health endpoint. Kubernetes uses `/actuator/health/liveness` for process availability and `/actuator/health/readiness` for readiness including MySQL connectivity. The startup probe allows up to five minutes for migrations and JVM startup.

Actuator and Micrometer collect JVM, HTTP, connection-pool, and process metrics. HTTP management endpoints other than the two health probes are denied. For trusted local administration, enable Spring JMX with `SPRING_JMX_ENABLED=true` and connect through the JVM's local attach mechanism. Health and metrics MBeans are exported. Remote JMX requires a separate authenticated configuration.

Unexpected API errors are logged with stack traces while clients receive a generic JSON error. Avoid logging request bodies or Cookie and Authorization headers. Collect container logs in the deployment's logging service and alert on readiness failures, elevated 5xx rates, and connection-pool exhaustion.

## Backup and restore

For the Compose database, use a secure backup location.

```bash
mkdir -p /secure/backup/location
./scripts/backup.sh /secure/backup/location/taskmanager-2026-11-25.sql.gz
```

The script takes a transaction-consistent InnoDB dump including Flyway history, compresses it, checks gzip integrity, uses private file permissions, and refuses to overwrite a backup. Encrypt stored backups and copy them to separate storage. Configure scheduling and retention according to recovery objectives. Vault and Kubernetes storage metadata need their own backups.

Rehearse restore in an isolated MySQL instance with a separate Compose project and volume. Stop the API and verify the selected Compose service and database before running the command.

```bash
./scripts/restore.sh /secure/backup/location/taskmanager-2026-11-25.sql.gz --confirm-restore=project_task_manager
```

The confirmation must match the database in the target container. Restore overwrites tables. Start the application version compatible with the backup, let Flyway apply later migrations, check readiness, and verify users, projects, tasks, comments, and login. Restore can bring back old authentication versions and refresh tokens. Rotate the JWT key and clear restored refresh tokens before reopening access. Retain the pre-restore backup for rollback.

For Kubernetes, use transaction-consistent dumps or managed database backup and point-in-time recovery. Rehearse restoration into an isolated database or namespace. Back up Vault with authenticated Raft snapshots and retain recovery keys separately. Define and test recovery time and recovery point objectives.

## Release and migration

V3 adds entity versions, per-user authentication versions, and a refresh-token expiry index. Back up before deployment and coordinate the authentication rollout. Existing JWTs lack the issuer and version claims and require users to log in again. Rollback must account for schema and data compatibility. Preserve already-applied Flyway migrations.

Clients must use the CSRF cookie and header handshake and send a quoted resource version in `If-Match` for project, task, and comment update and delete requests. A 412 response requires reloading and resolving the conflict.

## Local Vault UI and namespace

See [VAULT.md](VAULT.md) for the dedicated namespace, UI access, TLS trust, unseal commands, and encrypted-storage migration. The existing Vault recovery key and administrative token were retained at the user's request. The database application and root passwords that matched the removed plaintext manifest were rotated, and Kubernetes and Vault were updated together. Recovery credentials and pre-change backups are private under .local-secrets.
