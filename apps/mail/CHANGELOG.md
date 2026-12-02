# Journal des versions

Toutes les évolutions notables de Wouah Mail. Format inspiré de
[Keep a Changelog](https://keepachangelog.com/fr/1.1.0/).

## [Non publié]

### Ajouté

- **Application** : parcours complet câblé sur `MailService`: réception
  (conversations groupées en fils), conversation, nouveau message, recherche,
  paramètres, connexion (démo + Gmail OAuth2), onboarding.
- **Recherche plein texte** FTS5 (objet, expéditeur, contenu), requête assainie.
- **Règles de notification** par expéditeur / domaine / objet : sonnerie et
  vibration configurables, activables, avec écoute de test.
- **Sons personnalisés** embarqués (`soft`, `chime`, `urgent`) déclarés dans le
  config plugin `expo-notifications`.
- **Synchronisation d'arrière-plan** périodique (`expo-background-task`) et écran
  d'aide à la fiabilité (notifications, batterie).
- **Verrouillage biométrique** (Face ID / empreinte) activable dans les
  paramètres.
- **Paramètres applicatifs** persistés (`app_settings`) : contenu des
  notifications, thème, verrou biométrique, heures calmes (domaine).
- **Gestion des comptes** : connexion Gmail OAuth2 (jetons dans le stockage
  sécurisé, adresse résolue via l'endpoint userinfo) et retrait d'un compte avec
  confirmation. La synchro IMAP native reste à brancher.

### Modifié

- Couche d'état : contexte React (`AppProvider` + `useServiceQuery`) au lieu d'un
  store maison redondant.
- Design system : composant `Chips` partagé, thèmes clair/sombre centralisés et
  réellement appliqués selon la préférence utilisateur (plus seulement le
  système).
- Nettoyage du gabarit Expo inutilisé et de `expo-audio` (non utilisé).

### Sécurité

- Les secrets (jetons OAuth, mots de passe) vivent dans `expo-secure-store`,
  jamais dans SQLite.

## [1.0.1] - 2026-11-30

### Ajouté

- **Gmail instantané** : les nouveaux mails arrivent par notification push
  (Gmail `users.watch`, relais Pub/Sub vers FCM), y compris app fermée.
- **Changements faits ailleurs** : lu, favori, corbeille, spam et archivé dans
  Gmail sont appliqués dans l'app (historique Gmail) ; état IMAP des 300
  derniers mails par dossier.
- **Bulles depuis l'historique** : les messages cités absents du téléphone
  deviennent des bulles de chat, à leur date et avec leur auteur.
- **Corbeille** : regroupée par conversation, restauration de toute la
  conversation, bouton Vider (IMAP), lien vers la corbeille Gmail.
- **Sujets** : appui long pour sélectionner puis supprimer, nombre de sujets en
  pastille sur l'avatar.
- **Recherche** : champ actif dès l'ouverture, termes surlignés.
- **Version web de test** (validation Google) et son déploiement Docker
  Compose ; guide de validation Google.

### Modifié

- **Autorisations Google réduites** : `gmail.modify`, `contacts.readonly` et
  `userinfo.email` au lieu de l'accès complet `https://mail.google.com/`. Les
  « Autres contacts » Google ne sont pas lus.
- Archiver retire aussi le libellé Boîte de réception dans Gmail.
- Première synchro : les 30 derniers jours (jusqu'à 500 mails par dossier),
  sans notifications.
- Historique cité lisible à toutes les profondeurs (cartes au lieu de `>`).
- Compteurs de non lus exacts, donnés par Gmail.
- Barre d'état sombre en mode clair ; avatars aux initiales du nom affiché.

### Corrigé

- La notification disparaît dès que la conversation est lue, y compris
  ailleurs ; toucher une notification ouvre la bonne conversation.
- « Marquer comme non lu » n'est plus annulé en quittant l'écran.
- Une conversation supprimée ne reste plus dans Archivés.
- Quota Gmail dépassé (429) : nouvel essai automatique.
- Messages cités : ordre et contenu corrects pour les messages courts ou de la
  même minute ; plus d'erreur à la restauration depuis la corbeille.

## [0.1.0]

### Ajouté

- Socle : Expo SDK 57 + expo-router, TypeScript, ESLint/Prettier, jest-expo.
- Cœur métier pur et testé (`src/domain`) : threading, règles, assainissement
  HTML, backoff, déduplication, identifiants, MIME, en-têtes de réponse.
- Couche données : abstraction `Database` (expo-sqlite / node:sqlite en test),
  schéma versionné (`PRAGMA user_version`), repositories typés.
- Fournisseurs : contrats `MailProvider` / `OAuthAdapter`, `MockMailProvider`
  déterministe (compte de démonstration), squelette OAuth2 Gmail.
- Notifications : évaluation des règles, canaux Android, publication système.
- Moteur de synchronisation différentiel + file d'opérations.

[Non publié]: https://example.com/mailyo/CHANGELOG
[0.1.0]: https://example.com/mailyo/releases/tag/v0.1.0
