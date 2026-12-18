# KonselyaVisa — Bloc 1 foundations

## CI

Chaque pull request (et push sur `main` / `master`) lance GitHub Actions **verify** (`mvn verify`, dont `OpenApiContractIT`) et **supply-chain** (SBOM CycloneDX `target/bom.json`, Trivy fs + image API, échec sur vulnérabilités **CRITICAL** non corrigées). Un échec doit bloquer le merge — *Settings → Branches → Require status checks → `verify` et `supply-chain`*.

En local, depuis `backend/konselyavisa-api` (Docker requis pour les IT) :

```
./mvnw verify
```

Windows : `mvnw.cmd verify`.

OpenAPI : `http://localhost:18083/v3/api-docs` (aussi via nginx `http://localhost:18080/v3/api-docs`) et Swagger UI `http://localhost:18083/swagger-ui.html` (spec uniquement ; les appels métier restent authentifiés). Pour étendre le contrat, ajoutez l’opération dans le JSON **et** dans le contrôleur.

Le collecteur OTel n’exporte plus en debug : traces → Tempo, métriques OTLP → Prometheus (`:8889`) ; Spring expose aussi `/actuator/prometheus` (scrape interne, pas proxifié par nginx). SBOM local : `./mvnw -DskipTests package` → `target/classes/META-INF/sbom/application.cdx.json`.

## RGPD

Le registre des traitements MVP est dans [`docs/REGISTRE_TRAITEMENTS.md`](docs/REGISTRE_TRAITEMENTS.md). Le citoyen consent au dépôt du dossier ; `GET /api/v1/me/data-export` et `POST /api/v1/me/data-deletion-request` (anonymisation différée). Purge automatique via `RetentionPurgeService` (`konselyavisa.privacy.purge-enabled`). DPA par organisation : `GET|POST /api/v1/organizations/me/dpa` (seed DEMO).

## White-label

Couleur, domaine, logo/favicon et e-mails HTML brandés (outbox → n8n) : voir [`docs/WHITE_LABEL.md`](docs/WHITE_LABEL.md). DNS/TLS multi-tenant : exemple nginx `infrastructure/nginx/white-label.conf.example`. Variable `KONSELYAVISA_PUBLIC_BASE_URL` pour les URLs logo absolues dans les mails.

## Start the stack

From the repository root:

```
docker compose -f infrastructure/docker-compose.yml up --build
```

Host ports are offset to avoid collisions with other local stacks:

- API (direct): http://localhost:18083/actuator/health
- API (nginx): http://localhost:18080/actuator/health — `/api/` proxied to Spring
- Keycloak: http://localhost:8081 (admin / admin)
- MinIO console: http://localhost:9011
- n8n: http://localhost:15678 (`n8n@konselyavisa.local` / `N8nDev!23`)
- Mailpit: http://localhost:8029
- Grafana: http://localhost:13000 (`admin` / `admin`) — Prometheus + Tempo
- Prometheus: http://localhost:19090
- Tempo: http://localhost:13200

Outbox events (`CASE_CREATED`, documents, paiement, RDV, correction) are published by Spring Boot to `http://n8n:5678/webhook/konselyavisa-outbox`. n8n only sends a notification email to Mailpit — it never changes case status, eligibility, or pricing.

- Postgres: localhost:5438
- Redis: localhost:6388 (holds de créneau 2 min, cache catalogue, rate-limit API)

MinIO SSE-S3 needs `MINIO_KMS_SECRET_KEY` (Compose and `.env.example` default to the local/demo static KMS; not a production KES/Vault setup). Do not rotate or lose that key: existing SSE objects become unreadable. Objects stored before SSE stay unencrypted until the rewrite in [`docs/MINIO_SSE.md`](docs/MINIO_SSE.md). Recreate MinIO if it was started without KMS. Document download stays proxied by the API (`GET /api/v1/cases/{caseId}/documents/{documentId}/content`); there is no presigned MinIO URL, so `document_access_logs` and ownership stay in Spring. The PRD asked for presign; the MVP keeps the proxy.

Compose starts the API with `SPRING_PROFILES_ACTIVE=docker` (MOCK off). For the live demo that still pays with MOCK:

```
SPRING_PROFILES_ACTIVE=docker,demo docker compose -f infrastructure/docker-compose.yml up --build
```

Realm `konselyavisa` demo users (see `.env.example`):
- `citizen.dev` / `CitizenDev!23`
- `company.dev` / `CompanyDev!23` (espace entreprise, ses dossiers)
- `company.admin.dev` / `CompanyAdminDev!23` (tous les dossiers entreprise de l’org)
- `agent.dev` / `AgentDev!23`
- `admin.dev` / `AdminDev!23`

Catalogue démo (org DEMO) : visa tourisme, légalisation, apostille, **eVisa**, **assurance voyage**, **traduction assermentée** (FR→GW sauf apostille FR→PT). Hors DEMO, les flags `procedure.*` restent OFF.

## Citizen portal (local)

```
cd frontend/citizen-portal
cp .env.example .env
npm install
npm run dev
```

Open http://localhost:5175 and sign in as `citizen.dev` / `CitizenDev!23`.
From there you can create a visa case, upload documents, pay (MOCK on the `local` / `demo` / `test` profiles when flag `payment.provider.MOCK` is on; Stripe when the org is switched), and book a slot.

Company workspace (same portal): `company.dev` / `CompanyDev!23` sees a dense list with status counters and a creator column; `company.admin.dev` sees every company-created case in the org. Re-import the Keycloak realm if those users are missing.

## Agent back-office (local)

```
cd frontend/admin-portal
cp .env.example .env
npm install
npm run dev
```

