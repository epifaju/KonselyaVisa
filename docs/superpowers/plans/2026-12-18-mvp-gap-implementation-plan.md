# Plan d’implémentation — écarts MVP KonselyaVisa

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.
>
> Ce document est un plan. Il ne contient pas de patch applicatif. L’orchestrateur ne lance pas les agents ; le chat parent délègue.

**Goal:** Fermer les écarts réels entre le PRD v2, l’audit du 2026-10-28 et le code du 2026-12-18, en commençant par un dossier visa qui se termine dans Spring Boot puis se prouve sur la pile.

**Architecture:** Spring Boot reste l’unique source de vérité (éligibilité, tarif, statut). n8n ne fait qu’envoyer les e-mails décrits par l’outbox. Chaque changement d’état métier s’écrit dans `outbox_events` dans la même transaction. Tenancy Hibernate + RLS PostgreSQL sur toute nouvelle table sensible. Pas de Drools, pas de Statemachine tant que les transitions restent sous la dizaine, pas d’accès PostgreSQL pour un futur conteneur OCR.

**Tech Stack:** Java 21, Spring Boot 3, Flyway, MapStruct (là où le dépôt l’utilise déjà), PostgreSQL 16, Redis 7, Keycloak, MinIO, n8n, React 18, Vite, TanStack Query, react-i18next, Playwright, Testcontainers.

**Date du constat code :** 2026-12-18. Branche `main`, travail non commité présent. Audits lus : `docs/audit/01` à `08` (datés 2026-10-28). Référence produit : `docs/PRD_KonselyaVisa_v2_Optimise_CursorAI.md`. Le PRD v1 cité par la v2 est toujours absent du dépôt.

## Global Constraints

- Spring Boot décide. n8n orchestre. Aucune règle d’éligibilité, aucun tarif, aucune transition de statut dans un workflow n8n.
- Réponses API via `ApiResponse<T>` ou `PageResponse<T>`. Erreurs via `message_key`.
- Contenu métier utilisateur en JSONB `{"fr","pt","en"}`.
- Nouvelle table sensible : `organization_id` + policy RLS dans la même migration Flyway. `ddl-auto` reste `validate`.
- Changement d’état métier nommé (`CASE_CREATED`, `DOCUMENT_UPLOADED`, `PAYMENT_COMPLETED`, `CORRECTION_REQUESTED`, `CASE_COMPLETED`) : ligne `outbox_events` dans la même transaction. Pas d’HTTP synchrone vers n8n depuis le service métier.
- Pas de numéro de passeport ni de donnée d’identité en clair dans les logs, le payload outbox, ni un futur `audit_logs.details_json`.
- Dépendances frontend hors shadcn/ui, Tailwind, TanStack Query, Zustand, React Hook Form, Zod, react-i18next : les signaler avant ajout. Zustand, RHF et Zod sont autorisés ; ils ne sont pas encore dans les `package.json`.
- Ne pas mélanger le WIP clôture avec un autre chantier dans le même commit. Ne pas committer tant que le demandeur ne le demande pas.
- Tailles : **S** ≈ 0,5–2 j, **M** ≈ 3–6 j, **L** ≈ 7–15 j, pour une personne qui connaît déjà le dépôt.

---

## Synthèse état

Lecture du code et du `git status` du 2026-12-18. L’audit du 2026-10-28 reste utile comme liste d’écarts, et il est périmé sur la clôture.

### Fait (mergé sur `main`, et toujours vrai)

