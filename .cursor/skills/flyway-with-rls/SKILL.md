---
name: flyway-with-rls
description: Create or alter Flyway migrations for sensitive KonselyaVisa tables with RLS in the same script, and pgcrypto when storing identity data. Use when adding db/migration SQL for cases, documents, orders, payments, or other tenant-scoped sensitive tables.
paths:
  - "**/db/migration/**/*.sql"
---

# Flyway + RLS

## Quand l'utiliser

Ajout ou altération de table/colonne sensible multi-tenant.

## Étapes

1. Créer une migration Flyway versionnée sous
   `backend/konselyavisa-api/src/main/resources/db/migration/`
   (prochain `V__` libre). Ne pas utiliser `ddl-auto=update` hors `dev`.
2. Inclure `organization_id` sur toute table métier.
3. Si table sensible (`cases`, `documents`, `orders`, `payments`, ou équivalent) :
   ajouter la **policy RLS dans le même script** que la création/alter.
4. Si données d'identité (passeport, etc.) : colonnes chiffrées pgcrypto ;
   jamais logger la valeur en clair.
5. Ajouter/ajuster un test d'intégration Testcontainers qui exerce le chemin concerné.
6. Résumer : nom du script, tables, policies RLS, besoins de rollback.

## Sortie

```text
## Migration
- file: Vxx__....sql
## RLS
- policies: ...
## Tests
- ...
```
