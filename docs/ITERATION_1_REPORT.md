# Rapport de première itération — 15 novembre 2026

Ce rapport est historique (01A, avant la synchronisation). Le Sprint 01B et son état
courant sont décrits dans [PROGRESS](PROGRESS.md) et [SYNCHRONIZATION](SYNCHRONIZATION.md).

MemoPousse propose la capture Android Kotlin/Compose/Room hors ligne, avec liste,
recherche, détail, suppression confirmée et export JSON SAF. Le backend indépendant
FastAPI/SQLite exige un Bearer mono-utilisateur et conserve la source originale.
Android reste canonique pour les futures révisions ; aucune synchronisation,
intégration LLM/Whisper, quiz ou répétition espacée n’est ajoutée.

Le dépôt privé nikodindon/MemoPousse existe ; historique et bundles préservés.
Le correctif e393ba6 est compilé avec la chaîne Gradle complète : 6 tests JVM,
Lint sans erreur (11 annonces de versions) et nouvel APK. L’APK installé sur le
RMX3834 Android 15 a le même SHA-256 que le build ; lancement et test Room réussis.
13 tests backend, Ruff et pip check passent avec le lancement standard.
Les commits e393ba6, 147d2b5 et 5c91282 sont publiés sans force-push.
La CI complète est verte sur 5c91282 (run 43709700219), après correction de
la préparation SDK qui demandait le paquet `tools` introuvable.

Le script ADB utilise désormais l’instrumentation directe pour conserver les notes
existantes : aucune désinstallation, aucun pm clear ni réglage global du téléphone.
Les données du test Room sont isolées dans une base à UUID et supprimées par le test.

Après déverrouillage par le propriétaire, les parcours UI sont validés : capture,
persistance après arrêt réel du processus, recherche, navigation, export JSON fidèle
via SAF et suppression avec annulation/confirmation. Les données synthétiques et
leur export sont nettoyés. Le script ADB réexécuté conserve une découverte existante.
Le cycle développement/tests/commit/push fonctionne avec approbations automatiques ;
le déverrouillage physique reste la responsabilité du propriétaire.
Les anciens blocages absolus GitHub/Gradle/ADB sont remplacés par les escalades
prévues dans la session, évaluées automatiquement au cas par cas.

[Validation Android](ANDROID_VALIDATION.md) : commandes, preuves, SHA-256 et limites.
[PROGRESS](PROGRESS.md) : état de publication, CI et prochaines étapes.
L’itération s’arrête à ce rapport, avant tout nouveau sprint majeur.