- Socle : `ApiResponse` / `PageResponse`, `BaseEntity`, Flyway V1–V31, `ddl-auto=validate`, contrat OpenAPI.
- Tenancy : filtre Hibernate, `set_config`, RLS, `OrganizationRlsIT`.
- Catalogue multilingue, version figée à la création (`CatalogPublishFrozenCaseIT`), JSONLogic, seed visa FR→GW plus légalisation, apostille, eVisa, assurance, traduction.
- Outbox : append transactionnel, publisher, retry, `FAILED`. Événements émis avant ce WIP : création, upload, paiement, correction, rendez-vous, effacement, inscription.
- Paiement : `PaymentProvider`, idempotence `payment_webhook_receipts`, MOCK, guichet `PENDING_MANUAL`, adaptateurs Stripe, CinetPay, PayDunya (tests contre serveurs factices).
- Documents : dépôt, acceptation, correction, rejet API, hash SHA-256, stub d’extraction, pgcrypto des champs extraits, journal `document_access_logs` à la lecture, refus d’upload, alerte de hash inter-demandeurs.
- RGPD : consentement, export, demande d’effacement, DPA API + seed, purge après la durée DPA (1825 jours par défaut), registre `docs/REGISTRE_TRAITEMENTS.md`.
- Portails branchés sur l’API : file agent, détail, catalogue (édition + publication), créneaux, charte, parcours citoyen, espace entreprise, site public, suivi par référence. Bascule de langue présente dans les en-têtes (sans scénario Playwright).
- Redis : cache catalogue, rate-limit, holds de créneaux et tickets invité. Pas de session HTTP Redis (session OIDC dans `sessionStorage`).
- CI : job `verify`, job `supply-chain` (CycloneDX + Trivy fs/image), Playwright isolé, job `e2e-live` manuel (`workflow_dispatch`).
- Compose : Postgres, Redis, Keycloak, MinIO, n8n, Mailpit, backend, nginx, OTel, Prometheus, Grafana, Tempo. Pas de Loki. Pas d’images UI.
- Principe tenu : les services Java évaluent règles, prix et statuts. Le workflow n8n formate des e-mails.

### Partiel — déjà dans le travail non commité (ne pas le réécrire)

Le working tree complète le sprint « fin de dossier » de l’audit. Il n’est pas mergé et n’a pas été exécuté pendant cette cartographie.

| Sujet | Fichiers | Ce qui est déjà là | Ce qui manque encore |
|---|---|---|---|
| Clôture + `CASE_COMPLETED` | `CaseCompletionService`, `CaseClosureController`, `OutboxAppender.appendCaseCompleted`, IT + test unitaire, OpenAPI `POST .../complete` et `.../cancel` | Agent/superviseur/admin clôture une fois. Second appel `error.case.already_closed`. Pièce non `ACCEPTED` → `error.case.documents_pending`. Outbox `PENDING` sans numéro de passeport. Annulation bloque upload, paiement et clôture. | Les gardes exigent **toujours** une commande `PAID` et un rendez-vous `BOOKED`, y compris si le tarif est nul ou si la procédure n’a pas de dépôt sur place. L’annulation n’écrit pas d’outbox. |
| `REPLACED` | `DocumentService` | Le dépôt suivant du même code passe l’ancien à `REPLACED`. | À prouver par `tester` (test unitaire déjà ajouté). |
| Rejet UI | `CaseDetail.tsx`, `CorrectionPanel.tsx`, locales `case.json` | Bouton rejeter avec motif. | Playwright admin `closure.spec.ts` non exécuté. |
| Citoyen | `CaseJourney.tsx`, locales `journey.json` | Affichage `COMPLETED` / `CANCELLED`. | Idem, `tests/e2e/citizen/closure.spec.ts`. |
| Règle vide | `EligibilityRulesPublishGuard` + appel dans `ProcedureService.publish` | Publication refusée si `eligibilityRules` null ou vide (`error.catalog.eligibility_rules_required`). L’évaluateur peut encore dire « éligible » si une ligne vide existe déjà en base. | `catalog-rules` confirme le message et un test de publication. Pas de réécriture de l’évaluateur. |
| n8n | `konselyavisa-outbox-notify.json`, `bootstrap.js` | Branche `CASE_COMPLETED` qui formate un e-mail. | Vérifier qu’aucun nœud n’appelle l’API pour changer un statut. Mailpit non lu. |
| Live | `visa-closure.spec.ts`, `ci.yml`, `playwright.live.config.ts` | Scénario visa jusqu’à l’instruction puis clôture agent. Le job live démarre aussi Mailpit, n8n et `n8n-init`. Les UI restent des process Vite (5175 / 5176). | Jamais lancé ici. |
| MinIO client | `StorageConfig`, `S3ObjectStorage` | Checksums SDK « when required » et encodage non chunked, pour parler à MinIO. | Ce n’est pas le SSE. Pas d’URL présignée. |

### Partiel — toujours ouvert dans le code mergé

