# KonselyaVisa — Instructions agents

Plateforme multi-pays / multi-procédures / multi-organisations de formalités consulaires
(visa, eVisa, légalisation, apostille, traduction assermentée, assurance voyage, rendez-vous).

## Source de vérité

- Produit / architecture : `docs/PRD_KonselyaVisa_v2_Optimise_CursorAI.md`
- Conventions détaillées : `.cursor/rules/` (ne pas dupliquer ici)
- UX : `docs/UX_GUIDELINES.md`, `docs/DESIGN_TOKENS.md`, `docs/WHITE_LABEL.md`
- Design intelligence (recommandations, pas override) : `.cursor/skills/ui-ux-pro-max/`,
  workflow projet `.cursor/skills/ux-design/SKILL.md`

## Principe non négociable

Spring Boot est l'unique source de vérité métier. n8n orchestre autour de cet état ;
il ne prend jamais de décision métier (éligibilité, tarif, transition de statut).

## Stack (rappel)

- Backend : Java 21, Spring Boot 3, Resource Server OAuth2/JWT, Data JPA, Flyway, MapStruct, Lombok
- Frontend : React 18, TypeScript, Vite, shadcn/ui, Tailwind, TanStack Query v5, Zustand, RHF+Zod, react-i18next
- Infra : PostgreSQL 16 (+ pgcrypto), Redis 7, Keycloak, MinIO, n8n, Docker Compose

## Équipe multi-agents

Voir `.cursor/agents/` et la skill `.cursor/skills/ship-feature/SKILL.md` pour
plan → UX (si écran) → backend → frontend → tests → review.

- `ux-ui-designer` : refonte, audit, flux, a11y, tokens. N'écrase pas les docs UX projet
  avec une palette générée par plugin.
- `frontend-developer` : implémentation portails (API, Query, i18n, OIDC).
- Pas de travail parallèle UX + frontend sur les mêmes fichiers.