Open http://localhost:5176 and sign in as `agent.dev` / `AgentDev!23`.
The Keycloak client `agent-portal` is defined in `infrastructure/keycloak/konselyavisa-realm.json` (re-import the realm if the container was created before this client existed).

## n8n (notifications around Spring state)

`n8n-init` creates the owner, a Mailpit SMTP credential, and the workflow **KonselyaVisa outbox notify** (production webhook `POST /webhook/konselyavisa-outbox`).

- UI: http://localhost:15678 — `n8n@konselyavisa.local` / `N8nDev!23`
- Inbox: http://localhost:8029 — mail to `notify@konselyavisa.local`

Spring remains the only source of eligibility, tariffs, and case status. The publisher signs requests with `X-Konselya-Signature` (`KONSELYAVISA_OUTBOX_WEBHOOK_SECRET`).

**Scénarios Mailpit** (switch sur `eventType`, pas de décision métier) :

| Événement | E-mail |
|---|---|
| `CASE_CREATED` | Checklist documentaire (`payload.documentChecklist`) |
| `PAYMENT_COMPLETED` | Facture / reçu (montant figé dans le payload) |
| `CORRECTION_REQUESTED` | Relance pièces (`requirementCode` + motif agent) |
| autres | Notify générique (JSON payload) |

Smoke manuel (stack up) :

```bash
curl -s -X POST http://localhost:15678/webhook/konselyavisa-outbox \
  -H "Content-Type: application/json" \
  -d @infrastructure/n8n/samples/case-created-checklist.json
curl -s -X POST http://localhost:15678/webhook/konselyavisa-outbox \
  -H "Content-Type: application/json" \
  -d @infrastructure/n8n/samples/payment-completed-invoice.json
curl -s -X POST http://localhost:15678/webhook/konselyavisa-outbox \
  -H "Content-Type: application/json" \
  -d @infrastructure/n8n/samples/correction-requested-relance.json
```

Puis ouvrir Mailpit : trois sujets distincts (Checklist / Facture / Relance). Pour recharger le workflow après édition du JSON : `docker compose -f infrastructure/docker-compose.yml up -d --force-recreate n8n-init`.

## Stripe

See [`docs/STRIPE_TEST_PAYMENTS.md`](docs/STRIPE_TEST_PAYMENTS.md). Use **test** keys only (`sk_test_…`). Never commit live keys.

The default demo org still uses `paymentProvider: MOCK` while the `demo` profile and flag `payment.provider.MOCK` are on. To take a real card:

1. Set `STRIPE_SECRET_KEY` and `STRIPE_WEBHOOK_SECRET` (see `.env.example`). Test keys only.
2. Set `organization_settings.settings.paymentProvider` to `"STRIPE"`.
3. Enable `feature_flags` key `payment.provider.STRIPE` for that org (global seed is off; demo org is on). If the flag is off, checkout fails (`error.payment.provider_disabled`).
4. Forward events: `stripe listen --forward-to localhost:18083/api/v1/payments/webhooks/STRIPE`.

Checkout, verify and webhooks stay inside `StripePaymentProvider` / `LiveStripeGateway`. Completing a payment still only happens in Spring (`PAYMENT_COMPLETED` outbox). After returning from Checkout, the citizen can click **Confirm Stripe payment** (`POST /api/v1/payments/{id}/sync`) if the webhook has not arrived yet.

MOCK is refused outside profiles `local`, `demo`, and `test` (`konselyavisa.payment.mock-allowed`). `POST /api/v1/payments/webhooks/MOCK` then fails closed (401 without a JWT, 403 when MOCK is not allowed).

## CinetPay

Mobile money / cartes Afrique de l’Ouest. n8n ne décide jamais du statut de paiement.

1. Set `CINETPAY_API_KEY`, `CINETPAY_SITE_ID`, `CINETPAY_SECRET_KEY` (see `.env.example`).
2. Set `organization_settings.settings.paymentProvider` to `"CINETPAY"`.
3. Enable `feature_flags` key `payment.provider.CINETPAY` (global seed is off; demo org is on). Flag off → checkout fails (`error.payment.provider_disabled`).
4. Point the CinetPay notify URL to `http://localhost:18083/api/v1/payments/webhooks/CINETPAY` (HMAC + `payment/check` before completing).

The citizen is sent to CinetPay `payment_url`. Spring records `PAYMENT_COMPLETED` once, even if CinetPay retries the IPN.

## PayDunya

Mobile money Afrique de l’Ouest (Payment and Redirection). n8n ne décide jamais du statut.

1. Set `PAYDUNYA_MASTER_KEY`, `PAYDUNYA_PRIVATE_KEY`, `PAYDUNYA_TOKEN` (see `.env.example`).
2. Set `organization_settings.settings.paymentProvider` to `"PAYDUNYA"`.
3. Enable `feature_flags` key `payment.provider.PAYDUNYA` (global seed is off; demo org is on). Flag off → checkout fails (`error.payment.provider_disabled`).
4. Point the PayDunya callback URL to `http://localhost:18083/api/v1/payments/webhooks/PAYDUNYA` (SHA-512 MasterKey + `checkout-invoice/confirm` before completing).
5. Sandbox by default (`PAYDUNYA_API_BASE_URL=https://app.paydunya.com/sandbox-api`); live: `https://app.paydunya.com/api`.

The citizen is redirected to the PayDunya invoice URL. Spring records `PAYMENT_COMPLETED` once, even if PayDunya retries the IPN. After return, **Confirm payment** calls `POST /api/v1/payments/{id}/sync` if the webhook is late.