- Cycle dossier hors clôture : création, liste, correction, historique (l’historique lit l’outbox).
- Paiement hors simulation : adaptateurs testés sur serveurs factices. Le citoyen appelle `POST /api/v1/payments/webhooks/MOCK` (`completeMockPayment` dans `frontend/citizen-portal/src/api/client.ts`). `PaymentProviderAccessGuard` ne coupe jamais MOCK.
- MinIO : upload/download authentifié via l’API. `PutObjectRequest` sans SSE.
- DPA : API `OrganizationDpaController`, aucun écran admin.
- Rétention : une durée par accord DPA, pas par type de pièce.
- Catalogue : `CountryController` et `POST .../archive` existent. Pas d’écran pays. `CatalogEditor` publie, n’archive pas.
- i18n : fichiers fr/pt/en et boutons de langue. Aucun test qui lit un libellé portugais seedé.
- Refresh : `automaticSilentRenew: true` côté citoyen, `false` côté admin (`userManager.ts`). Non prouvé sur le realm.
- Observabilité : collector, Prometheus, Grafana, Tempo. Pas de trace observée jusqu’au webhook n8n.
- Stack UI : Query, i18next, Tailwind, quelques primitives Radix. Pas de React Router (vues `useState` dans `App.tsx`). Pas de Zustand, React Hook Form, Zod.
- `CaseResponseAssembler` manuel (MapStruct utilisé ailleurs, ex. `OrderMapper`).
- Anti-fraude V2 déjà codée (hash, refus d’upload) sans rejeu live.
- White-label : réglages, domaine, assets, thème. DNS/TLS = exemple nginx.
- Violation 72 h : un paragraphe du registre, pas de runbook.
- Keycloak dans les tests : JWT forgé. Pas de conteneur Keycloak. PostgreSQL et MinIO sont dans les IT.
- Portails absents de Compose. `infrastructure/nginx/nginx.conf` répond `KonselyaVisa gateway` sur `/`.

### Non fait

- Table et module `audit_logs` (aucune migration).
- Rétention par code de pièce.
- Écran d’acceptation DPA.
- Images Docker `citizen` / `admin`.
- SSE MinIO et URLs présignées.
- Coupure de MOCK hors profil local.
- Affectation d’agent (absente du schéma et de la v2 ; la v1 manque).
- Runbook opératoire 72 h.
- IT Keycloak, scénario de langue, trace OTel jusqu’à n8n, résultat Trivy archivé dans ce dépôt.
- V2 non commencée : Statemachine, microservice OCR, Ollama, MRZ, Loki, module `shipment`, Swarm/Kubernetes.
- Texte v1 (personas, maquettes, 3 workflows, critères de succès, §48 V3).
- Packages nommés par le PRD et volontairement non créés : `workflow` (les transitions sont dans les services), `notification` (n8n), `integration` (les adaptateurs sont dans `payment`). `audit` et `shipment` restent à créer le jour où le chantier correspondant démarre.

### Écart audit → code (ne pas replanifier comme absent)

| ID audit | Audit 2026-10-28 | Code 2026-12-18 |
|---|---|---|
| KON-FUNC-003 / 042 | `NOT_STARTED` | Implémenté dans le WIP, non mergé, gardes trop rigides |
| KON-FUNC-043 `REPLACED` + rejet UI | API rejet sans UI, `REPLACED` jamais écrit | Écrit et bouton présents dans le WIP |
| KON-FUNC-024 règle vide | Éligible si vide | Publication bloquée dans le WIP ; lignes déjà publiées non migrées |
| KON-FUNC-037 `CASE_COMPLETED` | Workflow sans cette branche | Branche e-mail dans le WIP |
| KON-FUNC-033 / 046 live | Non joué | Spec live ajoutée, non jouée |
| KON-FUNC-016 | Bascule non prouvée | Boutons présents, toujours non prouvés |
| KON-FUNC-031 | Workflow non lancé par l’audit | Workflow présent ; cette session ne l’a pas lancé |
| KON-FUNC-049, 036 SSE, 007, 008 UI, 032 images, 035 | Absents | Toujours absents |

---

## Écarts critiques (P0)

1. **Le dossier visa ne se termine pas sur `main`.** Le code de clôture est local et non prouvé. Tant qu’il n’est pas vert, revu, et mergé sur demande, le parcours MVP s’arrête à « en instruction ».
2. **Les gardes de clôture sont celles du visa, codées en dur.** `assertReady` ignore `pricing.amountMinor` et ne connaît pas de drapeau « rendez-vous requis ». Légalisation, eVisa, assurance et traduction ne peuvent pas se clôturer autrement qu’en imitant le visa. La règle doit vivre dans la version de procédure, pas dans un `if` visa.
3. **Aucune preuve sur la pile.** `e2e-live` est manuel. Mailpit n’a pas été lu. Le job live ne construit pas les UI (Vite à côté). C’est acceptable pour la preuve, insuffisant pour une démo `docker compose up` seule.
4. **Le webhook MOCK est appelable depuis le navigateur** et n’est pas désactivable. Bloquant avant toute exposition hors poste de démo, pas bloquant pour la démo locale.
5. **Le PRD v1 n’est pas dans le dépôt.** On ne peut pas déclarer le produit « conforme v1 ». La matrice v2 suffit pour développer, à condition d’une décision écrite. Ne pas inventer d’écrans (affectation, maquettes) en attendant.

