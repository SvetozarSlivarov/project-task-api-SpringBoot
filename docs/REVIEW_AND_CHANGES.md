# Review findings and changes

The review examined source code, database migrations, configuration, tests, Docker/Kubernetes files, documentation, and Git state. Baseline verification on 2026-11-25 passed 97 tests. Separate diagnostic probes found defects absent from that suite.

| Finding | Change |
|---|---|
| Valid refresh returned 500 from a detached lazy User | Return immutable token values generated inside the rotation transaction |
| JWT signing key had a public fallback | Require an external key, validate its strength, and keep the test key in test resources |
| JWT cookies were used with CSRF disabled | Enable cookie CSRF protection and provide the public token endpoint |
| Cookies lacked Secure and explicit SameSite | Secure defaults, HttpOnly, SameSite=Lax, and an explicit HTTP local profile |
| Kubernetes file contained database passwords | Remove values, document external provisioning, and protect local secret files |
| Password validation allowed BCrypt's byte-limit failure | Add UTF-8 byte validation to registration and login |
| Missing request parameters returned 500 | Preserve framework HTTP statuses and return JSON errors |
| Task updates returned stale timestamps | Flush before response mapping and use consistent microsecond precision |
| Logout left access tokens reusable and failed with refresh-only access | Persist authentication versions and implement immediate all-device logout |
| Expired token deletion rolled back and cleanup was unused | Commit expiry rejection cleanup, schedule cleanup, and add an expiry index |
| Refresh rotation was vulnerable to concurrent use | Serialize login, refresh, and logout through user/token locks |
| Concurrent membership changes could invalidate assignment checks | Lock the project before membership and assignment reads |
| Stale edits silently overwrote newer values | Add optimistic versions and required If-Match preconditions |
| Project/member listings used N+1 queries | Batch member counts and fetch member user details together |
| Summaries executed five count queries | Use one aggregate SQL query |
| Readiness always returned UP | Add Actuator readiness with DB health, liveness, and startup probes |
| Runtime/deployment defaults were incomplete | Non-root runtime, read-only API filesystem, resources, ClusterIP, TLS Vault values, local overlay |
| CI and coverage reports were absent | GitHub Actions verification and JaCoCo reporting |
| Backup/restore procedure was absent | Transaction-consistent scripts, target confirmation, and recovery runbook |
| Documentation described obsolete sessions | Document JWT cookies, CSRF, refresh, logout, versions, and current examples |
| Request collection was unfinished | Add the 28-request Bruno collection and explicit status checks |

## Additional defects found during verification

The first recovery smoke fixture created an unrelated table before Flyway initialized the schema. The fixture was cleared before starting the API. Backup/restore and runtime checks then passed.

Bruno validation caught improperly indented JSON body blocks. The body formatting was corrected.

The first complete Bruno flow exposed CSRF reset between authenticated requests. Spring Security 6.4 implicitly installed session management when SessionCreationPolicy was configured. That invoked the CSRF authentication strategy on JWT requests. The fix disables session management and uses NullSecurityContextRepository and NullRequestCache. A real HTTP test reuses one token across reads and multiple mutations.

The Minikube profile was initially stopped. It was started with --keep-context. Vault was initialized but sealed. The supplied local key unsealed it. The application rollout experienced transient DNS resolution failure during MySQL replacement and subsequently became available.

## Compatibility changes

Clients must perform the CSRF handshake and include If-Match on existing resource mutations. Existing JWTs predating issuer/authentication-version claims require login again. Logout affects all devices immediately. Production cookies require HTTPS, and local HTTP requires the local profile.

Already-applied V1 and V2 migrations were preserved. V3 adds the new columns and index. Existing users, projects, tasks, comments, and memberships are retained.

## Vault namespace and UI — 2026-11-26

Vault moved from task-manager to vault under Helm release task-manager-vault. Its encrypted file storage was copied while the source and destination servers were stopped. The destination retained the original cluster identity, policies, secrets, administrative token, and unseal key. Kubernetes authentication was updated for the destination service account, and the API endpoint uses task-manager-vault.vault.svc.

The local UI and TLS are enabled. The original source PVC and encrypted archive were retained for recovery. The user explicitly requested keeping the existing recovery credentials. The two active database passwords from the removed manifest were separately rotated and their Kubernetes/Vault copies updated.

## Image verification correction and final results

Minikube initially ran the older cached API image. The final artifact was loaded explicitly from the Docker daemon and pinned by a unique artifact tag. Verification then compared the runtime platform configuration digest, rather than the OCI image index digest. The deployed image matched the tested build.

Final verification passed 113 Maven tests and all 28 Bruno requests. Vault UI, TLS, namespace authentication, preserved identity and secrets, and retained backup storage were verified. The old Vault release was retired.
