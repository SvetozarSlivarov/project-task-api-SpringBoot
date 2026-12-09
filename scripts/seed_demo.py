#!/usr/bin/env python3
"""Populate the local task-manager cluster without replacing existing records."""

import argparse
import fcntl
import gzip
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
from datetime import datetime, timezone
import urllib.error
import urllib.parse
import urllib.request

from demo_data import HOMEPAGE_DISCUSSION, PEOPLE, PROJECTS

ROOT = Path(__file__).resolve().parent.parent
PRIVATE = ROOT / ".local-secrets"
CONTEXT = "task-manager"
NAMESPACE = "task-manager-db"
POD = "mysql-0"


def sql_text(value):
    return "CONVERT(X'" + value.encode("utf-8").hex() + "' USING utf8mb4) COLLATE utf8mb4_unicode_ci"


def number(value):
    if isinstance(value, bool) or not isinstance(value, int) or value <= 0:
        raise ValueError("Expected a positive resource ID")
    return str(value)


def database(sql=None, dump=False):
    if dump:
        command = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysqldump -u root --single-transaction --quick --no-tablespaces --set-gtid-purged=OFF --hex-blob "$MYSQL_DATABASE"'
    else:
        command = 'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; exec mysql -u root --database="$MYSQL_DATABASE" --default-character-set=utf8mb4 --batch --raw --skip-column-names'
    result = subprocess.run(
        ["kubectl", "--context", CONTEXT, "-n", NAMESPACE, "exec", "-i", POD, "--", "sh", "-ec", command],
        input=None if dump else ("SET time_zone='+00:00';\n" + sql).encode(),
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=120,
    )
    if result.returncode:
        raise RuntimeError("Local database command failed: " + result.stderr.decode(errors="replace").strip())
    return result.stdout


def rows(sql):
    return [json.loads(line) for line in database(sql).decode().splitlines() if line.startswith("{")]


