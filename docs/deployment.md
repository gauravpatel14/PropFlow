# Deploy PropFlow

The container build packages AngularJS and Spring Boot together. Docker Compose starts the app and a separate MySQL 8.4 database. MySQL data persists in a named volume.

## Start the stack

Install Docker with the Compose plugin. From the project root, copy the configuration template.

```sh
cp .env.example .env
```

Fill in the database and MySQL root passwords, JWT secret, and first administrator details in `.env`. Use different random values for both database passwords and the JWT secret. Run `openssl rand -hex 32` separately for each value. The administrator password requires at least 8 characters and supports up to 72 UTF-8 bytes. Keep `.env` private.

```sh
docker compose up -d --build
docker compose ps
docker compose logs -f app
```

When Spring Boot reports that it has started, open [PropFlow](http://localhost:8080), select **Open CRM**, and sign in with the first administrator details you configured. If another app uses 8080, set `CRM_HTTP_PORT=8081` in `.env`. After the first administrator is verified, clear both `CRM_ADMIN_*` values in `.env` and run `docker compose up -d` to recreate the app container with the updated configuration.

Use `docker compose down` to stop the stack. The database remains in its named volume. MySQL uses its initialization variables on an empty volume. To rotate a database password on an existing volume, update the MySQL account and the deployment configuration together.

## Deploy to a server

Copy the source to a Docker-enabled host, configure secrets on that host, and start the stack. The app listens on host loopback and MySQL stays on the Compose network. For an HTTPS deployment, place a host reverse proxy in front of the app. For example, a host-installed Caddy can use the following configuration with a real DNS name pointed to the host.

```caddyfile
crm.example.com {
    reverse_proxy 127.0.0.1:8080
}
```

Set a proxy-level sign-in rate limit appropriate for your environment and preserve the client address through the trusted proxy. The PRD uses AngularJS 1.8.3, and the project audit identified unresolved advisories for that package. Keep this deployment private until the frontend dependency is remediated.

## Back up and verify

```sh
docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump --single-transaction -uroot real_estate_crm' > propflow.sql
```

Test the backup by restoring it into a separate, empty database. Validate sign-in and the CRM workflows against that database before release. The repository includes a smoke test for disposable environments and a Postman collection for manual checks.
