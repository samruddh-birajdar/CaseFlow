# CaseFlow

[Spring Boot + Angular](https://caseflow-sb24.onrender.com) · [Live application](https://caseflow-sb24.vercel.app)

![Case board with maker and checker workflow stages](docs/workspace.png)

## Financial dispute review with maker-checker controls

Create a dispute as Maker, add an investigation note and submit it for review. Choose Checker, reopen the case and enter a decision. The history shows each recorded actor and action. The public sandbox lets one visitor try both simulated identities with synthetic data only.

## Authorization

* POST /token accepts JSON containing user (maker or checker) and password. It returns a signed bearer token with a 15-minute expiry. Signing keys rotate on process restart.
* Spring Security requires a bearer token for /api. Server rules restrict creation and review to the maker and resolution to a different checker. A role violation returns 403. A skipped or repeated transition returns 409.
* POST /api accepts {"id":"CF-1200","title":"Refund","amount":125,"action":"create"}. Subsequent commands use action Review or Resolved and a nonblank note. GET /api/CF-1200/history returns the append-only application audit trail. The database administrator can still change records.
* In private mode, set DEMO_ENABLED=false plus distinct bcrypt hashes in MAKER_HASH and CHECKER_HASH. The two configured users share a persistent workspace. Use separate passwords. Demo mode explicitly skips password checks and allocates one workspace per browser session. Do not expose private credentials in a public sandbox.

## SLA recovery

New cases enqueue a database task in the same transaction as creation. Quartz polls every 30 seconds. Workers lock due rows, skip closed cases and commit escalation and audit together. Failures retry after 30, 60 and 120 seconds. The fourth failure marks a terminal task for manual inspection. Pending rows survive restarts when using PostgreSQL. SLA_HOURS defaults to 24. Sample fixtures do not enqueue jobs.

## Run and verify

Java 21, Spring Boot, Hibernate, Angular 20. The Docker image serves the UI and API on one origin. Run these commands from the repository root.

```sh
docker build -t caseflow .
docker run --rm -p 127.0.0.1:8082:8080 caseflow
# In a second shell
mvn test
mvn -Dtest=DeskTest,PostgresIT test
k6 run load.js
```

The public Render instance and default Docker image use embedded H2, reset on restart and support at most 200 records per workspace. Vercel serves Angular and forwards API requests to this Render service through same-origin rewrites. Allow about a minute for the first request after inactivity. Startup shows read-only examples while the server wakes. Use the explicit local demo link to work in this tab without sending records to the API. Local changes are separate from the server. Use only synthetic data. For PostgreSQL set DB_URL (JDBC), DB_USER and DB_PASSWORD, or use the local Compose file below. Integration tests require Docker. k6 targets the local sandbox only.

```sh
export DB_PASSWORD="$(openssl rand -hex 24)"
docker compose up --build
```

Keep the same password when reusing the database volume. For production, replace schema auto-update with versioned migrations and add operational controls before using customer data.

## Local test run

See [k6 output](benchmarks/k6.txt). Ten virtual users against a loopback Spring Boot server with PostgreSQL 15. Synthetic, short functional load test. No external dependencies in the request path beyond PostgreSQL. These numbers do not predict hosted capacity.

## Vercel deployment

Deploy the web directory using web/vercel.json. It includes the build command and routing rules. If deploying the compiled dist/desk/browser directory directly, copy only the rewrites and headers into its vercel.json. Keep the Render destination fixed to your own service.