---

## Plan ordonné

Chaque ligne : `- [ ] item | priorité | taille | agents | dépendances | done-when`

### Phase 0 — Cadrage (aucun code métier)

- [ ] Décision écrite : la matrice v2 (`docs/audit/01_PRD_TRACEABILITY_MATRIX.md`) fait foi tant que la v1 n’est pas déposée. Lister les sujets volontairement hors MVP (affectation agent, V3, Statemachine, OCR). | P0 | S | orchestrateur (le demandeur tranche) | aucune | Un addendum court dans `docs/` dit « v2 + cette matrice », et l’affectation agent est soit « hors MVP », soit spécifiée avec une colonne et une règle d’accès.
- [ ] Ne pas ouvrir OCR, Ollama, Loki, Swarm, ni un package `workflow` vide. | P0 | S | tous | Phase 0 | Aucun de ces modules n’apparaît dans les PR des phases 1 à 6.

### Phase 1 — Fermer le WIP clôture (visa d’abord, règles ensuite)

Objectif : un dossier `VISA_TOURISM_FR_GW` passe à `COMPLETED` une fois, avec outbox, et les autres procédures ne sont pas forcées dans le même moule.

Fichiers déjà touchés (à faire revoir, pas à recréer) :

- `backend/konselyavisa-api/src/main/java/com/konselyavisa/dossier/CaseCompletionService.java`
- `backend/konselyavisa-api/src/main/java/com/konselyavisa/dossier/api/CaseClosureController.java`
- `backend/konselyavisa-api/src/main/java/com/konselyavisa/outbox/OutboxAppender.java`
- `backend/konselyavisa-api/src/main/java/com/konselyavisa/document/DocumentService.java`
- `backend/konselyavisa-api/src/main/java/com/konselyavisa/catalog/service/EligibilityRulesPublishGuard.java`
- `backend/konselyavisa-api/src/main/java/com/konselyavisa/catalog/service/ProcedureService.java`
- `frontend/admin-portal/src/screens/CaseDetail.tsx`, `CorrectionPanel.tsx`, locales `case.json`
- `frontend/citizen-portal/src/screens/CaseJourney.tsx`, locales `journey.json`
- `infrastructure/n8n/konselyavisa-outbox-notify.json` (e-mail seulement)
- Tests : `CaseCompletionIT`, `CaseCompletionServiceTest`, `DocumentServiceTest`, `ProcedureServiceTest`, `tests/e2e/admin/closure.spec.ts`, `tests/e2e/citizen/closure.spec.ts`

