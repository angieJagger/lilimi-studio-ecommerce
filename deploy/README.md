# Docker setup and AWS deployment

Lilimi Studio runs as four Docker Compose services:

- `postgres` — PostgreSQL database;
- `backend` — Spring Boot REST API;
- `frontend` — Angular SSR application;
- `gateway` — Caddy reverse proxy and HTTPS termination.

The live demonstration is available at [lilimistudio.com](https://lilimistudio.com).

The application supports physical and digital products, order processing,
Stripe test payments, transactional emails, digital file delivery,
project inquiries and administrator notifications.

The public deployment operates in demonstration mode.
Orders are intended for testing and are not fulfilled commercially.

Use fictional customer information and Stripe test payment details.

## Run the complete stack locally

Run commands from the repository root with Docker Desktop running in Linux container mode. Keep the deployment override under its example filename for local development.

For first-time setup:

```powershell
if (-not (Test-Path -LiteralPath .env)) {
    Copy-Item .env.example .env
}
```

Replace the database password placeholder in `.env`. If the file already exists, keep it rather than overwriting it.

Start the application:

```powershell
docker compose up -d --build --wait
```

Open [localhost:8088/en](http://localhost:8088/en).

The gateway forwards `/api` requests to Spring Boot and other requests to Angular SSR. The backend and database do not have published host ports in this stack.

Node.js and Java are provided by the build containers and are not required on the host for this setup.

### Check or stop the stack

```powershell
docker compose ps
docker compose logs --tail 100 backend frontend gateway
docker compose down
```

`docker compose down` preserves the database volume. Adding `--volumes` deletes the stack's persistent volumes, including database data.

Changing `DB_PASSWORD` in `.env` does not change the password of an already initialized PostgreSQL database.

## Backend development services

The Compose configuration in `backend` provides infrastructure
for development with locally running Spring Boot and Angular applications.

| Service | Purpose | Local address |
| --- | --- | --- |
| PostgreSQL | Application database | `127.0.0.1:15432` |
| Mailpit SMTP | Local email capture | `127.0.0.1:1025` |
| Mailpit UI | Email preview | `http://localhost:8025` |

Run the following command from the `backend` directory:

```powershell
docker compose up -d --wait
```

The development services and the complete application stack use
separate PostgreSQL volumes. Data is isolated between environments.

Mailpit allows developers to inspect outgoing emails locally
without delivering them to external recipients when the application
is configured to use its SMTP server.

See the [project README](../README.md) for additional development
instructions.

## Verify before deployment

Frontend, from the repository root:

```powershell
npm test -- --watch=false
npm run build
```

Backend, from `backend`, with Docker running:

```powershell
.\mvnw.cmd verify
```

Backend integration tests use a separate PostgreSQL container.

The backend Docker build skips tests because integration tests require a Docker daemon. A successful image build does not replace running the test suite.

## AWS Lightsail deployment

The demo runs in `/home/ubuntu/lilimi` on Lightsail. Caddy terminates HTTPS
for `lilimistudio.com` and stores certificates in Docker volumes. Only the
gateway publishes application ports. The other services use the internal
Compose network.

For an existing installation, see [Deploy a verified release](#deploy-a-verified-release).
For a failed deployment, start with [Deployment recovery](RECOVERY.md).

### First installation

The [deployment workflow](../.github/workflows/deploy.yml) expects a running
stack because it backs up the current database and media before each update.
Bootstrap a new server once using the following steps.

1. Install Docker with Compose support for `!reset`. Configure DNS for the
   domain, allow inbound HTTP and HTTPS on ports 80 and 443, and confirm
   the server can pull both application images from GHCR.
2. Create the application directory and copy the following files from the
   selected release, preserving the directory structure. Application source
   code is unnecessary on the server.

   | Repository file | Server path relative to the application directory |
   | --- | --- |
   | [compose.yaml](../compose.yaml) | `compose.yaml` |
   | [Compose override template](../compose.override.example.yaml) | `compose.override.yaml` |
   | [Environment template](../.env.example) | `.env` |
   | [Caddyfile](Caddyfile) | `deploy/Caddyfile` |
   | [Gateway error page](errors/503.html) | `deploy/errors/503.html` |

3. Restrict access to the server configuration. Complete the settings below
   before starting the stack. On an existing server, compare and merge changes
   into the current files. Preserve credentials, volume names and image tags.

   ```bash
   cd /home/ubuntu/lilimi
   chmod 600 .env compose.override.yaml
   ```

4. Validate the configuration, check both image tags and start the services.
   Run these commands on the new server, stopping at the first failure.

   ```bash
   sudo docker compose config --quiet
   sudo docker compose config --images
   sudo docker compose pull
   sudo docker compose up -d --no-build --wait --wait-timeout 180
   sudo docker compose ps
   ```

5. Complete the [post-deployment checks](#post-deployment-checks) and
   [provision an administrator](#administrator-accounts) if needed.

### Server configuration

The root environment template defaults to local HTTP. For the HTTPS demo,
set the following values in the server's `.env` and replace all placeholders.

```dotenv
APP_HOSTS=lilimistudio.com,localhost,127.0.0.1
SITE_ADDRESS=lilimistudio.com
HTTP_BIND=0.0.0.0
HTTP_PORT=80
HTTPS_PORT=443
LILIMI_PUBLIC_BASE_URL=https://lilimistudio.com
SESSION_COOKIE_SECURE=true
TURNSTILE_ALLOWED_HOSTNAMES=lilimistudio.com
```

The example override forces secure session cookies for HTTPS. The base
Compose file reads `SESSION_COOKIE_SECURE` for local deployments.

| Setting | Required action |
| --- | --- |
| `IMAGE_TAG` | For the first start, use `sha-<full commit SHA>` from a successful CI push to `main` with both images published. |
| `DB_PASSWORD` | Replace the example password before initializing PostgreSQL. |
| Shop and sender | Set `LILIMI_SHOP_NAME`, `LILIMI_SHOP_CONTACT_EMAIL` and a plain email address in `LILIMI_MAIL_FROM`. Keep `LILIMI_SHOP_DEMO=true` for the demo. |
| Administrator MFA | Set `LILIMI_SECURITY_MFA_ENCRYPTION_KEY` to a Base64-encoded random 32-byte key. Preserve the matching key when restoring data. See [Login security](LOGIN_SECURITY.md) and [MFA recovery](RECOVERY.md#mfa-encryption-key-recovery). |
| SMTP | The example override requires `SMTP_HOST`, `SMTP_USERNAME` and `SMTP_PASSWORD`. It uses authenticated STARTTLS with `SMTP_PORT` defaulting to 587. |
| Customer emails | Enable the required order, purchase document, digital download and inquiry confirmation switches individually. Verify delivery to a controlled mailbox. |
| Administrator notifications | Enable the worker and each required channel. Configure the email recipient or Telegram credentials for the selected channels. |
| Stripe | Set `STRIPE_ENABLED=true` only with a sandbox API key and the matching webhook signing secret. The demo banner setting does not enable live payments. |
| Turnstile | Configure the widget for the deployed hostname, set the site and secret keys, then enable verification. |

Keep secrets out of Git, logs and build contexts. Use `config --quiet`
for validation. Full Compose output can include resolved credentials.

### Deploy a verified release

Configure the GitHub Actions secrets `LIGHTSAIL_HOST`, `LIGHTSAIL_USER`,
`LIGHTSAIL_SSH_KEY` and `LIGHTSAIL_KNOWN_HOSTS`. The deployment account
needs access to the application directory and non-interactive permission
to run the Docker commands in the workflow.

1. Find the successful [CI](../.github/workflows/ci.yml) push run on
   `main` for the intended release. Confirm both image publication steps
   succeeded. Copy the full 40-character commit SHA from that run.
2. Run **Deploy to Lightsail** from `main`. Enter the SHA in `commit_sha`
   without the `sha-` prefix.
3. Wait for the workflow to finish before checking the running versions.

The workflow checks CI, acquires the server deployment lock and pulls both
SHA-tagged images. It stops the backend briefly to back up PostgreSQL and
media, then restarts it and saves a copy of `.env`. It recreates the backend
first, waits for health, then recreates the frontend. Flyway applies pending
migrations during backend startup.

After verifying both image references, the workflow restarts Caddy and
checks public pages, API access controls and CSRF protection. It records
`IMAGE_TAG` in `.env` only after those checks pass.

**Server configuration changes require a separate rollout.** The workflow
does not copy Compose files, Caddy configuration or static error pages.
Review those changes before deployment. Restarting a container does not
apply new volume mounts. For another installation, also review the workflow's
fixed server path, GHCR image names and smoke-test domain.

### Post-deployment checks

On Lightsail, verify the running images and service health.

```bash
cd /home/ubuntu/lilimi
sudo docker compose ps
sudo docker compose logs --since 5m backend | grep -Ei 'ERROR|Exception|Started LilimiBackendApplication'
```

Both application images should use the selected SHA. Check that PostgreSQL,
the backend and frontend are healthy and the gateway is running.

For changes affecting customer or administrator workflows, check the
relevant paths in both languages. Use fictional customer data, controlled
email addresses and Stripe test credentials.

- Product configuration, cart persistence and checkout
- Order confirmation, purchase documents and digital downloads
- Administrator login, MFA, order details and status updates
- Project inquiry submission, confirmation and administrator notifications

### Recovery

A failed deployment can leave different image versions running. Inspect
the containers before relying on `IMAGE_TAG`. Reverting application images
does not reverse database migrations. Check schema compatibility before
selecting an earlier release.

See [Deployment recovery](RECOVERY.md) for backup retention, off-host
copies, restore checks and recovery procedures.

## Administrator accounts

Administrator accounts are provisioned through the dedicated `provision-admin` profile. There is no public administrator registration endpoint.

For interactive provisioning on the server:

```bash
sudo docker compose run --rm --no-deps --entrypoint java backend -jar app.jar --spring.profiles.active=provision-admin
```

The command prompts for account details. Existing accounts remain in the persistent database and do not need to be recreated after deployment.
