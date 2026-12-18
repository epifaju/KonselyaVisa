# Preuve live — visa FR → GW jusqu’à COMPLETED

Date : 2026-12-18. GitHub `workflow_dispatch` n’a pas été lancé. Le rapport HTML local est dans `docs/testing/playwright-live-2026-12-18/`.

Commande : `npx playwright test -c playwright.live.config.ts e2e/live/visa-closure.spec.ts` depuis `tests/`.

Résultat : 1 test vert (28,2 s). Les portails sont démarrés par Vite (`npm run dev` sur 5175 et 5176), pas par des images nginx.

Pile : Postgres, Redis, Keycloak, MinIO, Mailpit, n8n, n8n-init, Tempo, OTel, backend. Flyway a appliqué V32. Le workflow n8n ne contient que webhook, switch, code et emailSend.

Contrôles :

- Le dossier est `COMPLETED` dans l’API avant la lecture Mailpit.
- Mailpit, exemple `Dossier clôturé KV-2026-69543E52` : le corps cite la référence et le statut `COMPLETED`. Aucun numéro de passeport.
- n8n écrit : « n8n notifie seulement et ne modifie aucun statut. »

Correctif nécessaire pour rejouer le catalogue : le cache Redis `NON_FINAL` omettait `@class` sur les records Java, donc le second `GET /api/v1/procedures` renvoyait 500. Le typage du cache passe à `EVERYTHING`, avec un test de round-trip.
