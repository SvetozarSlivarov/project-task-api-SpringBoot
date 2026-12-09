# Project documentation

This folder records the implementation, review findings, fixes, verification, and deployment work through 2026-11-30, including the Angular frontend. It contains operational instructions without secret values.

| Document | Contents |
|---|---|
| [FRONTEND.md](FRONTEND.md) | Delivered browser flows, architecture, local startup, and web deployment |
| [DEMO_DATA.md](DEMO_DATA.md) | Example projects, teammates, tasks, discussions, and repeatable local seeding |
| [FRONTEND_IMPLEMENTATION_PLAN.md](FRONTEND_IMPLEMENTATION_PLAN.md) | Angular/TypeScript frontend plan with English UI, stages, contracts, and acceptance criteria |
| [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md) | Architecture, domain model, permissions, and implementation boundaries |
| [API_REFERENCE.md](API_REFERENCE.md) | Authentication, route contracts, examples, CSRF, and version preconditions |
| [SECURITY.md](SECURITY.md) | Token lifecycle, password rules, secret handling, and security decisions |
| [VAULT.md](VAULT.md) | Dedicated Vault namespace, UI access, TLS, unseal, and migration recovery |
| [NETWORKING.md](NETWORKING.md) | Service/Pod IPs, DNS, namespaces, and local port forwarding |
| [OPERATIONS.md](OPERATIONS.md) | Configuration, Kubernetes, Vault, metrics, backup, restore, and release procedures |
| [VERIFICATION.md](VERIFICATION.md) | Tests, runtime checks, collection checks, and validation limits |
| [REVIEW_AND_CHANGES.md](REVIEW_AND_CHANGES.md) | Original review findings and their implementation changes |
| [CURRENT_STATE.md](CURRENT_STATE.md) | Current local cluster, completed work, and remaining verification |

The repository [README](../README.md) is the startup guide. [TASKS.md](../TASKS.md) retains the staged build history. The [Bruno collection](../bruno) contains executable request examples.
