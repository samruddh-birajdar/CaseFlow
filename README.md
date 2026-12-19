# CaseFlow

[Interactive Angular preview](https://caseflow-sb24.vercel.app)

Open CF-1086, add an investigation note and send it for review. Reopen it with a resolution note. The API rejects attempts to skip review.

Search by reference, filter by status and export the filtered references, amounts and statuses as CSV.

## Full stack

Run docker build -t desk . and docker run --rm -p 8080:8080 desk. Open http://localhost:8080. The image builds Angular 20 and packages it with Spring Boot using Java 21. Run mvn test for JUnit tests.

GET /api returns a session snapshot. POST /api accepts a command and returns the updated list. The controller serializes changes within each session. Retrying creation with the same reference and payload returns the existing state. Conflicting references return HTTP 409.

## Demo boundaries

Synthetic data only. Spring keeps at most 200 entries per session in memory for 20 idle minutes. The Vercel preview simulates the workflow in browser session storage. Use whole INR amounts. There is no persistent database, identity verification or real payment processing.
