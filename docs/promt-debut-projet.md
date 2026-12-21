Tu es un architecte logiciel senior full-stack et expert sécurité (OWASP).
Construis la base complète et modulaire d'un SaaS B2B pour artisans (plombiers, électriciens, peintres, couvreurs, chauffagistes, etc.) combinant les Pôles A (Vente & Planning) et B (Chantier, Stock & Paperasse), avec une approche "1 socle commun, modules activables par feature flags".

### 1. Stack technique imposée
- Frontend : Angular (standalone components, Signals, Reactive Forms, mobile-first, utilisable d'une main sur chantier) + Tailwind CSS.
- Backend : Spring Boot (Java 21+), Spring Web, Spring Security, Spring Data JPA, Bean Validation (`jakarta.validation`), SpringDoc OpenAPI (Swagger).
- Base de données : PostgreSQL 19 (UUID natifs, `TIMESTAMPTZ`, index composites, contraintes CHECK/FK).
- Migrations SQL : Flyway (`src/main/resources/db/migration/V1__init.sql`).
- Stockage fichiers (photos, PDF, notes vocales) : interface `StorageService` abstraite avec implémentation locale `./uploads` (prête pour S3/R2).
- Orchestration IA : service dédié `AiOrchestratorService` (transcription vocale, vision, extraction JSON stricte, résumé PDF) avec mode `MOCK` activable par variable d'environnement et quotas par organisation.
- Qualité & Dev : Docker Compose pour PostgreSQL 19 local, variables d'environnement via `.env.example`, tests unitaires/d'intégration de base.

### 2. Authentification, multi-tenant & sécurité (obligatoires)
- Multi-tenant strict : chaque table métier porte `organization_id` NOT NULL. Aucun accès cross-tenant possible (vérification systématique côté service + filtres/contrôles d'appartenance).
- Authentification :
  - Inscription (création `organization` + `user` `OWNER` + `feature_flags` par défaut) et connexion (`POST /api/auth/login`).
  - Access Token JWT court (ex. 15 min) en mémoire/header `Authorization: Bearer` + Refresh Token rotatif stocké en cookie `HttpOnly; Secure; SameSite=Strict` (révocation en base via `refresh_tokens`).
  - Hachage mots de passe avec `BCrypt` (ou `Argon2`).
  - Rôles : `OWNER` (gestion équipe, modules, facturation/paramètres), `TECH` (terrain : RDV, stock, PV, tickets, devis brouillon).
  - Guards Angular (`authGuard`, `roleGuard`, `featureFlagGuard`) + intercepteur HTTP (refresh automatique + gestion 401/403).
- Sécurité applicative :
  - CORS strictement configuré sur l'origine du front.
  - Rate limiting / protection brute-force sur `/api/auth/**` et sur les liens publics de pré-diagnostic.
  - Validation stricte des uploads (types MIME réels, taille max, noms de fichiers assainis, chemin hors webroot, accès authentifié ou token signé court pour les liens clients).
  - Gestion centralisée des erreurs (`@ControllerAdvice` / ProblemDetail RFC 7807) sans fuite de stacktrace.
  - Journalisation d'audit (`audit_logs`) pour actions sensibles (connexion, export PDF, changement de rôle/feature flags).
  - RGPD de base : consentement/opt-out sur relances, suppression/anonymisation client, chiffrement ou masquage des secrets/clés API.

### 3. Périmètre fonctionnel (Pôles A & B)
- Socle : `organizations`, `users`, `refresh_tokens`, `organization_feature_flags`, `customers`, `jobs`, `messages_log`, `audit_logs`.
- Pôle A (Vente & Planning) :
  1. Devis par note vocale / texte (`quotes`, `quote_items`) → extraction lignes + génération PDF.
  2. Pré-diagnostic photo client (`pre_diagnostics`) → lien public à token + upload 1–3 photos + résumé IA & matériel probable.
  3. Planning & RDV (`appointments`) → vue jour/semaine + zone (CP/ville) + statuts + rappels.
  4. Relanceur de devis (`follow_ups`) → séquences J+4 / J+10 / J+21 stoppées si `ACCEPTED` / `REJECTED`.
  5. Journal appels manqués (`missed_calls`) → transcription/résumé + conversion rapide en client/RDV.
- Pôle B (Chantier, Stock & Paperasse) :
  6. Scanner tickets matériaux (`material_receipts`) → OCR/vision + rattachement chantier.
  7. Stock Camion & Dépôt (`inventory_items`, `inventory_movements`) → emplacements `TRUCK` / `DEPOT` + alertes seuil bas.
  8. Traducteur dossiers/CCTP (`document_summaries`) → synthèse structurée PDF.
  9. PV de réception mobile (`handover_reports`) → check-list, photos, signature canvas, PDF.
  10. Entretiens annuels (`maintenance_reminders`) → échéances récurrentes (ex. +11 mois).
  11. Litiges & impayés (`payment_reminders`) → modèles de relances graduées.

### 4. Écrans & parcours UX attendus (Angular mobile-first)
- Auth : `/login`, `/register`, `/forgot-password` (UI épurée, gros boutons tactiles).
- Shell principal : barre de navigation basse sur mobile + sidebar sur desktop, sélecteur rapide « + Action » (Nouveau devis vocal, Scanner ticket, Mouvement stock, Nouveau RDV).
- `/dashboard` : KPIs du jour (RDV, devis en attente, alertes stock, relances).
- `/quotes` & `/quotes/new` : dictée/texte, édition lignes, aperçu/téléchargement PDF, statut relances.
- `/appointments` : agenda par jour + filtre secteur/CP + fiche client & pré-diagnostic.
- `/p/:token` (route publique) : formulaire client léger (3 photos + description) pour pré-diagnostic.
- `/inventory` : onglets Camion / Dépôt, ajout rapide +/-, alerte seuil bas, import ticket.
- `/jobs/:id` : détail chantier, tickets rattachés, documents/CCTP, PV de réception avec signature.
- `/reminders` : entretiens annuels + litiges/impayés.
- `/settings` : profil artisan, équipe (`OWNER`/`TECH`), activation des modules (feature flags), quotas IA.

### 5. Méthode de livraison (ne pas tout déverser en vrac)
Procède en 4 étapes :
1. Arborescence complète du monorepo (`/backend`, `/frontend`, `docker-compose.yml`).
2. Script Flyway `V1__init.sql` complet pour PostgreSQL 19 (tables, FK, CHECK, index).
3. Spécification des endpoints REST principaux + contrat DTO + architecture sécurité/auth.
4. Squelette de code exécutable pour Auth + Multi-tenant + Shell Angular + 1 module pilote (Devis vocal/texte).

Attends ma validation explicite avant d'écrire les fichiers des modules secondaires (Stock, RDV, PV, CCTP, Litiges).


### 4 bis. Direction visuelle (obligatoire)

Le design est « Bleu Électrique » : clair, net, style SaaS moderne. Applique-le à tous les écrans, composants et états (vide, chargement, erreur). Ne propose aucune autre palette ni police.

**Tokens Tailwind (à définir dans `tailwind.config.js`, à utiliser uniquement via ces noms)**
- `bg` : `#f4f7fb` (fond d'écran)
- `card` : `#ffffff` (cartes, champs, barres)
- `ink` : `#0b1a33` (texte principal)
- `mute` : `#5a6b85` (texte secondaire, libellés, placeholders lisibles)
- `line` : `#e1e8f3` (bordures et séparateurs)
- `brand` : `#2563eb` (action principale, liens, état actif)
- `brand-ink` : `#1d4ed8` (état pressé / hover de `brand`)
- `brand-soft` : `#60a5fa` (décor uniquement, jamais de texte sur fond blanc)
- `danger` : `#dc2626` (erreurs et suppressions uniquement)
- Police : `Inter` (fallback `system-ui, sans-serif`)
- Rayon des cartes : `16px` (`rounded-2xl`) ; boutons et champs : `rounded-2xl`
- Hauteur minimale tactile : `56px` (`min-h-14`) pour tous les boutons, champs et lignes cliquables

**Composants**
- Bouton principal : `w-full min-h-14 rounded-2xl bg-brand text-white font-semibold text-base active:bg-brand-ink`. Une seule action principale par écran, en pleine largeur, en bas de l'écran.
- Bouton secondaire : `w-full min-h-14 rounded-2xl bg-card text-brand border border-line font-semibold`.
- Bouton destructif : texte `danger` sur fond `card`, jamais en plein rouge.
- Carte : `rounded-2xl bg-card border border-line p-4`, sans ombre forte.
- Carte KPI : chiffre en `text-3xl font-bold text-ink`, libellé en `text-sm text-mute`.
- Ligne de RDV : `rounded-2xl bg-card border border-line p-3 flex justify-between`, heure en `text-brand font-semibold`.
- Champ de formulaire : `min-h-14 w-full rounded-2xl border border-line bg-card px-4 text-ink focus:ring-2 focus:ring-brand`. Le label est toujours visible au-dessus du champ, jamais seulement en placeholder.
- Navigation basse (mobile) : `fixed bottom-0 inset-x-0 bg-card border-t border-line pb-[env(safe-area-inset-bottom)]`, 4 à 5 entrées, icône + libellé, entrée active en `brand`.
- Bouton « + Action » : bouton `brand` circulaire flottant au-dessus de la navigation basse, qui ouvre une feuille de bas d'écran (Nouveau devis vocal, Scanner ticket, Mouvement stock, Nouveau RDV).

**Règles**
- Contraste minimal WCAG AA sur tous les textes. Le texte blanc n'est autorisé que sur `brand` ou `brand-ink`.
- Mobile-first : l'écran est conçu à 360px de large, puis étendu en sidebar à partir de `lg`. Tout doit être utilisable d'une main, avec les actions dans la moitié basse de l'écran.
- Aucun dégradé, aucune ombre portée lourde, aucune icône décorative sans libellé.
- Les erreurs s'affichent sous le champ concerné, en `danger`, avec un texte d'aide explicite ; jamais uniquement par la couleur.
- Les états vides affichent un message court et un bouton principal pour agir.
- Les titres de page sont en `text-2xl font-bold text-ink`, les sous-titres en `text-sm text-mute`.
- Ne jamais utiliser `brand-soft` pour du texte ou une action.