def save_private(path, value):
    temporary = path.with_name(path.name + ".partial")
    fd = os.open(temporary, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    os.fchmod(fd, 0o600)
    with os.fdopen(fd, "w") as output:
        json.dump(value, output, indent=2)
        output.write("\n")
    os.replace(temporary, path)


class Client:
    def __init__(self, origin):
        self.origin = origin.rstrip("/")
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        self.csrf = None

    def request(self, method, path, body=None):
        headers = {"Accept": "application/json"}
        data = None
        if method != "GET":
            if not self.csrf:
                self.csrf = self.request("GET", "/csrf")
            headers[self.csrf["headerName"]] = self.csrf["token"]
            headers["Content-Type"] = "application/json"
            data = json.dumps(body or {}).encode()
        request = urllib.request.Request(self.origin + "/api" + path, data=data, headers=headers, method=method)
        try:
            with self.opener.open(request, timeout=30) as response:
                raw = response.read()
                return json.loads(raw) if raw else None
        except urllib.error.HTTPError as error:
            raise RuntimeError(f"API {method} {path} returned {error.code}") from None

    def login(self, user):
        self.request("POST", "/auth/login", {"email": user["email"], "password": user["password"]})
        self.csrf = None

    def logout(self):
        self.request("POST", "/auth/logout")
        self.csrf = None


SNAPSHOT_QUERIES = {
    "users": "JSON_OBJECT('id',id,'name',display_name,'email',email,'created',created_at,'authVersion',auth_version,'passwordDigest',SHA2(password_hash,256))",
    "projects": "JSON_OBJECT('id',id,'name',name,'description',description,'owner',owner_id,'created',created_at,'updated',updated_at,'version',version)",
    "tasks": "JSON_OBJECT('id',id,'project',project_id,'title',title,'description',description,'status',status,'priority',priority,'assignee',assignee_id,'creator',created_by,'due',due_date,'created',created_at,'updated',updated_at,'version',version)",
    "comments": "JSON_OBJECT('id',id,'task',task_id,'author',author_id,'content',content,'created',created_at,'updated',updated_at,'version',version)",
    "project_members": "JSON_OBJECT('id',id,'project',project_id,'user',user_id,'joined',joined_at)",
}


def snapshot(previous=None):
    result = {}
    for table, expression in SNAPSHOT_QUERIES.items():
        where = ""
        if previous is not None:
            ids = [number(item["id"]) for item in previous[table]]
            if not ids:
                result[table] = []
                continue
            where = " WHERE id IN (" + ",".join(ids) + ")"
        result[table] = rows(f"SELECT {expression} FROM {table}{where} ORDER BY id;")
    return result


def backup():
    path = PRIVATE / ("task-manager-before-demo-" + datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ") + ".sql.gz")
    raw = database(dump=True)
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "wb") as output:
        output.write(gzip.compress(raw))
    return path


def seed_sql(owner, state):
    actors = {"owner": owner["id"], **{key: value["id"] for key, value in state["users"].items()}}
    members = list(actors.values())
    lines = ["START TRANSACTION;", f"SELECT id FROM users WHERE id={number(owner['id'])} FOR UPDATE;"]

    for project_index, project in enumerate(PROJECTS):
        key = project["key"]
        old = state.get("projects", {}).get(key, {})
        owner_id = actors[project["owner"]]
        predicate = "name=" + sql_text(project["name"])
        if old.get("id"):
            predicate = "(" + predicate + " OR id=" + number(old["id"]) + ")"
        predicate = "owner_id=" + number(owner_id) + " AND " + predicate
        p = "@p_" + key
        lines += [
            f"INSERT INTO projects(name,description,owner_id,created_at,updated_at) SELECT {sql_text(project['name'])},{sql_text(project['description'])},{owner_id},UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) WHERE NOT EXISTS(SELECT 1 FROM projects WHERE {predicate});",
            f"SET {p}=(SELECT id FROM projects WHERE {predicate} ORDER BY id LIMIT 1);",
            f"SELECT JSON_OBJECT('kind','project','key',{sql_text(key)},'id',{p}) FROM projects WHERE id={p} FOR UPDATE;",
        ]
        for member in members:
            lines.append(f"INSERT INTO project_members(project_id,user_id,joined_at) SELECT {p},{member},UTC_TIMESTAMP(6) WHERE NOT EXISTS(SELECT 1 FROM project_members WHERE project_id={p} AND user_id={member});")

        tasks = [(status, title, detail) for status, group in project["groups"].items() for title, detail in group]
        comment_slots = sorted(set([*range(6), next(i for i, t in enumerate(tasks) if t[0] == "IN_REVIEW"), next(i for i, t in enumerate(tasks) if t[0] == "DONE")]))
        for index, (status, title, detail) in enumerate(tasks):
            t = "@t_" + key + "_" + str(index)
            old_task = old.get("tasks", {}).get(title, {})
            task_predicate = "title=" + sql_text(title)
            if old_task.get("id"):
                task_predicate = "(" + task_predicate + " OR id=" + number(old_task["id"]) + ")"
            task_predicate = f"project_id={p} AND " + task_predicate
            priority = ["HIGH", "MEDIUM", "LOW"][index % 3]
            assignee = [*members, None][index % 6]
            creator = members[(index + project_index) % len(members)]
            offset = [-5, -2, None, 0, 2, 5, 8, 14][index % 8]
            if status == "DONE":
                offset = -7 - index % 5
            due = "NULL" if offset is None else f"DATE_ADD(UTC_DATE(), INTERVAL {offset} DAY)"
            description = detail + "\n\nKeep review notes and decisions in the discussion. Include relevant screenshots or verification results when requesting review."
            lines += [
                f"INSERT INTO tasks(project_id,title,description,status,priority,assignee_id,created_by,due_date,created_at,updated_at) SELECT {p},{sql_text(title)},{sql_text(description)},{sql_text(status)},{sql_text(priority)},{'NULL' if assignee is None else assignee},{creator},{due},UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) WHERE NOT EXISTS(SELECT 1 FROM tasks WHERE {task_predicate});",
                f"SET {t}=(SELECT id FROM tasks WHERE {task_predicate} ORDER BY id LIMIT 1);",
                f"SELECT JSON_OBJECT('kind','task','project',{sql_text(key)},'key',{sql_text(title)},'id',{t});",
            ]
            if index not in comment_slots:
                continue
            if key == "website" and index == 0:
                contents = HOMEPAGE_DISCUSSION
            elif status == "DONE":
                contents = ["The acceptance checks are complete. The result matches the agreed scope and the supporting notes are available to the team.", "Thanks for completing this. We can use the recorded outcome as a reference for the next tasks."]
            elif status == "IN_REVIEW":
                contents = ["The work is ready for review. Please check the agreed scope and record any remaining changes in this thread.", "I have checked the main acceptance criteria. Please include the final review notes before marking this complete."]
            else:
                contents = [f"The scope for “{title}” is recorded. The next step is to confirm dependencies and who will review the result.", "Please keep decisions and progress updates here so everyone can follow the remaining work."]
            for comment_index, content in enumerate(contents):
                author = members[(index + comment_index + project_index) % len(members)]
                old_comments = old_task.get("comments", {})
                comment_predicate = f"(author_id={author} AND content={sql_text(content)})"
                if str(comment_index) in old_comments:
                    comment_predicate = "(" + comment_predicate + " OR id=" + number(old_comments[str(comment_index)]) + ")"
                comment_predicate = f"task_id={t} AND " + comment_predicate
                c = "@c_" + key + "_" + str(index) + "_" + str(comment_index)
                lines += [
                    f"INSERT INTO comments(task_id,author_id,content,created_at,updated_at) SELECT {t},{author},{sql_text(content)},UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) WHERE NOT EXISTS(SELECT 1 FROM comments WHERE {comment_predicate});",
                    f"SET {c}=(SELECT id FROM comments WHERE {comment_predicate} ORDER BY id LIMIT 1);",
                    f"SELECT JSON_OBJECT('kind','comment','project',{sql_text(key)},'task',{sql_text(title)},'key',{comment_index},'id',{c});",
                ]
    lines.append("COMMIT;")
    return "\n".join(lines)


def verify(origin, state, owner_id):
    client = Client(origin)
    client.login(state["users"]["maya"])
    result = []
    try:
        for definition in PROJECTS:
            item = state["projects"][definition["key"]]
            project_id = item["id"]
            path = f"/projects/{project_id}"
            visible = client.request("GET", path)
            team = client.request("GET", path + "/members")
            if not any(m["userId"] == owner_id for m in team):
                raise RuntimeError("The main user is missing from a demo project")
            summary = client.request("GET", path + "/summary")
            expected = len(item["tasks"])
            if summary["totalTasks"] < expected:
                raise RuntimeError("Demo task count mismatch")
            columns = {}
            for status in definition["groups"]:
                page = client.request("GET", path + "/tasks?status=" + status + "&size=20")
                columns[status] = page["totalElements"]
                if not page["totalElements"]:
                    raise RuntimeError("An expected board column is empty")
            result.append({"id": project_id, "name": visible["name"], "tasks": summary["totalTasks"], "completed": summary["completedTasks"], "overdue": summary["overdueTasks"], "undated": summary["undatedTasks"], "columns": columns})
        first = state["projects"]["website"]["tasks"]["Build responsive homepage"]["id"]
        discussion = client.request("GET", f"/projects/{state['projects']['website']['id']}/tasks/{first}/comments?size=20")
        if discussion["totalElements"] < 25 or discussion["totalPages"] < 2:
            raise RuntimeError("The example discussion does not span two pages")
    finally:
        client.logout()
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--owner-id", required=True, type=int)
    parser.add_argument("--api-url", default="http://127.0.0.1:4300")
    parser.add_argument("--apply", action="store_true", help="Add the previewed dataset to the local database")
    args = parser.parse_args()
    number(args.owner_id)
    if urllib.parse.urlparse(args.api_url).hostname not in {"127.0.0.1", "localhost"}:
        parser.error("The demo API target must be local")
    matches = rows(f"SELECT JSON_OBJECT('id',id,'name',display_name,'email',email) FROM users WHERE id={args.owner_id};")
    if not matches:
        parser.error("Owner account not found")
    owner = matches[0]
    plan = {"owner": owner["name"], "ownerId": owner["id"], "people": list(PEOPLE.values()), "projects": [{"name": p["name"], "tasks": sum(len(g) for g in p["groups"].values()), "mainUserRole": "Owner" if p["owner"] == "owner" else "Member"} for p in PROJECTS]}
    if not args.apply:
        print(json.dumps(plan, indent=2))
        return

    PRIVATE.mkdir(mode=0o700, exist_ok=True)
    lock_fd = os.open(PRIVATE / "task-manager-demo-seed.lock", os.O_WRONLY | os.O_CREAT, 0o600)
    with os.fdopen(lock_fd, "w"):
        fcntl.flock(lock_fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        path = PRIVATE / f"task-manager-ui-demo-{args.owner_id}.json"
        state = json.loads(path.read_text()) if path.exists() else {"dataset": "task-manager-ui-demo-v1", "context": CONTEXT, "ownerId": args.owner_id, "users": {}, "projects": {}}
        if state.get("ownerId") != args.owner_id or state.get("context") != CONTEXT or state.get("dataset") != "task-manager-ui-demo-v1":
            raise RuntimeError("Unexpected demo state identity")
        before = snapshot()
        backup_path = backup()
        client = Client(args.api_url)
        for key, display_name in PEOPLE.items():
            email = f"demo.{key}.owner{args.owner_id}@task-manager.example"
            found = rows(f"SELECT JSON_OBJECT('id',id,'name',display_name) FROM users WHERE email={sql_text(email)};")
            if found:
                saved = state["users"].get(key)
                if not saved or saved.get("id") != found[0]["id"] or not saved.get("password"):
                    raise RuntimeError("A demo email already exists without matching private seed state; no password was changed")
            else:
                password = secrets.token_urlsafe(24)
                user = client.request("POST", "/auth/register", {"displayName": display_name, "email": email, "password": password})
                state["users"][key] = {"id": user["id"], "displayName": display_name, "email": email, "password": password}
                save_private(path, state)

        result = rows(seed_sql(owner, state))
        projects = {}
        for row in result:
            if row["kind"] == "project":
                projects[row["key"]] = {"id": row["id"], "tasks": {}}
            elif row["kind"] == "task":
                projects[row["project"]]["tasks"][row["key"]] = {"id": row["id"], "comments": {}}
            elif row["kind"] == "comment":
                projects[row["project"]]["tasks"][row["task"]]["comments"][str(row["key"])] = row["id"]
        state["projects"] = projects
        state.setdefault("backup", str(backup_path))
        state["lastBackup"] = str(backup_path)
        state["seededAt"] = datetime.now(timezone.utc).isoformat()
        save_private(path, state)
        if snapshot(before) != before:
            raise RuntimeError("An existing record changed during the run. The private backup is available for review")
        checks = verify(args.api_url, state, args.owner_id)
        after = snapshot()
        inserted = {table: len(after[table]) - len(before[table]) for table in before}
        print(json.dumps({"inserted": inserted, "existingRecordsPreserved": True, "projects": checks, "privateState": str(path), "backup": state["backup"], "runBackup": str(backup_path)}, indent=2))


if __name__ == "__main__":
    try:
        main()
    except (RuntimeError, ValueError, OSError, subprocess.TimeoutExpired) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
