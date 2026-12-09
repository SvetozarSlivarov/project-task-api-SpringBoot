# Vault namespace, UI, and recovery

The Vault deployment uses Kubernetes namespace `vault` and Helm release `task-manager-vault`. The API remains in `task-manager` and MySQL remains in `task-manager-db`.

| Component | Kubernetes resource |
|---|---|
| Vault server | StatefulSet `task-manager-vault` in `vault` |
| Encrypted storage | PVC `data-task-manager-vault-0` in `vault` |
| Vault API | Service `task-manager-vault`, HTTPS port 8200 |
| Vault UI | Service `task-manager-vault-ui`, HTTPS port 8200 |
| Injector | Deployment `task-manager-vault-agent-injector` |
| Application trust | Secret `vault-ca` in `task-manager` |

The application connects to `https://task-manager-vault.vault.svc:8200`. Its role remains `task-manager-app`, bound to service account `task-manager-app` in namespace `task-manager`. The Vault server uses its own service account in namespace `vault` to review Kubernetes login tokens.

## Open the UI

Run a port-forward in a terminal and keep it running.

```bash
kubectl --context task-manager -n vault port-forward svc/task-manager-vault-ui 18202:8200
```

Open `https://localhost:18202/ui/`. Select token authentication and use the retained local administrative token. The local credentials are stored privately in `.local-secrets/task-manager-vault-current.json`. Their values are excluded from the documentation.

The local TLS certificate is signed by the project's local Vault CA. To trust the endpoint in a browser, import `.local-secrets/vault-namespace-tls/ca.crt` into the browser or operating system's trusted certificates. Keep the CA private key in protected storage. Production certificates are supplied by the deployment's approved CA.

## Start and unseal

```bash
minikube -p task-manager start --keep-context
kubectl --context task-manager exec -it -n vault task-manager-vault-0 -- vault operator unseal
kubectl --context task-manager exec -n vault task-manager-vault-0 -- vault status
```

Enter the existing unseal key at the prompt. This local instance uses one share with threshold one. The CLI verifies Vault through its mounted CA certificate. The user requested retaining the existing unseal key and root token.

## Helm configuration

The local configuration is `k8s/vault/values-local.yaml`. It uses standalone file storage, one 1Gi PVC, TLS, UI, and a single-node-compatible injector update strategy. Production configuration in `k8s/vault/values.yaml` uses Raft HA and TLS with its own certificate and storage provisioning.

For the established local release, use a pinned chart version and client-side updates to preserve the injector controller's webhook CA ownership.

```bash
helm --kube-context task-manager upgrade task-manager-vault hashicorp/vault   --version 0.34.1 --namespace vault --reuse-values --server-side=false   -f k8s/vault/values-local.yaml
```

## Injector admission TLS

The injector's admission-webhook certificate is separate from the Vault server's TLS certificate and recovery credentials. On 2026-11-30 its leaf certificate had expired, so Kubernetes failed open for the Ignore-policy webhook and created an API pod without injection. The API then refused to start because its required /vault/secrets/application.properties was absent. The previous ready API pod continued serving during the failed rollout.

If a new API pod lacks the Vault init/sidecar containers, inspect the injector and API-server webhook errors. For this certificate-expiry case, restarting the injector regenerated admission TLS and updated the webhook CA bundle. Wait for readiness before recreating the API pod:

```bash
kubectl --context task-manager -n vault rollout restart deployment/task-manager-vault-agent-injector
kubectl --context task-manager -n vault rollout status deployment/task-manager-vault-agent-injector
kubectl --context task-manager -n task-manager rollout restart deployment/task-manager-api
kubectl --context task-manager -n task-manager rollout status deployment/task-manager-api
```

Verify that the API has both application and Vault sidecar containers ready. This procedure does not rotate the Vault unseal key or administrative token. Keep the required Spring config import mandatory so missing injection remains a startup failure.

## Namespace migration

The migration stops Vault before copying its encrypted file storage. It preserves the existing Vault cluster identity, policies, secrets, unseal key, and administrative token. The destination server is restored from that storage and is not initialized as a new Vault dataset.

The original PVC `task-manager/data-vault-0` is retained for recovery. The private encrypted archive is `.local-secrets/vault-namespace-move-20261126.tar.gz`. Migration checkpoints and resource backups are also private. Temporary copy helpers are removed after restoration.

Kubernetes authentication is updated to use the destination server's projected service-account token and cluster CA. The API is rolled out against the new endpoint and verified before the old Vault release is retired.

For rollback, stop the destination server before reactivating the retained source storage. Recreate the old release with the saved configuration, verify TLS and unseal it with the retained key, then restore the application's endpoint and validate authentication. Avoid running two writable Vault instances from divergent copies of the same dataset.
