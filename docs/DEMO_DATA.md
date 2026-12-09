# Local UI demo data

The local task-manager database contains an English example dataset for the main application account (user ID 9). It extends the existing Website Redesign project and adds three projects with realistic tasks and discussions.

| Project | Tasks | To do | In progress | In review | Done | Main account role |
|---|---:|---:|---:|---:|---:|---|
| Website Redesign | 40 | 22 | 8 | 6 | 4 | Owner |
| Mobile App Launch | 24 | 6 | 6 | 6 | 6 | Owner |
| Customer Support Portal | 20 | 5 | 5 | 5 | 5 | Member |
| Q4 Platform Improvements | 16 | 4 | 4 | 4 | 4 | Owner |

Each project has five members: the main account, Alex Morgan, Maya Patel, Daniel Brooks, and Sofia Chen. Maya owns Customer Support Portal. The other projects are owned by the main account.

The seed added four accounts, three projects, 99 tasks, 87 comments, and 19 memberships. The existing project, task, comment, account credentials, and other existing records were preserved. There are 100 example tasks overall. Tasks cover all priorities, assigned/unassigned work, past/future/today dates, and absent due dates. At the initial 2026-11-30 verification, the projects contained 23 overdue and 11 undated tasks in total.

Website Redesign has more than one To do page. Its existing Build responsive homepage task has 25 additional example replies, so its discussion also spans multiple pages. Existing comments remain in that discussion. Other example discussions cover planning, review, and completed work.

## Use the data

Refresh http://127.0.0.1:4300 and open My Projects using your existing account. Each example project is linked to that account's membership, so the browser shows the correct owner/member controls. Tasks and comments remain editable according to the normal API permissions.

Dates are anchored to the UTC day on which missing tasks are inserted. Overdue values continue to come from the server, and may change as days pass or tasks are edited.

## Repeat the seed

[scripts/seed_demo.py](../scripts/seed_demo.py) uses only Python's standard library and kubectl. The English content is in [scripts/demo_data.py](../scripts/demo_data.py). From the repository root:

```bash
# Preview for an existing account
python3 -B scripts/seed_demo.py --owner-id 9

# Add missing example records
python3 -B scripts/seed_demo.py --owner-id 9 --apply
```

Use --api-url to change the local frontend origin. The script targets Kubernetes context task-manager, namespace task-manager-db, and pod mysql-0. API targets are limited to localhost or 127.0.0.1. Registration uses the normal API so demo passwords receive the application's password hashing and validation.

Project, membership, task, and comment inserts run in one database transaction. Existing records are reused, and their fields are not overwritten. The private state file retains resource IDs so a task renamed after seeding is also reused. A local file lock prevents simultaneous runs in the workspace.

Before adding data, the script makes a compressed database backup with private permissions. Demo account credentials and IDs are stored with mode 0600 in .local-secrets/task-manager-ui-demo-9.json. The manifest retains the initial pre-seed backup as backup and the latest run's backup as lastBackup. Backup files use .local-secrets/task-manager-before-demo-*.sql.gz. These artifacts are ignored by Git and excluded from Docker build contexts. Keep the private state file to retain the ID mapping and generated demo account access. Existing account passwords and Vault credentials are not changed.

## Verification

The seed compared existing database rows before and after insertion, verified project access and all board columns through the API, and checked a multi-page discussion. A second execution reported zero new users, projects, tasks, comments, or memberships.

Browser checks verified four project cards, populated summary counts, all board statuses, Load More, discussion pagination with the existing comment retained, a five-person team, and owner controls. Screenshots are under frontend/test-results/demo-*.png. No application rebuild or rollout is required for the data to appear.
