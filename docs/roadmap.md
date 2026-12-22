# Roadmap ProPilote

État relevé après la première livraison et l'ajout du panneau d'administration. Les cases cochées correspondent à du code présent ; elles ne garantissent pas encore un parcours complet testé avec PostgreSQL.

## Livré

- [x] Monorepo Angular / Spring Boot, configuration locale, PostgreSQL 19 et migration Flyway initiale.
- [x] Schéma SQL des entités des pôles A et B, avec `organization_id`, contraintes, index et clés étrangères composées.
- [x] Inscription, connexion, JWT court, refresh token rotatif, déconnexion et BCrypt.
- [x] Filtrage des devis par organisation et vérification de leur feature flag.
- [x] Devis brouillon : création et édition des lignes, numérotation par organisation, calculs HT/TVA/TTC, liste, détail API et proposition MOCK depuis une note.
- [x] Dictée par reconnaissance vocale du navigateur lorsqu'elle est disponible.
- [x] Shell Angular mobile, tableau de bord minimal, authentification et panneau administrateur `OWNER`.
- [x] Administration initiale : lecture de l'équipe et du quota IA, création d'un compte `TECH`, activation du module devis, journal d'audit de ces actions.
- [x] Création/liste de clients, chantiers, rendez-vous et articles de stock ; mouvements simples et alerte de seuil bas.
- [x] Export PDF simple des devis, journal d'export et transitions de statut contrôlées.
- [x] Première gestion des échéances d'entretien et des paiements à suivre : création, liste et changement de statut, avec écran mobile et droits `OWNER` sur les paiements.
- [x] Programmation des relances de devis J+4/J+10/J+21 si le client a consenti, puis annulation lors d'une réponse au devis. Les échéances sont visibles dans l'écran Rappels.
- [x] Journal manuel des appels manqués : numéro, date, client facultatif, note/transcription et résumé.
- [x] Stockage authentifié des PDF/JPEG/PNG avec contrôle du contenu, limite de taille, chemin par organisation et audit du téléchargement.
- [x] Tickets matériaux : dépôt du fichier, montant facultatif, chantier facultatif et consultation des tickets.
- [x] Pré-diagnostic public : lien aléatoire valable 48 heures et à usage unique, description, 1 à 3 photos, consultation par l'organisation.
- [x] Dossiers PDF/CCTP : dépôt d'un PDF rattaché au chantier, extraction de texte, synthèse structurée de démonstration et quota IA par organisation.
- [x] PV de réception : checklist, jusqu'à trois photos, signature canvas et export PDF authentifié.
- [x] Navigation smartphone : barre basse avec icônes sous 640 px, menu complet et actions rapides en feuilles tactiles, marges de sécurité système.

## Réservation en ligne

- [x] Disponibilités, réservation publique, annuaire, comptes particuliers, photos, déplacement, autre créneau, rappels, avis.
- [x] Canaux e-mail, SMS, notification et agendas Google/Outlook codés, testés avec un serveur simulé.
- [ ] Configurer et essayer les vrais services (SMTP, Brevo, Google, Microsoft, notifications sur téléphone).
- [ ] Vérifier le SIRET et l'assurance avant inscription à l'annuaire, modérer les avis, faire valider les obligations de plateforme et l'information RGPD.
- [ ] Vérification d'e-mail et mot de passe oublié pour les particuliers.

## Journal d'activité et abonnement

