# État du projet — validation du 15 novembre 2026

## Dépôt et autonomie

Checkout : /home/niko/projects/memopousse/artifacts/MemoPousse-checkout ; main ;
origin = https://github.com/nikodindon/MemoPousse.git. Dépôt privé existant et droits
push du compte nikodindon vérifiés. Ne jamais recréer le dépôt ni forcer un push.
Historique conservé, dont le correctif Android e393ba6.

Les anciens blocages de session ont été réévalués : réseau GitHub, socket Docker,
caches et services Gradle sont accessibles via require_escalated avec approbation
automatique. Le sandbox direct reste restreint ; chaque escalade est évaluée.
Aucune déconnexion GitHub, modification de pare-feu ou contournement des protections.

## Validation exécutée

- Chaîne Gradle testDebugUnitTest + lintDebug + assembleDebug : BUILD SUCCESSFUL,
  1 min 54 s ; 6 tests JVM réussis, zéro erreur Lint, 11 notifications de versions.
- APK recompilé des sources e393ba6 : 11 756 002 octets ; SHA-256
  `0ebecbbc9bc86c1dc654cefe8d23dda8c659d2762d52f2b7d1920288ab6aa1f6`.
  Le SHA-256 du package installé est identique.
- Téléphone 0N14A15I24100733 / RMX3834 / Android 15 : installation réussie,
  MainActivity Status: ok, test Room instrumenté réussi (1 test).
- Script ADB corrigé et revérifié : instrumentation directe réussie, aucune
  désinstallation ni suppression des données applicatives. Le runner Gradle
  connecté retirait le package cible en fin de test ; ne plus l’utiliser pour
  tester sur le téléphone du propriétaire avec des notes existantes.
- 13 tests backend réussis via pytest standard en 3,02 s ; Ruff check/format et
  pip check réussis dans un venv temporaire. Dépréciation Starlette/httpx signalée.
- Parcours UI encore en attente : le téléphone est verrouillé. Demande de
  déverrouillage envoyée ; aucune tentative de contournement.

Rapport, commandes et limites : [ANDROID_VALIDATION.md](ANDROID_VALIDATION.md).

## Publication et CI

Push sans force réussi : e393ba6, 147d2b5 et 5c91282 sont publiés sur main.
Écritures réelles index/commit et push approuvés automatiquement, sans intervention
humaine. Les sources Android sont toujours celles de e393ba6 ; 147d2b5 corrige le
script ADB et 5c91282 configure les paquets SDK de la CI.

Le premier run 43709542857 avait échoué avant Gradle car setup-android@v3 demandait
le paquet SDK `tools` désormais introuvable. L’entrée `packages: platform-tools`
corrige cette préparation en conservant SDK 36, Build Tools 35.0.0 et tous les tests.

**CI verte observée sur 5c91282** : [run 43709700219](https://github.com/nikodindon/MemoPousse/actions/runs/43709700219).
Backend (15 s), container (23 s), Android (4 min) réussis ; tâches Gradle complètes
et publication de l’artefact memopousse-debug réussies. La CI n’exécute pas les
tests sur le smartphone : Room a été testé localement sur l’appareil physique.
Les avertissements de dépréciation Node/actions et de migration ubuntu-latest sont
visibles ; aucune version d’action ni dépendance applicative changée arbitrairement.
Le commit documentaire suivant consigne ce run ; il ne modifie aucun code Android.

## Fonctionnalités et suite

Capture texte locale Room, liste, recherche, détail, suppression confirmée et export
JSON via SAF. Backend FastAPI/SQLite indépendant, mono-utilisateur avec Bearer,
création idempotente, correction/révision, lecture, suppression et export.
Aucune synchronisation, permission réseau/micro Android, IA, quiz ou FSRS ajouté.

Compléter les parcours UI avec des données synthétiques, puis nettoyer uniquement
ces données et l’export de test. Le verrouillage du téléphone exige l’intervention
du propriétaire ; les contrôles techniques déjà exécutés n’ont exigé aucune
intervention humaine pour leurs approbations.

L’itération s’arrête au rapport ; attendre le propriétaire pour les sprints majeurs.
Les bundles et le .git protégé de l’ancienne racine restent intacts.
