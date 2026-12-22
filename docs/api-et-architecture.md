# API et architecture — étape 3

## Authentification et sécurité

`POST /api/auth/register` accepte `{organizationName,displayName,email,password}` et crée dans une transaction l'organisation, le propriétaire et les 11 indicateurs. `QUOTES` est actif par défaut. Réponse : `{accessToken,userId,organizationId,role}` avec cookie `refresh_token` HttpOnly, SameSite Strict, Secure selon l'environnement.

`POST /api/auth/login` accepte `{email,password}` et retourne la même réponse. `POST /api/auth/refresh` lit le cookie, révoque l'ancien jeton et remet un nouveau couple. `POST /api/auth/logout` révoque le jeton et efface le cookie. Le mot de passe est haché par BCrypt. Le jeton d'accès expire après 15 minutes et porte l'utilisateur, l'organisation et le rôle. Le filtre vérifie que le compte et son rôle existent encore en base.

Les erreurs de validation et métier utilisent `ProblemDetail`. Le CORS accepte uniquement `FRONTEND_ORIGIN`. Une limite simple de 20 requêtes par minute par IP et chemin couvre l'authentification et les futures routes publiques. En production, la limite doit être partagée entre instances et renforcée pour la connexion par compte.

## Devis pilote

Tous les endpoints suivants nécessitent `Authorization: Bearer <token>` et le feature flag `QUOTES`.

| Méthode | Route | Entrée | Sortie |
| --- | --- | --- | --- |
| GET | `/api/features` | — | `[{feature,enabled}]` |
| GET | `/api/quotes` | — | Liste limitée à 100 devis de l'organisation |
| POST | `/api/quotes` | `{title,sourceText,customerId?,jobId?,vatRate?,items:[{description,quantity,unitPrice}]}` | Devis créé avec `number`, `totalAmount` (HT), `vatAmount`, `totalIncl` (TTC) et lignes |
| GET | `/api/quotes/{id}` | UUID | Devis et lignes |
| PUT | `/api/quotes/{id}` | Même corps que la création | Brouillon modifié avec lignes et totaux recalculés |
| POST | `/api/quotes/extract` | `{text}` | JSON MOCK de lignes à relire |
| GET | `/api/quotes/{id}/pdf` | UUID | PDF simple du devis, avec audit |
| PATCH | `/api/quotes/{id}/status` | `{status}` | Devis avec nouveau statut |

Les identifiants `customerId` et `jobId` sont vérifiés dans l'organisation, et le chantier doit correspondre au client si les deux sont fournis. Les requêtes SQL des devis filtrent par `organization_id`. Les clés étrangères composées du schéma assurent aussi cette appartenance en base. La migration V3 attribue un numéro séquentiel propre à chaque organisation et ajoute le taux de TVA et les totaux. Chaque ligne est arrondie au centime avant addition ; la TVA est calculée sur le total HT. Seuls les devis `DRAFT` sont modifiables. Les transitions autorisées sont `DRAFT → SENT → ACCEPTED/REJECTED` ; l'acceptation ou le refus annule les relances en attente.

## Clients, chantiers, planning et stock

Les routes `GET/POST /api/customers`, `GET /api/customers/{id}`, `GET/POST /api/jobs`, `GET /api/jobs/{id}`, `GET/POST /api/appointments`, `PATCH /api/appointments/{id}`, `GET/POST /api/inventory/items` et `POST /api/inventory/items/{id}/movements` sont implémentées. Planning et stock requièrent un feature flag actif. Les écritures vérifient l'appartenance des références liées.

## Rappels d'entretien et suivi des paiements

`GET/POST /api/maintenance-reminders` et `PATCH /api/maintenance-reminders/{id}` gèrent les échéances d'entretien. `GET/POST /api/payment-reminders` et `PATCH /api/payment-reminders/{id}` gèrent les paiements à suivre. Ces derniers sont réservés au rôle `OWNER`. Chaque route vérifie le feature flag associé et l'organisation. Les statuts sont saisis manuellement ; aucun message n'est envoyé automatiquement à ce stade.

`GET /api/follow-ups` retourne les relances de devis programmées. Lorsque `FOLLOW_UPS` est activé, le passage d'un devis à `SENT` crée les échéances J+4, J+10 et J+21 seulement si son client a donné son consentement. Le passage à `ACCEPTED` ou `REJECTED` annule les échéances encore en attente. Aucun message n'est envoyé par cette programmation.

`GET/POST /api/missed-calls` gèrent le journal manuel des appels manqués. L'organisation et le flag `MISSED_CALLS` sont contrôlés, et le client facultatif doit appartenir à l'organisation. L'import audio et la transcription automatique restent à intégrer.

## Fichiers et tickets matériaux

`POST /api/files` reçoit un multipart `file` (PDF/JPEG/PNG, 10 Mo maximum) et retourne `{id,mimeType,sizeBytes}`. `GET /api/files/{id}` télécharge le fichier pour l'organisation authentifiée et écrit un audit. Le type est déterminé par le contenu et le fichier est analysé avant stockage. La migration V2 crée `stored_files` pour séparer l'identifiant public du chemin local.

`GET/POST /api/material-receipts` enregistrent et listent les tickets. La création accepte `{fileId,jobId?,totalAmount?}` ; le fichier et le chantier sont vérifiés dans l'organisation. L'OCR reste à intégrer.

