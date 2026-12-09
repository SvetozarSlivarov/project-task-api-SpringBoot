# Task Manager web

Angular 22.3, TypeScript 6, Angular Material/CDK, standalone components, Reactive Forms, signals, and RxJS. The interface is English. Node 24 LTS is the supported development runtime. Dependency versions are locked in package-lock.json.

## Development

Start the API on 127.0.0.1:8080 with the local Spring profile so HTTP cookies work. From this directory:

```bash
npm ci
npm start
```

Open http://127.0.0.1:4200. The development proxy forwards /api to 127.0.0.1:8080. For the existing cluster, run in a separate terminal:

```bash
kubectl --context task-manager -n task-manager port-forward svc/task-manager-api 8080:8080
```

Keep browser requests on the web origin so cookies and CSRF work. No JWT, Vault token, database password, or unseal key belongs in frontend configuration. HttpOnly cookies are browser-managed; current profile and masked CSRF tokens stay in memory.

## Checks

```bash
npm run lint
npm test
npm run build
```

The production bundle is dist/task-manager-web/browser. Route components load lazily. Critical CSS inlining is disabled because its generated inline onload handler conflicts with the web server's Content Security Policy.

For browser tests, from the repository root:

```bash
docker compose -f compose.e2e.yaml up --build --detach --wait --wait-timeout 240
cd frontend
npx playwright install chromium
npm run e2e
```

The fixture uses port 14200, a separate Compose project, test-only credentials, and a MySQL tmpfs. It never uses the development database or Vault. Stop it from the repository root with docker compose -f compose.e2e.yaml down. Do not point the complete workflow suite at a shared production environment: it creates accounts/projects and exercises deletion.

E2E_BASE_URL changes the browser-test origin. Reports and screenshots go to playwright-report/ and test-results/. CI installs Chromium, builds the real API/web images, runs the workflows, and uploads failure reports.

## Production container and local Kubernetes

The frontend Dockerfile builds the Angular bundle and serves it with Nginx as UID 101. The root filesystem can be read-only; /tmp must be writable. The web server proxies /api to task-manager-api:8080 and returns index.html for client routes. It preserves cookies, CSRF and If-Match, and returns API errors unchanged.

The Deployment and Service live under ../k8s/web and use namespace task-manager. After building/loading the pinned images and applying ../deploy/local, open the deployed application with:

```bash
kubectl --context task-manager -n task-manager port-forward svc/task-manager-web 4300:8080
```

See [the frontend guide](../docs/FRONTEND.md) for behavior, architecture, release verification, and deployment instructions.
