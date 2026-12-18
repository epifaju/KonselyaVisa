# Runbook — violation de données (72 heures)

Procédure opérateur. Aucune donnée réelle, aucun journal de production.

## Responsable

Le **délégué à la protection des données de l’organisation cliente** (responsable de traitement) décide de la notification. L’opérateur plateforme (sous-traitant) fournit les preuves techniques et n’envoie pas la notification à la place du responsable, sauf mandat écrit.

Rôle applicatif pour extraire les preuves : `SUPERVISOR`, `BUSINESS_ADMIN` ou `PLATFORM_ADMIN` de l’organisation concernée.

## Délai

Horloge : prise de connaissance par le responsable ou l’opérateur.

- T0 : consigner l’heure UTC de prise de connaissance, l’organisation, le périmètre suspecté (sans copier de pièce d’identité).
- T0 + 24 h : extraire les preuves listées ci-dessous.
- T0 + 72 h : le responsable notifie l’autorité compétente et, si le risque est élevé, les personnes concernées.

## Preuves à extraire (sans données d’identité)

Toutes les lectures passent par l’API Spring, jamais par un accès direct n8n à PostgreSQL.

1. **Journal d’audit** — `GET /api/v1/audit-logs`  
   Actions : `CASE_VIEWED`, `DOCUMENT_DOWNLOADED`, `DOCUMENT_REVIEWED`, `PAYMENT_CONFIRMED`.  
   Colonnes utiles : `createdAt`, `actorSubject`, `action`, `resourceType`, `resourceId`, `details` (identifiants et `message_key` uniquement).
2. **Accès documents** — table `document_access_logs` (téléchargements). Extraire `document_id`, `accessed_by`, `created_at`. Ne pas joindre le contenu MinIO ni les champs extraits.
3. **Outbox métier** — événements `CASE_CREATED`, `DOCUMENT_UPLOADED`, `PAYMENT_COMPLETED`, `CORRECTION_REQUESTED`, `CASE_COMPLETED`, `DATA_DELETION_COMPLETED`. Vérifier l’absence de numéro de pièce dans le payload.
4. **DPA actif** — `GET /api/v1/organizations/me/dpa` : version, durée, responsable.

Ne pas exporter `applicant_facts`, `extracted_fields_cipher` déchiffré, ni un fichier de pièce dans le dossier d’incident.

## Requêtes SQL de contrôle (environnement d’exercice uniquement)

À exécuter avec un compte lecture, filtre organisation, jamais en collant un résultat nominatif dans un ticket.

```sql
-- Volume d’audit sur la fenêtre d’incident (remplacer les paramètres)
SELECT action, COUNT(*)
FROM audit_logs
WHERE organization_id = :organization_id
  AND created_at >= :from_utc
  AND created_at < :to_utc
GROUP BY action;

-- Téléchargements de pièces sur la même fenêtre
SELECT document_id, accessed_by, created_at
FROM document_access_logs
WHERE organization_id = :organization_id
  AND created_at >= :from_utc
  AND created_at < :to_utc
ORDER BY created_at;
```

Si une ligne d’audit contient une clé interdite (`passportNumber`, `extractedFields`), traiter cela comme un incident distinct de journalisation.

## Ce que n8n ne fait pas

n8n n’évalue pas s’il faut notifier, ni le délai de 72 h. Il peut seulement relayer un e-mail déjà décidé par un humain ou un événement outbox sans donnée d’identité.