## Pré-diagnostic public

`POST /api/pre-diagnostics` crée un lien `/p/{token}` valable 48 heures ; `GET /api/pre-diagnostics` liste les demandes de l'organisation. La route publique `GET /api/public/pre-diagnostics/{token}` indique si le lien est encore disponible. `POST /api/public/pre-diagnostics/{token}` reçoit une description et 1 à 3 photos JPEG/PNG, puis invalide le lien. `GET /api/pre-diagnostics/{id}/photos/{index}` permet à l'organisation authentifiée de télécharger ses photos. Seul le hachage du jeton est conservé en base ; la vision et le résumé IA restent à intégrer.

## Dossiers PDF / CCTP

`GET/POST /api/document-summaries` listent et créent les dossiers. La création accepte `{jobId,fileId}`, vérifie le chantier et le PDF dans l'organisation, extrait le texte et enregistre une synthèse JSON en mode `MOCK`. Le quota IA mensuel est appliqué. Un fournisseur IA réel et la vérification métier des synthèses restent à intégrer.

## PV de réception

`GET/POST /api/handover-reports` listent et créent les PV avec `{jobId,checklist,photoFileIds}`. `POST /api/handover-reports/{id}/sign` reçoit `{signatureFileId}` ; la signature ne peut être enregistrée qu'une fois. `GET /api/handover-reports/{id}/pdf` produit le PDF signé, avec checklist, signature et photos, et écrit un audit. Les images, le chantier et le PV sont contrôlés dans l'organisation. L'interface `/handovers` capture la signature sur un canvas tactile.

## Administration (`OWNER`)

| Méthode | Route | Entrée | Sortie |
| --- | --- | --- | --- |
| GET | `/api/admin` | — | `{organizationName,aiMonthlyQuota,aiUsed,members,modules}` |
| POST | `/api/admin/members` | `{displayName,email,password}` | Compte `TECH` créé dans l'organisation |
| PUT | `/api/admin/features/QUOTES` | `{enabled}` | État du module devis |

Le rôle est vérifié côté serveur et chaque requête utilise l'organisation du JWT. L'interface `/settings` n'affiche pas de commande d'activation pour les modules sans implémentation. La gestion du quota IA est en lecture seule : un propriétaire ne peut pas augmenter lui-même un plafond lié à l'offre commerciale.

## Contrats proposés pour les modules suivants

Les routes ci-dessous restent une spécification lorsqu'elles ne sont pas listées dans la section précédente.

| Module | Endpoints principaux | DTO principal |
| --- | --- | --- |
| Clients et chantiers | `GET/POST /api/customers`, `GET/POST /api/jobs`, `GET /api/jobs/{id}` | `Customer{id,name,email,phone,postcode,city,followUpConsent}` ; `Job{id,customerId,title,status,address}` |
| Pré-diagnostic | `POST /api/pre-diagnostics`, `POST /api/public/pre-diagnostics/{token}`, `GET /api/pre-diagnostics/{id}` | `PreDiagnostic{customerId?,jobId?,description,photoIds[],aiSummary}` |
| Planning | `GET/POST /api/appointments`, `PATCH /api/appointments/{id}` | `Appointment{customerId,jobId?,startsAt,endsAt,postcode,city,status}` |
| Relances devis | `GET /api/follow-ups`, `PATCH /api/follow-ups/{id}` | `FollowUp{quoteId,customerId,dueAt,stepDays,status}` |
| Appels manqués | `GET/POST /api/missed-calls` | `MissedCall{callerPhone,calledAt,transcription,summary}` |
| Tickets | `POST /api/material-receipts`, `GET /api/jobs/{id}/receipts` | `MaterialReceipt{jobId?,fileId,extractedData,totalAmount}` |
| Stock | `GET/POST /api/inventory/items`, `POST /api/inventory/movements` | `InventoryItem{name,sku,location,quantity,lowStockThreshold}` ; `Movement{itemId,jobId?,delta}` |
| CCTP | `POST /api/document-summaries`, `GET /api/document-summaries/{id}` | `DocumentSummary{jobId,fileId,summary}` |
| PV | `POST /api/handover-reports`, `POST /api/handover-reports/{id}/sign` | `HandoverReport{jobId,checklist,photoIds,signatureId}` |
| Entretien | `GET/POST /api/maintenance-reminders` | `MaintenanceReminder{customerId,jobId?,dueAt,recurrenceMonths,status}` |
| Impayés | `GET/POST /api/payment-reminders` | `PaymentReminder{customerId,quoteId?,amountDue,dueAt,level,status}` |

Chaque service futur doit recevoir l'organisation depuis le contexte authentifié, filtrer toutes les lectures et écritures par cet identifiant et contrôler le flag avant l'accès. Les routes publiques utilisent uniquement un jeton aléatoire haché en base, avec expiration, limitation de débit et accès restreint au pré-diagnostic associé.

## Profil d'entreprise, clients et chantiers

- `GET/PUT /api/admin/profile` (`OWNER`) : coordonnées et mentions reprises sur le PDF des devis.
- `GET /api/customers?q=` : recherche ; `PUT /api/customers/{id}` : modification (retirer le consentement annule les relances en attente).
- `PUT /api/jobs/{id}` : `{title,address,status}`, statut `OPEN`, `IN_PROGRESS`, `DONE` ou `CANCELLED`.