- [ ] Relire le WIP et le durcir. Garder `@PreAuthorize` + `CaseService.requireAccessible`. Pièces requises : dernière ligne par `requirementCode` doit être `ACCEPTED` (`REPLACED` et `REJECTED` ne comptent pas). | P0 | M | backend-developer, reviewer, security-auditor | Phase 0 pour le périmètre ; le code WIP existe déjà | `CaseCompletionIT` vert : clôture unique, double clôture refusée, pièce rejetée bloque, autre organisation `error.case.not_found`, upload et paiement refusés si `CANCELLED`.
- [ ] Rendre les gardes dépendantes de la version figée. Paiement requis seulement si `pricing.amountMinor` > 0. Rendez-vous requis seulement si la version porte un booléen explicite (nouvelle clé JSON ou colonne Flyway additive, défaut `true` pour le visa seedé, `false` seulement là où le catalogue le dit). Le Java lit la donnée, il ne nomme pas `VISA_TOURISM_FR_GW`. | P0 | M | catalog-rules, backend-developer | L’item clôture ci-dessus | Un IT visa exige toujours paiement + rendez-vous. Un IT avec tarif 0 et `appointmentRequired=false` clôture après pièces acceptées. Une version publiée sans le drapeau ne change pas le visa actuel (défaut documenté).
- [ ] Conserver `REPLACED` et le rejet UI. Le motif de rejet reste un `message_key`. | P0 | S | frontend-developer, backend-developer | Déjà dans le WIP | Deux dépôts du même code : un seul courant. Le citoyen voit la pièce rejetée comme une correction à refaire.
- [ ] Écrire `CASE_CANCELLED` dans l’outbox dans la même transaction que `setStatus(CANCELLED)`, payload limité à `caseId`, `reference`, `status`. Étendre le switch n8n par un e-mail, sans appel API métier. | P1 | S | backend-developer, devops-infra | Clôture | Une ligne `PENDING` existe après annulation. n8n ne modifie aucun statut. Si le produit refuse l’e-mail d’annulation, l’événement Spring reste quand même (traçabilité).
- [ ] Garder le refus de publication sans règle JSONLogic. Ne pas changer `JsonLogicEligibilityEvaluator` (les dossiers déjà créés restent figés). | P1 | S | catalog-rules | Aucune | `ProcedureServiceTest` : publish avec map vide lève `error.catalog.eligibility_rules_required`. Une version déjà publiée n’est pas réécrite par une migration silencieuse.
- [ ] Playwright isolé admin + citoyen sur la clôture (API simulée autorisée pour cette couche). | P0 | S | tester, frontend-developer | UI WIP | `npx playwright test tests/e2e/admin/closure.spec.ts tests/e2e/citizen/closure.spec.ts` vert. Aucun `expect` assoupli pour masquer un `message_key`.
- [ ] Revue sécurité du WIP : rôles, tenancy, payload outbox, rejet, annulation. | P0 | S | security-auditor | Tests IT verts | Aucun finding Critical. Un agent d’une autre organisation ne clôture pas.

**Hors de cette phase :** SSE, `audit_logs`, images Docker, coupure MOCK (la démo visa en a besoin).

### Phase 2 — Preuve sur la pile (visa jusqu’au courrier)

- [ ] Jouer le visa FR→GW sur Compose : Keycloak réel, MinIO, paiement MOCK **local**, rendez-vous, acceptation agent, `COMPLETED`, e-mail Mailpit `CASE_COMPLETED`. | P0 | L | devops-infra, tester | Phase 1 verte en local | `npx playwright test -c playwright.live.config.ts tests/e2e/live/visa-closure.spec.ts` vert. Un message Mailpit contient la référence et ne contient pas de numéro de passeport. Aucune écriture métier n8n (contrôle : statut déjà `COMPLETED` avant l’e-mail).
- [ ] Le job `e2e-live` (déjà amendé pour Mailpit + `n8n-init`) a un rapport archivé au moins une fois, via `workflow_dispatch`. | P0 | S | devops-infra | Scénario live vert | L’artefact `playwright-live-report` existe sur une exécution, ou le rapport local est copié dans `docs/testing/` si GitHub n’est pas lancé.
- [ ] Laisser les UI en Vite pour cette preuve. Ne pas bloquer la démo live sur les images nginx. | P0 | S | devops-infra | aucune | `playwright.live.config.ts` continue de démarrer les deux `npm run dev`.

### Phase 3 — Paiement sorti de la démo navigateur

- [ ] Couper MOCK hors profil local/demo. Flag ou profil Spring : si MOCK est off, `POST /api/v1/payments/webhooks/MOCK` ne marque aucune commande `PAID` (404 ou 403, pas un no-op silencieux qui renvoie 200). Le checkout ne retombe plus sur MOCK quand un provider réel est désactivé (`PaymentProviderAccessGuard` le fait aujourd’hui). | P1 | M | backend-developer, security-auditor | Phase 2 (pour ne pas casser la démo qui vient d’être prouvée) | IT : flag off + webhook MOCK inchangé en base. Profil demo : le scénario live de la phase 2 reste vert.
- [ ] Retirer l’appel navigateur `completeMockPayment` quand le flag est off. Le bouton « payer » de démo ne s’affiche qu’en mode demo. Le paiement guichet (`confirm-manual` → `PAID`) reste le chemin agent. | P1 | S | frontend-developer | Flag backend | Avec MOCK off, le réseau du portail citoyen ne contient pas `POST /webhooks/MOCK`. Un agent confirme encore un `PENDING_MANUAL`.
- [ ] Documenter un parcours Stripe **clés de test** (et le fait que CinetPay / PayDunya restent derrière leurs flags). Pas de clé live dans le dépôt. | P1 | S | backend-developer | Flags existants V17/V18/V28 | Un paragraphe dans `docs/` nomme les variables, le flag, et le webhook. Aucun secret commité.

