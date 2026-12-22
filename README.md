# ProPilote

Monorepo de départ pour le SaaS artisans. La première livraison comprend le schéma des pôles A et B, l'authentification, l'isolation des devis par organisation et un front Angular mobile.

## Arborescence

- `backend/` : API Spring Boot, sécurité, Flyway, devis, stockage local, service IA en mode MOCK.
- `frontend/` : Angular standalone, Signals, Reactive Forms, Tailwind.
- `docs/` : cadrage initial et contrat API.
- `docs/roadmap.md` : état et prochaines étapes classées par priorité.
- `docker-compose.yml` : PostgreSQL 19 local.

## Démarrage

Prérequis : Java 21, Maven 3.9+, Node 24, npm et Docker Compose.

1. Copier `.env.example` vers `.env` et remplacer les secrets. Charger ces variables dans le shell utilisé pour lancer l'API.
2. `docker compose up -d`
3. Dans `backend/` : `mvn spring-boot:run`
4. Dans `frontend/` : `npm ci`, puis `npm start`
5. Ouvrir `http://localhost:4200/register` ; Swagger est disponible sur `http://localhost:8080/swagger-ui/index.html`.

Sur ce poste Windows, `./scripts/restart-backend.ps1` reconstruit le JAR, lit le `.env` local, redémarre le backend en arrière-plan et vérifie `/actuator/health`.

Le front est conçu pour téléphone : navigation basse à icônes sous 640 px, menu complet et bouton `+` pour les actions rapides. `npm run test:mobile` vérifie les principaux écrans à 360 et 390 px avec Edge en mode headless ; `PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH` permet de choisir un autre navigateur Chromium.

`mvn test` lance les tests unitaires. Les tests d'intégration de l'API ne s'exécutent que si `TEST_DB_URL` et `TEST_DB_USER` (et au besoin `TEST_DB_PASSWORD`) désignent une base PostgreSQL **jetable** : ils y écrivent des données.

Le cookie de rafraîchissement doit être `Secure=true` en production derrière HTTPS. Le proxy Angular évite de placer l'API sur une origine différente en développement.

## État de cette livraison

Inscription et connexion, JWT de 15 minutes, rafraîchissement rotatif, déconnexion, quotas IA MOCK et devis brouillon sont codés. La dictée utilise l'API de reconnaissance vocale du navigateur lorsqu'elle est disponible. Le devis possède un export PDF simple et un cycle de statuts. Le panneau `/settings` permet au propriétaire de voir l'équipe, le quota IA, d'ajouter un technicien et d'activer les modules disponibles. Tous les modules du cadrage ont désormais un premier parcours, y compris les PV de réception avec checklist, photos, signature et PDF. Les relances de devis sont programmées après consentement, sans envoi automatique. Le stockage authentifié accepte PDF/JPEG/PNG ; l'OCR, la vision IA réelle, l'envoi de messages et la récupération de mot de passe restent à développer. La [roadmap](docs/roadmap.md) détaille les fonctions à compléter avant une mise en production.

La limitation de débit en mémoire protège un processus unique ; un déploiement multi-instance doit employer un stockage partagé. Les secrets doivent être fournis par l'environnement de production.
