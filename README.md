# Lilimi Studio

[![License](https://img.shields.io/badge/license-Proprietary-6B487F)](LICENSE)

A full-stack application combining a digital embroidery shop, embroidered products and custom service inquiries.

I am building Lilimi Studio for my own planned business. I design the interface and develop the Angular frontend, Spring Boot backend, database, tests and deployment infrastructure.

[Live demo](https://lilimistudio.com) · [Technical guide](docs/PROJECT_GUIDE.md) · [Recovery procedures](deploy/RECOVERY.md)

![Lilimi Studio homepage](docs/screenshots/home-desktop.png)

> Demo application under active development. Stripe sandbox payments and digital ZIP delivery are available on the public demo. No real money is charged. Physical order fulfilment and refunds are not automated. Use Stripe test payment details and an email address you control.

## Main features

- Responsive Polish and English studio website with service pages and project inquiry forms.
- API-backed catalogue, garment configuration and a persistent cart supporting digital and physical products.
- Server-priced checkout with saved order snapshots and protection against duplicate submissions.
- Customer accounts with email verification, password recovery, saved profiles and order history.
- Stripe sandbox integration with hosted Checkout, payment resumption, verified webhooks and cancellation handling.
- Administrator tools for orders, inquiries, product translations, visibility and prices; garment variants can be filtered by fit, embroidery pattern and option, then edited in a size-by-colour matrix.
- Product image galleries with uploads, replacement, primary image selection and persistent filesystem storage.
- Private, versioned digital ZIP packages; each purchased digital item retains its assigned package version.
- Downloads after confirmed payment, from the payment result page, customer order details or an emailed link without signing in.
- Download links expire after seven days. Resend requests use CSRF protection, per-source rate limits and a per-order cooldown; earlier links keep their original expiry dates.
- Order and inquiry work queues with filters, search, archive views, per-administrator read tracking and URL-preserved navigation.
- Private project inquiry attachments for logos, artwork and visual references, with file validation and administrator-only downloads.
- Cloudflare Turnstile protection for registration, project inquiries, checkout and repeated login attempts, with server-side token, hostname and action validation.
- Mandatory administrator MFA with authenticator codes, encrypted TOTP secrets, hashed single-use recovery codes and account-level rate limiting.
- PostgreSQL-backed HTTP sessions shared between backend instances.
- Shared stock for base garments, independent of the selected embroidery size or placement.
- Optional administrator notifications for new project inquiries and confirmed payments through Telegram and email. Both channels have been verified locally; production configuration is pending.

## Technology

| Area | Stack |
| --- | --- |
| Frontend | Angular 22, TypeScript, signals, RxJS, SCSS, Transloco, SSR |
| Backend | Java 25, Spring Boot 4, Spring Security, Spring Data JPA |
| Database | PostgreSQL 17, Flyway |
| Testing | Vitest, Angular TestBed, JUnit, MockMvc, Testcontainers |
| Delivery | GitHub Actions, Docker Compose, GHCR, AWS Lightsail, Caddy |

## Selected engineering decisions

- **The server owns pricing.** Orders retain snapshots of purchased products, configurations and prices.
- **Retries must not duplicate operations.** Order submission and Stripe session creation use idempotency keys.
- **Payment confirmation comes from verified webhooks.** Browser redirects cannot mark an order as paid; webhook deduplication and payment updates share a transaction.
- **Email delivery can be retried.** Payment confirmation and the download-email queue entry commit together. Workers process persisted queue entries with bounded retries. SMTP delivery is not atomic with the database commit, so a failure can result in a duplicate email.
- **Download access is checked on every request.** Session ownership or an expiring token is required, together with confirmed payment, a non-cancelled order and an item belonging to that order. Raw download tokens are not stored in the token table.
- **A product update does not replace a purchased file.** Downloads use the package version pinned to the order item, rather than the latest upload.
- **Tests use PostgreSQL.** Integration tests exercise migrations, constraints and concurrency against Testcontainers databases.
- **Deployments use verified commits.** CI runs tests, dependency audits and image scans before publishing images tagged with the full commit SHA.
- **A password alone does not grant administrator access.** Protected APIs require an MFA-verified session. Successful verification rotates the session ID, and database updates prevent reuse of accepted TOTP and recovery codes.
- **HTTP sessions survive instance changes.** Spring Session JDBC stores sessions in PostgreSQL. Session sharing and guest order access have been manually verified across two local backend instances; production currently uses a single backend instance.
- **CI packages the tested backend artifact.** The backend image uses the JAR produced by the successful verification job, avoiding a second Maven build and dependency download inside Docker. Image scanning remains required before publication.
- **Administrator notifications use a transactional outbox.** Queue entries commit with the business event. Telegram and email have independent delivery states, bounded retries and expiring worker leases. A unique constraint prevents duplicate queue entries; external delivery can still be repeated if sending succeeds but recording success fails.

## Purchase documents

Verified payments queue a purchase confirmation PDF for physical, digital and
mixed orders. An opt-in worker sends the attachment, retains the rendered copy
and retries delivery failures. Seller details and footer text are configurable.
Sandbox documents carry a test-mode label.
[Configuration and delivery checks](docs/PROJECT_GUIDE.md#purchase-confirmation-pdf)

## Digital purchase flow

1. Checkout calculates prices on the server and snapshots the purchased items and digital package versions.
2. The buyer completes a Stripe sandbox Checkout session.
3. A verified webhook confirms payment and queues the download email in the same database transaction.
4. A worker issues a seven-day token and sends a Polish or English email through the configured SMTP provider.
5. The email link opens a download page that works without the original checkout session. The browser passes the token to the API in a header.

A resend form accepts the order reference and checkout email, returning the same acknowledgement whether or not the details match. The default cooldown is five minutes per order, with five requests per source address per 15 minutes. Existing links remain valid until their original expiry.

## Run locally

Prerequisites: Node.js 24, npm, JDK 25 and Docker with Linux containers.

For development, run Angular and Spring Boot separately with PostgreSQL and Mailpit. The technical guide includes first-time configuration, startup commands and local Stripe testing:

[Local development setup](docs/PROJECT_GUIDE.md#run-locally) · [Full Docker Compose stack](deploy/README.md#run-the-complete-stack-locally)

### Local API documentation

Start the backend with the `local` Spring profile, then open
[Swagger UI](http://localhost:8080/swagger-ui.html). The OpenAPI JSON is available
at [localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs).

To try the API without signing in, run `GET /api/products`. For an example
that requires order access, see the endpoints for listing downloadable files
and downloading a ZIP from a paid order.

Swagger UI and the OpenAPI endpoints are disabled by default and enabled
in the local configuration.

## Verification

Frontend, from the repository root:

```powershell
npm test -- --watch=false
npm run build
npm audit --audit-level=high
```

Backend, from `backend`, with Docker running:

```powershell
.\mvnw.cmd verify
```

## Design and implementation

The project covers both interface design and implementation. README screenshots are captured from the deployed application; the initial Figma designs and user flows may reflect earlier development stages.

[Mobile homepage](docs/screenshots/home-mobile.png) · [Product configurator](docs/screenshots/configurator-desktop.png) · [Cart](docs/screenshots/cart-desktop.png)

- [Code tour](docs/PROJECT_GUIDE.md#code-tour)
- [Architecture](docs/PROJECT_GUIDE.md#architecture)
- [API](docs/PROJECT_GUIDE.md#api)
- [Deployment overview](docs/PROJECT_GUIDE.md#deployment) · [Lightsail setup](deploy/README.md#first-installation) · [Deploy a verified release](deploy/README.md#deploy-a-verified-release)

## Next steps

- Configure and verify administrator notifications in production.
- Prepare store terms, service agreements, privacy information and data retention procedures.
- Finalize sales documentation, refund handling and operational requirements before enabling live payments.
- Improve technical SEO, configure Google Search Console and address measured performance issues, including the initial bundle budget warning.
- Update Figma designs and project documentation to match the deployed application.
- Extend local multi-instance testing to load balancing and concurrent workloads before adding cloud infrastructure.

[Detailed features and implementation notes](docs/PROJECT_GUIDE.md)

## License

Copyright © 2026 Angelika Pawluk. All rights reserved.

Lilimi Studio is proprietary software made publicly available for portfolio presentation, recruitment and technical evaluation. You may download and run the application locally for personal, non-commercial technical evaluation.

Commercial use, redistribution, modification and reuse in other projects require prior written permission, subject to applicable law and the GitHub Terms of Service. Third-party components remain subject to their own licenses.

For licensing inquiries, contact [contact@lilimistudio.com](mailto:contact@lilimistudio.com).

See [LICENSE](LICENSE) for details.
