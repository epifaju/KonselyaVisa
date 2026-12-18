# Stripe test payments

Spring Boot remains the payment source of truth. n8n never marks an order `PAID`.

## MOCK (local / demo / test only)

The MOCK provider is allowed only when **both** are true:

1. Runtime property `konselyavisa.payment.mock-allowed` is `true` (profiles `local`, `demo`, `test`). Default in `application.yml` is `false`. Profile `docker` alone does **not** enable MOCK. Compose defaults to `SPRING_PROFILES_ACTIVE=docker` (production-like, MOCK off). The live-demo stack must set `SPRING_PROFILES_ACTIVE=docker,demo` explicitly.
2. Feature flag `payment.provider.MOCK` is on (organization flag wins over the global row).

When MOCK is off, `POST /api/v1/payments/webhooks/MOCK` does not complete any order: anonymous callers get **401**, and an authenticated caller gets **403**. Checkout never falls back to MOCK if Stripe, CinetPay, or PayDunya is disabled.

The MOCK webhook is the local/demo exception to the public provider webhooks. Stripe, CinetPay, and PayDunya stay `permitAll` because those providers cannot send a citizen JWT. MOCK now requires a Bearer token, and Spring checks that the payment belongs to the caller’s organization, then applies the same org + runtime gate as checkout (`mockPaymentEnabled`). Knowing a `providerReference` is no longer enough to mark an order `PAID`. Encoded paths such as `/webhooks/M%4FCK` are canonicalized before the JWT check. MOCK webhook calls are Redis rate-limited like other sensitive payment writes. A platform admin cannot complete another tenant through this webhook; that requires `POST /api/v1/payments/{paymentId}/confirm-mock?organizationId=` with an explicit organization id.

Activate the local profile when running the API outside Compose:

```
SPRING_PROFILES_ACTIVE=local
```

## Stripe (test keys only)

Use **test** keys only (`sk_test_…`). Do not put live keys (`sk_live_…`) in this repository, in Compose, or in `.env.example`.

| Item | Value |
|---|---|
| Secret | `STRIPE_SECRET_KEY` |
| Webhook secret | `STRIPE_WEBHOOK_SECRET` |
| Feature flag | `payment.provider.STRIPE` |
| Org setting | `organization_settings.settings.paymentProvider = "STRIPE"` |
| Webhook | `POST /api/v1/payments/webhooks/STRIPE` |

Local forward:

```
stripe listen --forward-to localhost:18083/api/v1/payments/webhooks/STRIPE
```

If the Stripe flag is off, checkout fails with `error.payment.provider_disabled`. It does not switch to MOCK.

CinetPay (`payment.provider.CINETPAY`) and PayDunya (`payment.provider.PAYDUNYA`) stay behind their own flags the same way.

Counter payment (`MANUAL`) is unchanged: an agent confirms `PENDING_MANUAL` with `POST /api/v1/payments/{id}/confirm-manual`.
