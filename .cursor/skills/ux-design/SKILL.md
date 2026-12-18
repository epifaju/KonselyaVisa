---
name: ux-design
description: Run KonselyaVisa UX/UI work — audit, refonte, flows, accessibility, tokens — via ux-ui-designer, without overriding project design sources or colliding with frontend-developer. Use when redesigning portals, reviewing screens, or changing UX guidelines/tokens.
---

# UX design — KonselyaVisa

## Quand l'utiliser

Refonte, audit d'écran, nouveau parcours, accessibilité, hiérarchie visuelle, tokens,
ou toute tâche dont le livrable principal est l'expérience (pas le câblage API).

## Sources (ne pas inverser)

1. PRD `docs/PRD_KonselyaVisa_v2_Optimise_CursorAI.md`
2. `docs/UX_GUIDELINES.md`
3. `docs/DESIGN_TOKENS.md` + `packages/design-tokens`
4. `docs/WHITE_LABEL.md`
5. Code des portails
6. Plugin UI (`ui-ux-pro-max`, `ui-styling`, `design-system`) = aide, jamais override

Interdit : `python .cursor/skills/ui-ux-pro-max/scripts/search.py ... --persist`.

## Étapes

1. **Cadrer** le portail (citoyen vs admin), la persona, l'écran, le hors-scope.
2. **Lire** guidelines, tokens, white-label, puis les fichiers d'écran concernés.
3. **Chercher** dans ui-ux-pro-max avec `python` (Windows), une intention, 2–5 termes :
   - direction d'un écran déjà tokenisé : `--domain ux` / `--domain style`, pas une nouvelle palette ;
   - stack : `--stack shadcn` puis `--stack html-tailwind` si besoin ;
   - ignorer toute reco Phosphor, `font-bold`, couleur hors token, GSAP, `shadcn init`.
4. **Produire** le brief (flux, états, CTA unique, i18n, a11y, fichiers).
5. **Implémenter ou déléguer**
   - présentation / tokens / guidelines / composants UI : `ux-ui-designer` ;
   - API, Query, OIDC, clés i18n, formulaires métier : `frontend-developer` ;
   - les deux : UX d'abord, frontend ensuite ; jamais les mêmes fichiers en parallèle.
6. **Vérifier** le parcours visible ; `tester` rejoue le Playwright minimal si le flux change.
7. **Review** : `reviewer` contrôle guidelines, tokens, i18n, une action primaire, statuts.

## Commandes utiles

```bash
python .cursor/skills/ui-ux-pro-max/scripts/search.py "status anxiety timeline" --domain ux
python .cursor/skills/ui-ux-pro-max/scripts/search.py "dense data table keyboard" --stack shadcn
node frontend/scripts/contrast-audit.mjs
```

## Sortie

Même structure que `.cursor/agents/ux-ui-designer.md` (diagnostic, décisions, handoff, risques).
