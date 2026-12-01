# PropFlow CRM

PropFlow is a staff CRM for real estate enquiries, customer records, follow-ups, properties and site visits. It uses AngularJS 1.8.3, Java 21, Spring Boot, Spring JDBC and MySQL. Spring Boot serves the AngularJS files from the same origin as the REST API.

## Live demo

Open the [PropFlow frontend](https://propflow-azure-two.vercel.app/), select **Open CRM**, and sign in with the test administrator account.

| Email | Password |
| --- | --- |
| `admin34@gmail.com` | `Gvp@kgp2156` |

To try the main workflow, create a sample customer, add a lead for that customer, and update the lead status. Use fictional data in this shared demo.

## Run locally

Install Java 21 or later, Maven, Node.js with npm, and MySQL 8.4 or later. Create a dedicated database and application user in MySQL:

```sql
CREATE DATABASE real_estate_crm CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'propflow'@'localhost' IDENTIFIED BY '<database password>';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, INDEX, REFERENCES ON real_estate_crm.* TO 'propflow'@'localhost';
```

From the repository root:

```sh
cd frontend
npm ci
npm run vendor
cd ../backend
export CRM_DB_PASSWORD='<database password>'
export CRM_JWT_SECRET="$(openssl rand -hex 32)"
export CRM_ADMIN_EMAIL='admin@example.com'
export CRM_ADMIN_PASSWORD='<initial password of at least 8 characters>'
mvn spring-boot:run
```

Open [PropFlow](http://localhost:8080). Choose **Open CRM** on the landing page to sign in or resume your session. The first startup creates the schema, default lead statuses and initial administrator. After initialization, remove the bootstrap credentials from the environment. Keep the JWT secret stable and outside version control. Change the DB connection using `CRM_DB_URL` and `CRM_DB_USER` if needed.

Create a sales manager in **User management** first. Create a sales agent and choose that manager in the agent's form. Create a customer, create a lead linked to that customer and manually assign it to the agent. Agents can then schedule work and record calls, visits and status changes. Managers have read access for their team.

## Implementation

| Part | Files |
|---|---|
| UI and API wiring | `frontend/index.html`, `frontend/app`, `frontend/assets` |
| Login, sessions and staff access | `AuthService`, `SecurityConfig`, `LoginLimit` |
| CRM workflows and reassignment | `RecordService`, `CrmController` |
| Scoped queries, dashboards and reports | `CrmDao`, `ReadService` |
| Reminder generation | `Reminders` |
| MySQL schema and default statuses | `backend/src/main/resources/schema.sql`, `data.sql` |

See [database design](docs/database.md), [system design and project planning](docs/system-design.md), [test cases](docs/test-cases.md), and the [Postman collection](docs/PropFlow.postman_collection.json).

## Verification

Run `mvn test` in `backend` for the JUnit validation tests. To run the end-to-end API smoke test, start the app on a disposable database, set `CRM_SMOKE_URL` to the app origin and export the bootstrap administrator credentials. From the repository root run `node scripts/smoke-test.mjs`. The script creates a new set of staff and business records each time.

## Deployment and recovery

Build the frontend vendor assets before running `mvn clean package` in `backend`. Deploy the resulting jar using `java -jar target/propflow-1.0.0.jar`. Set production secrets through the deployment environment and terminate HTTPS at the reverse proxy. The app serves its UI and API on one origin. The included sign-in limiter is per application instance and uses the peer IP. Set an edge rate limit when the proxy handles client IPs or multiple instances.

Back up MySQL using `mysqldump --single-transaction -u <backup-user> -p real_estate_crm > propflow.sql`. Restore into an empty database using `mysql -u <restore-user> -p real_estate_crm < propflow.sql`. Test restores in a separate database and revoke existing sessions before reopening a restored production database. Schedule backups and store them according to the deployment's retention policy.

## Docker deployment

Docker Compose builds the frontend and backend and starts both the app and a persistent MySQL instance. See the [deployment guide](docs/deployment.md) for environment setup, HTTPS, and backup verification.
