---
name: ship-feature
description: Ship a KonselyaVisa feature end-to-end — plan with orchestrator, UX brief when screens change, implement backend/frontend, run tester, then reviewer (and security-auditor if sensitive). Use when delivering a multi-layer feature or when the user asks to ship/implement a feature properly.
---

# Ship feature — KonselyaVisa

## Quand l'utiliser

Feature qui touche plus d'une couche (API, UI, tests) ou demande explicite de livrer « dans les règles de l'art ».

## Étapes

1. **Clarifier** le besoin. Lire `docs/PRD_KonselyaVisa_v2_Optimise_CursorAI.md` et,
   si MVP, `docs/audit/07_MVP_COMPLETION_ROADMAP.md` / `docs/audit/06_MISSING_FEATURES.md`.
2. **Planifier** via le subagent `orchestrator` (checklist + délégations).
3. **UX** si la feature touche un écran, un parcours ou une refonte :
   `ux-ui-designer` (brief flux / IA / tokens / a11y) avant l'implémentation UI.
4. **Implémenter**
   - `backend-developer` si API/DB/outbox/paiement
   - `frontend-developer` si portails UI/i18n (après le brief UX le cas échéant)
   - `ux-ui-designer` si la refonte est surtout présentation / tokens / guidelines
   - `catalog-rules` si JSONLogic / procedure_versions
   - `devops-infra` si Compose/CI/n8n
   - Parallèle backend+frontend seulement si fichiers disjoints.
   - Jamais `ux-ui-designer` + `frontend-developer` en parallèle sur les mêmes fichiers.
5. **Tester** via `tester` (suite minimale puis élargir si échec lié).
6. **Review** via `reviewer` (readonly).
7. **Sécurité** via `security-auditor` si auth, paiements, documents, ou données d'identité.
8. **Synthèse** merge-ready : oui seulement si tests verts et zéro Critical.

## Sortie finale attendue

```text
## Résumé feature
## Agents sollicités
## Tests
## Findings restants
## Merge-ready: oui|non
```
