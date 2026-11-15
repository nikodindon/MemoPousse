# Changements

## Correctif Android — 15 novembre 2026

- Corrige les ressources Compose des snackbars et la consommation de l'événement de sauvegarde.
- Corrige les pluriels FR/EN et explicite les exclusions de sauvegarde/transfert Android.
- Versionne le schéma Room réellement généré ; conserve toutes les versions de dépendances.
- 6 tests JVM et 13 tests backend réussis ; Lint CLI hors ligne propre.
- Nouveau build Gradle/APK et tests physiques encore bloqués dans cette session.
- Dépôt GitHub privé désormais créé et confirmé ; la publication n'est plus à initialiser.

## 0.1.0 — livraison initiale, avant publication GitHub

- Application Kotlin/Compose : capture texte Room, liste, recherche, détail,
  suppression confirmée, export JSON via sélecteur de documents.
- API FastAPI/SQLite : création idempotente, liste, lecture, correction avec révision,
  suppression, export ; authentification obligatoire, source originale conservée.
- Tests Python, JUnit et instrumentés Room ; CI, Docker et documentation.
- Compilation APK et publication GitHub bloquées dans l'environnement initial.
- IA, audio, révisions, notifications et synchronisation restent à développer.
