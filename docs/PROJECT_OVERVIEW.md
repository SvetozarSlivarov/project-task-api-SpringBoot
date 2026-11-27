# Project overview

Project Task Manager is a REST backend for collaborative projects, tasks, and comments. It uses Java 25, Spring Boot 3.4.5, Spring Security, Spring Data JPA, MySQL 8.4, Flyway, and JJWT. Maven Wrapper 3.9.9 provides the build. Testcontainers supplies isolated MySQL databases for tests.

## Architecture

Controllers validate HTTP input and delegate to transactional services. Services enforce membership, ownership, assignment, and author rules. Repositories implement persistence and database queries. DTO records define the public JSON contract and prevent entities or password hashes from being serialized directly.

```mermaid
flowchart LR
    Client --> Security[JWT and CSRF filters]
    Security --> Controllers
    Controllers --> Services[Transactional services]
    Services --> Repositories
    Repositories --> MySQL
    Flyway --> MySQL
```

The source package is `com.project.task.manager.ProjectTaskManager`. Its folders are `controller`, `service`, `repository`, `domain`, `security`, `config`, and `web`. The application disables Open Session in View. Flyway owns schema changes and Hibernate validates the schema.

## Domain and database

| Entity | Main fields and relationships |
|---|---|
| User | Display name, normalized unique email, BCrypt password hash, authentication version |
| Project | Name, description, owner, timestamps, optimistic version |
| ProjectMember | Project, user, joined timestamp, unique project/user pair |
| Task | Project, title, description, status, priority, assignee, creator, due date, timestamps, version |
| Comment | Task, author, content, timestamps, version |
| RefreshToken | User, SHA-256 token hash, expiration, creation timestamp |

```mermaid
erDiagram
    USER ||--o{ PROJECT : owns
    USER ||--o{ PROJECT_MEMBER : joins
    PROJECT ||--o{ PROJECT_MEMBER : contains
    PROJECT ||--o{ TASK : contains
    USER ||--o{ TASK : creates
    USER o|--o{ TASK : assigned
    TASK ||--o{ COMMENT : contains
    USER ||--o{ COMMENT : authors
    USER ||--o{ REFRESH_TOKEN : authenticates
```

V1 creates the business tables, constraints, and task/comment indexes. V2 creates refresh tokens. V3 adds entity versions, the user authentication version, and a refresh-token expiry index. Applied migrations are preserved.

Deleting a project removes memberships, tasks, and comments and preserves users. Removing a member unassigns that user's tasks in the selected project and increments affected task versions. Existing comments remain. Timestamps use UTC and microsecond precision. Due dates are calendar dates, and overdue means a date before today's UTC date with a status other than DONE.

## Authorization

| Operation | Allowed caller |
|---|---|
| Read a project, tasks, comments, or summary | Current project member |
| Edit/delete a project or manage members | Project owner |
| Create/edit/delete tasks or change status | Current project member |
| Assign a task | A current project member may assign another current member |
| Create a comment | Current project member |
| Edit/delete a comment | Its author while still a current member |

The owner is also a member and cannot be removed. Non-members receive 404 for project resources to avoid revealing their existence. Owner-only or author-only mutations on visible resources return 403. Nested task/comment IDs must belong to the project and task in the URL.

## Consistency and query behavior

Mutations acquire the project row lock before checking membership or assignment. Membership removal and task/comment changes therefore serialize within a project. Entity versions and required If-Match headers prevent stale clients from overwriting edits or deleting changed resources. Database conflicts produce a 409 response.

Project lists fetch member counts in one batch. Member lists fetch user details with an entity graph. Summaries use one aggregate SQL query. Task filters combine with AND, preserve project isolation, escape literal SQL wildcard characters, and support stable sorting with an ID tie-breaker.

The repository contains the backend API, tests, deployment manifests, operational scripts, and request collection. Frontend screens, email verification, password reset, notifications, and attachments are outside the implemented API scope.