### Phase 4 — MinIO : chiffrement au repos, téléchargement toujours autorisé par l’API

Décision de plan (à confirmer en une ligne en Phase 0 si besoin) : **le téléchargement reste proxifié** par `GET` authentifié, qui écrit déjà `document_access_logs`. Une URL présignée vers MinIO contournerait ce journal et le contrôle de propriété. Le PRD demande les deux ; on livre le SSE maintenant et on inscrit l’écart « pas de presign » dans l’addendum. Revoir seulement si un volume de téléchargement l’exige.

- [ ] Poser SSE-S3 (ou le chiffrement MinIO équivalent servi par l’API S3) sur `S3ObjectStorage.put`. Le correctif checksum/chunked du WIP reste ; il ne remplace pas le SSE. | P1 | M | backend-developer, devops-infra | Phase 2 si la démo live utilise ce client | Un IT MinIO lit le métadonnée de chiffrement de l’objet. Un `GET` sans JWT échoue toujours. Un téléchargement authentifié écrit `document_access_logs`.
- [ ] Ne pas ajouter de presign dans cette phase. | P1 | S | backend-developer | Décision ci-dessus | Aucune méthode presign dans `ObjectStorage`.

### Phase 5 — Conformité exploitable

- [ ] Table `audit_logs` (Flyway suivante après V31), `organization_id`, RLS dans le même script, écriture dans la transaction de l’action. Actions minimales : consultation dossier, téléchargement, revue de pièce, confirmation de paiement. `details_json` : identifiants et `message_key`, jamais le contenu extrait ni un numéro de pièce. Réutiliser le filtre de clés déjà présent côté faits demandeur. | P1 | L | backend-developer, security-auditor | Tenancy actuelle | IT : ces quatre actions créent une ligne. Un test échoue si `passportNumber` (ou la clé déjà interdite) est présent. Un autre organisation ne lit pas les lignes (RLS).
- [ ] Écran ou export superviseur en lecture seule, branché sur cette table (l’historique actuel reste l’outbox métier, ce n’est pas l’audit). | P1 | M | frontend-developer | Table + API | Un `SUPERVISOR` voit les actions de son organisation. Un citoyen n’a pas la route.
- [ ] Rétention par code de pièce, portée par la version figée (JSONB des exigences ou colonne additive), lue par `RetentionPurgeService`. Deux codes, deux dates. La durée DPA reste le plancher légal si elle est plus longue. | P1 | M | backend-developer, catalog-rules | DPA déjà en place | IT : deux types → deux échéances. La purge n’efface pas avant l’échéance. Pas de donnée d’identité en clair dans les logs de purge.
- [ ] Écran admin DPA : lecture de l’accord, acceptation, version. L’ancien accord passe `SUPERSEDED` (comportement API déjà testé par `OrganizationDpaIT`). | P1 | S | frontend-developer | API existante | Playwright isolé : un `BUSINESS_ADMIN` accepte. Le portail n’invente pas le texte juridique ; il affiche la version renvoyée par l’API.
- [ ] Runbook violation 72 h dans `docs/` : qui décide, quelles preuves extraire (`audit_logs`, accès documents, outbox), délai. Aucune donnée réelle. | P1 | S | orchestrateur / rédacteur | Phase 5 audit si les preuves citées doivent exister | Le document nomme un rôle responsable et la liste des requêtes, sans journal de production.

### Phase 6 — Livraison et filet

