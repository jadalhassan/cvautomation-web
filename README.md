# cvautomation-web

Spring Boot web application for the CV Automation user-facing portal.

## What This Project Does

- Provides the admin and client web UI.
- Displays candidates/CVs stored in the shared file-based H2 database.
- Supports candidate search and filtering by track or matched keyword.
- Supports candidate detail, save, purchase, and CV download flows already present in the original app.
- Handles client registration, login, email verification, password reset, and admin client management.
- Exposes the existing candidate API endpoints and Swagger UI.

## What This Project Does Not Do

- Does not read email inboxes.
- Does not poll or schedule mailbox processing.
- Does not download email attachments.
- Does not extract ZIP files from email.
- Does not parse incoming CV attachments.
- Does not run background worker logic.

Email processing is handled by the separate `cvautomation-email-worker` repository. The database is the only integration point.

## Shared Database

Both apps connect to the same persistent H2 database file at `../data/cv_system_runtime`. Schema migrations are owned by `cvautomation-email-worker` through Flyway. This web app uses:

```properties
spring.jpa.hibernate.ddl-auto=validate
spring.flyway.enabled=false
```

Start the worker once before the web app on a fresh database so Flyway creates the schema.

## Local Configuration

Copy `application-local.example.properties` to `application-local.properties` and adjust values:

```properties
server.port=8080
app.base-url=http://localhost:8080
spring.datasource.url=jdbc:h2:file:../data/cv_system_runtime;MODE=PostgreSQL;AUTO_SERVER=TRUE
spring.datasource.username=sa
spring.datasource.password=
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console
```

`application-local.properties` is ignored by Git because it can contain local paths, account names, OAuth app ids, or mail passwords.

Optional SMTP/Graph values are only needed for UI-triggered password reset or email verification emails. For Microsoft Graph device-code sign-in, set:

```properties
app.mail.provider=graph
app.mail.username=your-mailbox@example.com
app.mail.graph.client-id=your-public-client-app-id
app.mail.graph.tenant=consumers
app.mail.graph.scopes=https://graph.microsoft.com/Mail.Send,offline_access
```

For SMTP, set:

```properties
app.mail.provider=smtp
app.mail.smtp-host=smtp.example.com
app.mail.smtp-port=587
app.mail.username=your-mailbox@example.com
app.mail.password=your-provider-password-or-app-password
```

## Database

No separate database server is required. H2 stores data in `../data/cv_system_runtime.*` relative to each project folder. Run the worker once first on a fresh database so Flyway creates the schema.

## H2 Console

When the web app is running locally, open:

```text
http://localhost:8080/h2-console
```

Use these connection values:

```text
JDBC URL: jdbc:h2:file:../data/cv_system_runtime;MODE=PostgreSQL;AUTO_SERVER=TRUE
User Name: sa
Password:
```

## Build

```bash
mvn clean install
```

Run the test suite with:

```bash
mvn test
```

## Run

```bash
mvn spring-boot:run
```

The web app runs on `http://localhost:8080` by default.

Use JDK 17. If your IDE defaults to a newer JDK, set the project SDK and run configuration JRE to Java 17.

## Main Pages And Endpoints

- `/login`
- `/resend-verification`
- `/admin/users`
- `/admin/candidates`
- `/admin/purchases`
- `/admin/password-resets`
- `/register`
- `/{username}/candidates`
- `/{username}/candidates/{candidateId}`
- `/api/v1/keywords/search`
- `/api/v1/tracks/{track}/candidates`
- `/api/v1/candidates/{candidateId}`
- `/api/v1/candidates/{candidateId}/cv`
- `/actuator/health`
- `/swagger-ui.html`
- `/h2-console`

## Production Readiness

The web app renders safe Thymeleaf error pages for common browser errors, including 400, 401, 403, 404, 405, 429, 500, 503, and a generic fallback. API controller errors return JSON and do not expose stack traces, database paths, tokens, or exception details.

Spring Boot Actuator is enabled only for `/actuator/health`. Details are hidden, but the endpoint includes the standard database health contributor internally, so uptime monitors can detect shared H2 connectivity or lock problems before users hit portal errors.

The portal includes `favicon.ico` and `robots.txt`. The robots policy is conservative: admin, API, H2, Swagger, and private client paths are disallowed from indexing.

Clients can request a new verification email at `/resend-verification`. The public response is intentionally generic so the flow does not reveal whether an email address belongs to an account. The action is CSRF-protected and rate-limited.

Rate limiting is currently in-memory and single-instance. API limits and verification resend limits reset on application restart and are not shared across multiple web app instances. Before horizontal scaling, replace the `RateLimiter` implementations with a distributed option such as Redis-backed Bucket4j or another shared token-bucket implementation.

## Troubleshooting

- If startup fails with schema validation errors, run `cvautomation-email-worker` first so Flyway applies migrations.
- If the database connection fails, verify both apps point to the same H2 file path in `application-local.properties`.
- If `/actuator/health` is not `UP`, check whether the shared H2 file is locked by another process or whether the configured path differs from the worker.
- If password reset or verification emails do not send, configure the optional SMTP or Graph variables.

## Notes

The original project did not include full job-track or keyword-set CRUD screens. This split preserves existing candidate search/filtering by track and matched keyword without adding new UI workflows.

This web project intentionally does not include email inbox polling, attachment parsing, Flyway migrations, or worker scheduling. Those remain responsibilities of the separate `cvautomation-email-worker` project.
