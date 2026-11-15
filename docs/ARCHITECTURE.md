# Architecture

## Itération 1

Android : Compose Material 3 → CaptureViewModel → interface Captures → repository
Room → SQLite privée. Le ViewModel expose des StateFlow observés avec le cycle de vie.
Les écritures suspendues Room sont hors thread UI. SavedStateHandle conserve le
brouillon. L'insertion UUID ne remplace jamais un enregistrement existant.
Application et repository sont des dépendances explicites, sans framework DI.

Backend : FastAPI → modèles Pydantic → Store SQLite standard. Chaque opération
utilise sa propre connexion, une transaction, un délai de verrouillage borné et du
SQL paramétré. WAL et index de date préparent la lecture de milliers de captures.
API synchrone exécutée dans le pool de threads FastAPI, pas de tâche IA en mémoire.
Un déploiement = un utilisateur ; le jeton donne accès à cette base entière.

Les deux applications sont indépendantes dans cette version. Le serveur ne remplace
jamais une sauvegarde locale. Aucune fausse réponse IA ni donnée de démonstration
n'est injectée en production. Les erreurs conservent la saisie côté téléphone.

## Synchronisation prévue

UUID créés sur appareil, source immutable, table outbox persistante écrite dans la
même transaction que la capture. WorkManager effectuera les reprises avec backoff,
contrainte réseau et nom de travail unique. Le serveur accepte déjà une création
identique plusieurs fois ; un contenu différent au même UUID reçoit 409.

L'outbox, le protocole de téléchargement, les tombstones et les paramètres serveur
ne sont pas encore implémentés. Avant synchronisation des modifications/suppressions,
ajouter des révisions et tombstones locaux/serveur ; le client ne peut appliquer une
ancienne version à une modification locale. Pas de fusion silencieuse et pas de
résurrection après retry d'une capture supprimée. Les endpoints DELETE actuels
servent la gestion autonome du backend, pas un protocole de sync complet.

## Autorité des révisions

Android sera canonique pour ReviewState et ReviewEvent. Le planificateur fonctionne
localement ; le backend orchestre seulement extraction, transcription et évaluation.
Le serveur ne recalcule pas en parallèle les dates. Événements UUID et version du
planificateur permettent une future sauvegarde ; multi-appareils reporté. Voir la
stratégie de répétition espacée pour le choix encore ouvert.

## Dépendances

Java 17, Gradle 8.13, AGP 8.13.2, Kotlin 2.2.21, Compose BOM 2025.12.01, Room 2.8.5,
KSP 2.2.21-2.0.5, minSdk 26, compile/targetSdk 36. Versions explicites et stables,
choisies à partir de la compatibilité officielle et des caches disponibles. Les dépendances
ont depuis été téléchargées par le propriétaire : le schéma KSP et les rapports
JUnit/Lint initiaux sont disponibles. La chaîne Gradle complète après correction a réussi le 15 novembre 2026,
ainsi que le test Room instrumenté sur Android 15. Voir ANDROID_VALIDATION.

Sources de compatibilité consultées :
[AGP 8.13](https://developer.android.com/build/releases/agp-8-13-0-release-notes),
[Room](https://developer.android.com/jetpack/androidx/releases/room),
[versions stables AndroidX](https://developer.android.com/jetpack/androidx/versions/stable-channel).
Ne pas mettre à niveau tous les composants avant d'obtenir une première compilation.