- [ ] Dockerfiles des deux portails (build statique Vite) et services Compose. Nginx sert le citoyen sur `/` et l’admin sur un préfixe stable (`/admin/`), et continue de proxy `/api/`. | P1 | M | devops-infra, frontend-developer | Phases 1–2 (les apps doivent builder) | `docker compose up` sert les deux UI et l’API. Un healthcheck passe. Les secrets restent ceux du Compose local, non réutilisés hors poste.
- [ ] Admin pays (liste + actif/inactif si l’API le permet déjà) et bouton d’archivage de version. Archiver retire la version du choix citoyen et laisse les dossiers existants sur `procedure_version_id`. | P2 | S | frontend-developer, backend-developer | API `CountryController` et `archive` | Un test ou un Playwright isolé : version archivée invisible au wizard, dossier déjà créé inchangé.
- [ ] Scénario Playwright : langue `pt`, libellé de procédure seedé en portugais visible. | P2 | S | tester, frontend-developer | aucune | Le test lit le nom portugais du visa (ou d’une procédure seedée) et échoue si le JSON fr s’affiche.
- [ ] IT Testcontainers Keycloak avec le realm importé : login citoyen, `GET /me` contient l’organisation et le rôle `CITIZEN`. | P2 | L | backend-developer, tester | Docker | L’IT échoue si le realm perd le rôle ou le claim d’organisation.
- [ ] Une trace OTel d’une création de dossier montre le span HTTP vers n8n quand l’export est allumé. | P2 | M | devops-infra | Pile Compose | Procédure courte dans `docs/` avec le nom du span. Pas de PII dans les attributs.
- [ ] Prouver le silent renew citoyen et aligner l’admin (`automaticSilentRenew`) sur la politique du realm (rotation du refresh). | P2 | S | frontend-developer | Realm Keycloak | Après expiration d’access token, un appel API citoyen réussit sans réafficher le login. Le refresh précédent est invalidé si le realm est en rotation.
- [ ] Introduire React Hook Form + Zod **seulement** sur le formulaire de dépôt/correction et l’éditeur de catalogue, schémas calés sur les `message_key` API. Pas de réécriture du routeur dans ce lot. Zustand seulement s’il remplace un état client déjà dupliqué ; sinon ne pas l’ajouter « pour la stack ». | P2 | M | frontend-developer | Phase 1 UI stable | Les formulaires refusent les mêmes cas que l’API, textes i18n. Aucune règle d’éligibilité dupliquée côté client.
- [ ] Décision écrite : la session OIDC `sessionStorage` suffit. Redis reste cache, quota et holds. | P2 | S | orchestrateur | aucune | Une phrase dans l’addendum Phase 0. Pas de code session Redis.
- [ ] MapStruct pour `CaseResponse` : seulement si un changement de contrat est déjà ouvert. Le contrat JSON public ne bouge pas (`OpenApiContractIT`). | P2 | S | backend-developer | aucune | Si fait : l’IT de contrat reste vert. Si reporté : noté dans l’addendum, pas un trou P0.

### Phase 7 — V2, après un MVP démontré et la phase 5

Ordre fixé. Ne pas démarrer pendant les phases 1 à 3.

- [ ] Preuve anti-fraude déjà codée : deux demandeurs, même SHA-256 → alerte ; même demandeur → pas d’alerte. Un MIME interdit écrit `document_upload_refusals` et s’affiche. | P3 | S | tester, backend-developer | Documents actuels | IT existants rejoués et, si un faux positif même demandeur existe, corrigé sans élargir le hash à d’autres données.
- [ ] White-label DNS/TLS sur l’exemple nginx : deux domaines locaux, deux chartes. | P3 | M | devops-infra, frontend-developer | Settings déjà livrés | Deux hosts montrent deux couleurs/logos. Le métier reste dans Spring.
- [ ] Conteneur OCR séparé, sans route Docker vers Postgres, qui appelle seulement l’API. Réutiliser `DocumentExtractionService` / le stub comme contrat. Pas d’Ollama dans le même lot. | P3 | L | backend-developer, devops-infra | Stub et colonnes `document_validations` / `ai_confidence` | `docker network` : le conteneur OCR n’a pas de lien `postgres`. L’API enregistre `ai_confidence`.
- [ ] MRZ après extraction réelle. Incohérence visible par l’agent. Pas de numéro dans les logs. | P3 | L | backend-developer | OCR | Un cas d’incohérence est stocké comme résultat de validation, pas comme texte libre de passeport.
- [ ] Ollama derrière le même contrat d’extraction, après l’OCR. | P3 | L | backend-developer | OCR | Le modèle n’a pas de connexion SQL.
- [ ] Expédition : état Spring + outbox, écran minimal, seulement si un consulat le demande. | P3 | L | backend-developer, frontend-developer | Dossier `COMPLETED` | Un envoi n’est pas décidé par n8n.
- [ ] Loki dans Compose, logs API requêtables dans Grafana. | P3 | M | devops-infra | OTel déjà là | Une requête Grafana retrouve une ligne de log de l’API sans corps de document.
- [ ] Statemachine : uniquement si les transitions dépassent la dizaine. Aujourd’hui : `CREATED`, `IN_PROGRESS`, `CORRECTION_REQUESTED`, `COMPLETED`, `CANCELLED`. | P3 | L | backend-developer | Seuil non atteint | Pas de dépendance ajoutée dans les phases 1 à 6.
- [ ] Swarm / Kubernetes et texte V3 : hors plan tant que le volume n’est pas défini et que le §48 n’est pas dans le dépôt. | P3 | L | — | Phase 0 | Aucun chart Kubernetes dans ce plan.