- [x] Toutes les actions réussies tracées (pro, client, automatique), filtres par origine, fonctionnalité et période, export CSV. Route à ajouter au catalogue de `ActivityLog` à chaque nouvelle fonction.
- [x] Vue de toutes les entreprises pour l'exploitant : `PLATFORM_ADMIN_EMAILS` (comptes existants au démarrage).
- [x] Abonnement Stripe (paiement, portail, webhook signé), testé avec un serveur simulé.
- [ ] Créer le compte Stripe, fixer le tarif, essayer avec les clés de test (`STRIPE_*`).
- [ ] Décider de l'essai gratuit et de ce qui est bloqué sans abonnement (rien aujourd'hui).
- [ ] Choisir la durée de conservation du journal (aucune purge aujourd'hui).

## P0 — Rendre le socle fiable avant de l'étendre

- [ ] Terminer les tests de bout en bout avec le front et automatiser les vérifications. Un test API réel avec PostgreSQL 19 isolé a validé migration, inscription, clients, devis, PDF, isolation entre deux organisations, stock, planning et refus d'accès admin pour `TECH`.
- [ ] Étendre les tests d'intégration PostgreSQL (rôles, contraintes SQL, refresh tokens concurrents, autres modules). L'isolation entre organisations (clients, chantiers, devis), le refus d'accès admin à `TECH`, l'usage unique du refresh token et le contenu du PDF sont couverts.
- [ ] Compléter la validation des champs et les erreurs métier, puis traiter les collisions d'e-mail sans erreur 500.
- [ ] Mettre une limitation de débit partagée en production, avec protection de la connexion par compte et IP. Le filtre actuel est en mémoire par instance.
- [ ] Ajouter une vraie procédure de mot de passe oublié : jeton à durée courte, envoi d'e-mail et révocation des sessions.
- [ ] Finaliser le panneau administrateur : invitation d'équipe et définition du mot de passe par le technicien, désactivation de compte, transfert de propriété, profil de l'organisation et audit détaillé.
- [ ] Remplacer la dictée dépendante du navigateur par un service de transcription maîtrisé, avec consentement et gestion des fichiers audio.
- [ ] Compléter le stockage : suppression, nettoyage des fichiers orphelins, quotas d'espace et tests automatisés. L'upload/téléchargement authentifié avec validation de contenu et isolation par organisation est disponible.
- [ ] Déployer le front et l'API sous HTTPS ; gérer secrets, sauvegardes, observabilité et paramètres de production.

## P1 — Finir le module pilote Devis

- [x] Tableau de bord des actions à traiter, guide de démarrage, administration en onglets.
- [x] Logo sur les devis et exemplaire figé à l'envoi (les devis envoyés avant cette version sont encore régénérés).
- [ ] Ajouter la suppression/anonymisation des clients (durée de conservation des devis à décider avant). Création, modification et recherche des clients et chantiers sont disponibles.
- [x] Édition des devis brouillons et des lignes, calculs HT/TVA/TTC et numérotation par organisation.
- [ ] Faire vérifier les mentions des devis avant une utilisation commerciale. Les coordonnées, le SIRET, la TVA, l'assurance, la validité et les conditions de paiement se saisissent dans Administration et apparaissent sur le PDF.
- [ ] Ajouter un aperçu du PDF avant envoi.
- [x] Cycle de statuts : brouillon, envoyé, accepté, refusé ; contrôles de transition.
- [ ] Extraction IA réelle avec sortie JSON validée côté serveur, gestion des erreurs et des quotas.
- [ ] États vide, chargement, erreur et accessibilité WCAG AA vérifiés sur tous les écrans du pilote.

## P2 — Modules Pôle A

- [ ] Ajouter vision IA, résumé et matériel probable au pré-diagnostic. Le lien public temporaire, la description et les photos sont disponibles.
- [ ] Compléter le planning : vue jour/semaine, filtres secteur, modification et rappels. La création, la liste et la mise à jour de statut API sont disponibles.
- [ ] Ajouter l'envoi réel, les modèles de messages, le journal et l'opt-out aux relances de devis. La programmation J+4/J+10/J+21 avec consentement et arrêt après réponse est disponible.
- [ ] Ajouter l'import audio, la transcription automatique et la conversion rapide en client/RDV. La saisie et la consultation manuelles sont disponibles.

## P3 — Modules Pôle B

- [ ] Ajouter OCR/vision et extraction du ticket. Le dépôt de photo/PDF et le rattachement au chantier sont disponibles.
- [ ] Compléter le stock : transfert entre emplacements, historique des mouvements, rattachement chantier dans l'interface et notifications. Articles, mouvements simples et seuil bas sont disponibles.
- [ ] Brancher une IA réelle et valider le contenu métier du résumé CCTP. L'extraction du PDF et la synthèse structurée `MOCK` sont disponibles.
- [ ] Finaliser le PV mobile : gestion des brouillons, preuve de consentement du signataire, présentation du PDF et contrôle métier. Checklist, photos, signature et export PDF sont disponibles.
- [ ] Automatiser les entretiens annuels et les échéances récurrentes ; la saisie et le suivi manuel sont disponibles.
- [ ] Compléter les relances d'impayés : modèles gradués, envoi, consentement et journal des communications. Le suivi manuel des montants et statuts est disponible.

## P4 — Exploitation et conformité

- [ ] Gestion du consentement/opt-out des relances, suppression ou anonymisation client et politique de conservation des données.
- [ ] Chiffrement ou masquage des secrets et clés API, revue OWASP, contrôle des autorisations sur tous les endpoints.
- [ ] Intégration fournisseur d'e-mail/SMS/IA, coûts et quotas par organisation, supervision des tâches différées.
- [ ] Compléter les tests de parcours mobile avec de vraies données, les tests bureau, performance, sauvegarde/restauration et procédure de mise en production. Un contrôle navigateur automatisé vérifie déjà les écrans principaux à 360 et 390 px, les feuilles de menu et l'absence de débordement horizontal.

Le développement des modules P2/P3 a été autorisé après la première livraison.
