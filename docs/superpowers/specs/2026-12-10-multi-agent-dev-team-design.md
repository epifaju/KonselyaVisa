# Design: Équipe multi-agents Cursor — KonselyaVisa

**Date:** 2026-12-10  
**Statut:** Approuvé (design) — en attente d’implémentation  
**Approche:** Pack complet (Approche 2) — subagents + rules `.mdc` + skills d’orchestration

## 1. Objectif

Mettre en place une équipe de développement multi-agents dans Cursor pour continuer KonselyaVisa selon les bonnes pratiques du projet : Spring Boot comme unique source de vérité métier, multi-tenant, outbox, RLS, i18n, tests.

Ce lot est **uniquement configuration agentique** (pas de refactor applicatif Java/React).

## 2. Architecture

Le chat parent Cursor orchestre. Les spécialistes sont des **subagents projet** (contexte isolé, délégation via l’outil Task). Les **rules** injectent les conventions. Les **skills** enchaînent les procédures répétables.

```text
.cursor/
  agents/
    orchestrator.md
    backend-developer.md
    frontend-developer.md
    tester.md
    reviewer.md
    security-auditor.md
    devops-infra.md
    catalog-rules.md
  rules/
    konselya-core.mdc
    backend-java.mdc
    frontend-react.mdc
    security-tenancy.mdc
    testing.mdc
  skills/
    ship-feature/SKILL.md
    flyway-with-rls/SKILL.md
AGENTS.md
.cursorrules          # stub legacy → pointe vers .cursor/rules/
```

### Flux `ship-feature`

1. Orchestrator lit le besoin + PRD/audit si pertinent → plan ordonné  
2. Délégation `backend-developer` et/ou `frontend-developer` (parallèle si pas de conflit de fichiers)  
3. `tester` sur la suite minimale pertinente  
4. `reviewer` (readonly)  
5. `security-auditor` (readonly) si surface auth / paiements / documents / données d’identité  
6. Synthèse merge-ready ou liste de bloqueurs Critical

## 3. Agents — rôles et contrats

Chaque fichier `.cursor/agents/<name>.md` a un frontmatter YAML (`name`, `description` avec « Use proactively for… », `model: inherit`, `readonly` si applicable) et un prompt corps ancré sur le PRD / `.cursorrules` actuel.

| Agent | Responsabilités | Interdits | Sortie structurée |
|---|---|---|---|
| `orchestrator` | Découper, prioriser, déléguer, arbitrer le scope | Implémenter de gros changements | Plan + statut par agent |
| `backend-developer` | API Spring, JPA, Flyway, Outbox, MapStruct, `@PreAuthorize` | UI ; règles métier dans n8n | Fichiers, endpoints, tests manquants |
| `frontend-developer` | React/Vite, shadcn, TanStack Query, RHF+Zod, i18n fr/pt/en | Logique métier serveur | Écrans, clés i18n |
| `tester` | Testcontainers, unit/IT, Playwright ; corriger tests en préservant l’intention | Refacto produit hors échec | Pass/fail + cause racine |
| `reviewer` | Review indépendante : correctness, tenancy, PRD, ApiResponse, outbox | Réécriture large (`readonly: true`) | Findings Critical / High / Medium |
| `security-auditor` | JWT Keycloak, RLS, pgcrypto, secrets, authz org+rôle | Features fonctionnelles (`readonly: true`) | Findings sécurité actionnables |
| `devops-infra` | Docker Compose, CI GitHub Actions, n8n bootstrap/webhooks, MinIO/Keycloak wiring | Éligibilité / tarifs / transitions métier | Diffs infra + risques |
| `catalog-rules` | JSONLogic, `procedure_versions`, exigences documentaires versionnées | Hardcoder règles en Java | Règles + jeux de test |

### Handoffs

- Backend ↔ frontend : alignement sur contrats API (OpenAPI / DTO / `message_key`).  
- Tester démarre après résumé d’implémentation.  
- Reviewer / security-auditor après tests verts (sauf revue anticipée demandée).  
- Findings Critical → pas de statut merge-ready.

## 4. Rules — migration depuis `.cursorrules`

Contenu de `.cursorrules` redistribué **sans perte** vers des `.mdc` (Agents Window).

| Fichier | Activation | Contenu |
|---|---|---|
| `konselya-core.mdc` | `alwaysApply: true` | Produit, PRD source de vérité, Spring = métier, n8n non-décideur, stack, never-do |
| `backend-java.mdc` | globs `**/*.{java,sql}` | BaseEntity, ApiResponse/PageResponse, MapStruct, Flyway, Outbox, PaymentProvider, étendre plutôt que réécrire |
| `frontend-react.mdc` | globs `frontend/**/*.{ts,tsx,css}` | Stack UI autorisée, UX_GUIDELINES, DESIGN_TOKENS, signaler deps hors stack |
| `security-tenancy.mdc` | globs `**/*.{java,sql}`, `**/Security*.java`, `**/*Auth*.java` (+ agent-decided) | `organization_id`, TenantContext, RLS, pgcrypto, pas de secrets en logs, rôle **et** ownership |
| `testing.mdc` | globs `**/*Test*.java`, `tests/**` | Testcontainers modules DB ; tests JSONLogic ; Playwright |

### Legacy

- Créer `AGENTS.md` court (stack + liens `docs/PRD_…`, UX, tokens + « conventions détaillées dans `.cursor/rules/` »).  
- Remplacer le corps de `.cursorrules` par un **stub** d’une ligne pointant vers `.cursor/rules/` (compat outils encore branchés sur ce fichier).

## 5. Skills

### `ship-feature`

Procédure invocable (`/ship-feature` ou auto par description) :

1. Clarifier le besoin ; lire PRD / audit roadmap si feature MVP  
2. Déléguer à `orchestrator` (ou agir comme tel si déjà parent)  
3. Backend / frontend selon plan  
4. Tester  
5. Reviewer (+ security-auditor si surface sensible)  
6. Produire checklist merge-ready

### `flyway-with-rls`

Quand ajout/modification de schéma sensible :

1. Migration Flyway versionnée uniquement  
2. Policy RLS dans le **même** script pour tables sensibles  
3. Rappeler pgcrypto si données d’identité  
4. Pas de `ddl-auto=update` hors profil `dev`

## 6. Invocation

- Feature transverse : skill `ship-feature` ou agent `orchestrator`  
- Ciblé : `/backend-developer`, `/frontend-developer`, etc.  
- Parallèle : backend + frontend si fichiers disjoints ; sinon séquentiel  
- `devops-infra` / `catalog-rules` : sur demande ou quand le plan les mentionne

## 7. Hors scope

- Refactor du code applicatif KonselyaVisa  
- Agent SDK hébergé / bot produit  
- Plugin Cursor empaqueté (`.cursor-plugin`)  
- Migration Task Master AI

## 8. Critères de succès

1. 8 agents + 5 rules + 2 skills + `AGENTS.md` + stub `.cursorrules` présents et cohérents.  
2. Une feature type peut être enchaînée plan → impl → test → review via `ship-feature`.  
3. Tous les invariants de l’ancien `.cursorrules` sont repris dans les `.mdc` (vérification par diff sémantique).  
4. `reviewer` et `security-auditor` sont `readonly: true`.

## 9. Décisions tranchées

- Approche 2 (équipe domaine), pack complet A.  
- Stub `.cursorrules` plutôt que suppression pure.  
- Skills : `ship-feature` + `flyway-with-rls` uniquement pour ce lot.  
- Langue des prompts agents : français (aligné projet / équipe), termes techniques stack en anglais.
)