---

## Délégations proposées (prochain sprint)

Sprint = phase 1, puis amorcer la phase 2 seulement si les tests de la phase 1 sont verts. Ne pas lancer les phases 3 à 7 dans le même mouvement.

- **catalog-rules :** drapeau `appointmentRequired` et lecture de `amountMinor` comme données de version ; test de non-publication si règles vides ; pas de règle dans n8n ni dans un `if` sur le code visa.
- **backend-developer :** durcir `CaseCompletionService` (gardes data-driven, outbox `CASE_CANCELLED`, tenancy, `message_key`) ; ne pas réécrire le contrôleur ni l’assemblage de réponse ; pas de nouvelle table dans ce sprint.
- **frontend-developer :** terminer les boutons clôture/annulation/rejet et l’écran citoyen terminé/annulé déjà esquissés ; locales fr/pt/en ; aucun Zustand/RHF dans ce sprint.
- **devops-infra :** relire la branche n8n `CASE_COMPLETED` (et `CASE_CANCELLED` si l’événement est ajouté) pour confirmer l’absence d’appel métier ; préparer le lancement Compose de la phase 2 sans y mettre les images UI.
- **tester :** `CaseCompletionIT`, `CaseCompletionServiceTest`, `DocumentServiceTest`, `ProcedureServiceTest`, Playwright `closure.spec.ts` admin et citoyen. Ne pas affaiblir les assertions. Le live vient après.
- **reviewer :** après tests verts, avant tout commit demandé par le demandeur. Contrôle PRD : Spring décide, outbox dans la transaction, pas de PII.
- **security-auditor :** même diff. Rôles de `CaseClosureController`, isolation organisation, payload outbox, rejet. Finding Critical = pas merge-ready.

Le correctif MinIO (checksum / chunked) reste dans le WIP. Le coller au commit de clôture seulement s’il est nécessaire pour faire passer `CaseCompletionIT` (le test démarre MinIO). Sinon le sortir dans un commit à part au moment où le demandeur demandera les commits. Ne pas le présenter comme le SSE.

## Bloqueurs / risques

- **WIP non commité sur `main`.** Le plan de la phase 1 *est* ce diff. Le mélanger avec SSE, audit ou Docker rendra la revue impossible.
- **Tests non rejoués le 2026-12-18.** « Fichiers présents » n’est pas « suite verte ».
- **Gardes de clôture trop larges** si on merge le WIP tel quel : les procédures hors visa deviennent inclôturables sans rendez-vous et sans paiement.
- **MOCK public** reste un risque d’exposition dès que la pile n’est plus locale. La phase 2 a le droit de l’utiliser ; la phase 3 doit le couper avant une démo partagée.
- **Publisher outbox plateforme.** Un payload trop bavard sur `CASE_COMPLETED` peut partir dans un e-mail. Le payload actuel (id, référence, statut) est le plafond.
- **v1 absente.** Toute demande d’écran « comme la maquette » sans fichier source est hors plan.
- **JaCoCo et Playwright simulé** ne mesurent pas le parcours live.
- **Règle vide historique.** Le garde-fou ne réécrit pas les versions déjà publiées. Une procédure seedée avec une règle vide resterait éligible jusqu’à republication manuelle. À vérifier sur les seeds V6/V16/V29 pendant la phase 1 ; si une seed est vide, la corriger par une migration de données explicite, pas par un changement de l’évaluateur.

## Hors plan (volontaire)

- Réécriture du routeur (`useState` → React Router) avant la démo visa.
- Remplacement systématique de `CaseResponseAssembler` par MapStruct.
- Session Redis.
- Presign MinIO dans le même lot que le SSE.
- OCR, Ollama, MRZ, Loki, expédition, Kubernetes, Drools, Statemachine.

## Merge-ready: non (plan only)

Aucun code applicatif n’a été modifié pour produire ce document. Le working tree de clôture reste non commité et non déclaré vert.
