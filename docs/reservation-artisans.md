# Réservation d'artisans par les particuliers

Statut : étape 1 codée (détail ci-dessous), étapes 2 à 4 à faire. Maquettes : https://claude.ai/artifact/WicYEX11tyNZtTTLxMENwj

## Besoin

Un particulier cherche un artisan par métier, lieu et jour, voit les créneaux libres et en réserve un. L'artisan publie ses plages et est alerté par le canal qu'il a choisi.

## Ce qui existe et ce qui manque

| Sujet | Aujourd'hui | À créer |
|---|---|---|
| Comptes | Artisans uniquement (`users`, toujours rattaché à une organisation) | Comptes particuliers dans des tables séparées, ou réservation sans compte par lien reçu par e-mail |
| Rendez-vous | `appointments`, saisis par l'artisan, liés à un client | Demandes de réservation ; à l'acceptation, création du client et du rendez-vous |
| Annuaire | Aucun | Profil public (métiers, zone d'intervention, visibilité activée par l'artisan) |
| Disponibilités | Aucune | Plages hebdomadaires, exceptions, durée de créneau, délai minimum |
| Alertes | Aucun envoi | File d'envoi en base, traitement planifié, préférences par artisan |
| Agendas | Aucun | Connexions Google et Microsoft, jetons chiffrés |

Règles à tenir : un créneau ne peut pas être réservé deux fois (contrainte en base) ; les pages publiques n'exposent que le profil public ; une demande sans réponse expire et libère le créneau.

Nouvelles tables : `public_profiles`, `availability_rules`, `availability_exceptions`, `bookings`, `notification_preferences`, `notification_outbox`, `calendar_connections`.

## Formats

- Particulier : web en priorité, avec une version mobile. Un seul site adaptatif.
- Artisan : mobile.

## Adresse et itinéraire

- Saisie de l'adresse avec suggestions (service de géocodage public français), qui fournit aussi la position pour la recherche par distance.
- Boutons « Waze » et « Google Maps » : de simples liens vers l'application, sans compte à connecter.
  - `https://waze.com/ul?q=<adresse>&navigate=yes`
  - `https://www.google.com/maps/dir/?api=1&destination=<adresse>`
- WhatsApp : un lien `https://wa.me/<numéro>` ouvre la conversation, sans passer par l'API payante.
- L'adresse exacte et le téléphone ne sont montrés à l'artisan qu'après son acceptation.

## Alertes et agendas possibles

| Solution | Intérêt | Limite |
|---|---|---|
| E-mail, avec invitation `.ics` jointe | Simple, fonctionne avec Gmail, Outlook et Apple | Il faut un service d'envoi |
| Notification web (PWA) | Sans coût par message | Sur iPhone, l'application doit être ajoutée à l'écran d'accueil (iOS 16.4 ou plus) |
| SMS | Vu rapidement | Payant à chaque envoi |
| Google Agenda (OAuth) | Lit les créneaux occupés et ajoute les rendez-vous | Vérification de l'application par Google avant ouverture au public |
| Outlook (Microsoft Graph) | Même principe | Inscription de l'application chez Microsoft |
| Lien d'abonnement ICS | Aucun compte à connecter | Lecture seule, mise à jour parfois très lente |
| WhatsApp Business | Canal familier | Payant, messages modèles à faire approuver |

## Application smartphone

Commencer par une PWA (le site actuel, installable). Envelopper ensuite avec Capacitor si une présence sur les stores devient nécessaire.

## Découpage proposé

1. Plages de disponibilité, page de réservation publique propre à chaque artisan (lien à partager), acceptation ou refus, e-mail avec `.ics`.
2. Annuaire : recherche par métier, lieu et jour.
3. Synchronisation Google et Outlook, notifications web.
4. SMS, comptes particuliers complets, avis.

L'étape 1 est utile même avec un seul artisan inscrit. L'annuaire n'a d'intérêt qu'avec assez d'artisans dans une même zone.

## Étape 1 : ce qui est en place

- `/availability` (artisan) : activation, métier, durée, délai minimum, plages hebdomadaires, jours fermés, lien public.
- `/r/:slug` (particulier, sans compte) : créneaux sur 28 jours, adresse avec suggestions, demande.
- `/rdv/:token` : suivi et annulation.
- `/bookings` (artisan) : accepter ou refuser ; après acceptation, Waze, Google Maps, appel, SMS, WhatsApp.
- Une demande sans réponse expire après 24 heures. L'acceptation crée la fiche client et le rendez-vous.
- E-mails avec `.ics` mis en file (`notification_outbox`), envoyés seulement si un serveur SMTP est configuré (voir `.env.example`).

Décisions appliquées : confirmation par l'artisan, pas de compte particulier.

Pas encore fait par rapport aux maquettes : photos jointes, proposition d'un autre créneau, rappel la veille, déplacement d'un rendez-vous, notifications web, SMS, synchronisation d'agenda, distance.

## À décider

- Réservation à confirmer par l'artisan (proposé) ou immédiate.
- Compte obligatoire pour le particulier, ou simple lien par e-mail (proposé).
- Zone et métiers de lancement.
- Fournisseur d'e-mail, puis de SMS.

## Avant ouverture au public

- Vérifier le SIRET et l'assurance des artisans avant de les afficher.
- Information RGPD, consentement, durée de conservation.
- Faire valider les obligations d'une plateforme de mise en relation (critères de classement affichés, conditions d'utilisation).
