# Validation Android et autonomie — 15 novembre 2026

## Résultats observés

Le build complet des sources du commit correctif **e393ba6** a réussi dans cette
session, avec approbation automatique pour les caches et services Gradle. Aucun
changement de source Android, dépendance, schéma Room ou règle Lint n’a été nécessaire.

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Résultat : **BUILD SUCCESSFUL in 1m 54s**, 55 tâches dont 28 exécutées.
Les tâches de ressources, KSP, compilation Kotlin, tests JVM et assemblage ont été
exécutées ; ce n’est pas la réutilisation de l’ancien APK.

- 6 tests JVM réussis : 3 CaptureRulesTest, 3 CaptureViewModelTest ; zéro échec,
  erreur ou test ignoré. Rapports datés du 15 novembre 2026 à 11:27:06–07 UTC.
- Lint Gradle réussi : zéro erreur, 11 avertissements de nouvelles versions
  (8 GradleDependency, 2 NewerVersionAvailable, 1 AndroidGradlePluginVersion).
  Aucune baseline, désactivation de règle ou mise à niveau arbitraire.
- 1 test Room instrumenté réussi sur RMX3834 / Android 15 : source originale avec
  espaces, saut de ligne et emoji conservée après fermeture/réouverture de la base,
  puis suppression vérifiée. Base synthétique test-UUID.db supprimée par le test.
- Le script ADB corrigé a aussi réussi avec instrumentation directe : OK (1 test).
- 13 tests backend réussis en 3,02 s avec le script pytest standard dans un venv
  temporaire Python 3.12.3 ; Ruff check/format et pip check réussis. Un avertissement
  de dépréciation Starlette/httpx subsiste ; aucune dépendance changée.

## Traçabilité de l’APK

- Sources Android : e393ba6, ancêtre de HEAD ; diff Android vide pendant le build.
- Fichier : android/app/build/outputs/apk/debug/app-debug.apk.
- Date : 15 novembre 2026 à 11:27:11 UTC ; taille : 11 756 002 octets.
- SHA-256 : `0ebecbbc9bc86c1dc654cefe8d23dda8c659d2762d52f2b7d1920288ab6aa1f6`.
- APK installé sur le téléphone : SHA-256 identique, vérifié en relisant uniquement
  le package APK, sans lire les données privées.
- Identifiant : com.nikodindon.memopousse.debug. Aucun droit Internet ou micro.

## Smartphone et protection des données

Appareil explicitement sélectionné : 0N14A15I24100733, autorisé, Android 15.
L’installation via adb install -r réussit ; MainActivity démarre avec Status: ok.
La variante debug n’était pas installée avant cette validation.

Le premier lancement de scripts/test-adb.sh a validé connectedDebugAndroidTest,
mais le runner Gradle a ensuite retiré le package cible. Le script est corrigé :
installation conservant les données des deux APK, puis am instrument -w -r, avec
contrôle du résultat OK et des erreurs d’instrumentation. Aucune désinstallation,
commande pm clear ou modification des réglages globaux n’est exécutée par le script.
Le test Room utilise uniquement sa base nommée par UUID.

Après déverrouillage par le propriétaire, les parcours suivants ont été exécutés
par ADB et inspection des contrôles UI (uiautomator), sur le véritable APK installé.
La variante debug était vide au début du parcours ; une découverte synthétique à
identifiant unique a été créée. Aucun texte privé n’a été journalisé.

| Contrôle | Preuve observée |
|---|---|
| Démarrage | Accueil visible, processus vivant ; aucun FATAL EXCEPTION dans le buffer crash filtré sur le PID final MemoPousse |
| Capture | Saisie via le champ UI, Enregistrer, découverte visible à l’accueil ; espaces en début/fin conservés |
| Persistance Room | am force-stop sur MemoPousse seul, PID absent, relance avec PID différent, découverte toujours visible |
| Recherche | Mémoire : saisie du marqueur en minuscules, découverte correspondante retrouvée |
| Navigation | Accueil → Mémoire → détail → Retour → Paramètres |
| Export JSON | CreateDocument/SAF, destination locale Download et nom de test unique ; fichier réellement écrit puis parsé |
| Fidélité export | schema_version=1, une capture, original_text/text identiques à la saisie avec espaces, UUID valide, langue fr, revision=1, dates ISO identiques |
| Conservation par le script ADB | Nouvelle exécution du script avec la découverte présente : OK (1 test Room), package et découverte toujours présents après instrumentation |
| Annulation de suppression | Boîte de confirmation visible, Annuler : découverte conservée |
| Confirmation de suppression | Boîte rouverte, Supprimer : retour à l’état vide |
| Persistance de suppression | Nouvel arrêt réel du processus puis relance : état vide conservé |
| Nettoyage | Seule la découverte synthétique supprimée via l’UI ; seul son export unique supprimé et absence du fichier vérifiée |

Aucune désinstallation, commande pm clear, modification des réglages globaux ou
transmission cloud. Les erreurs transitoires de lecture de hiérarchie du sélecteur
SAF ont été résolues en relisant ses contrôles ; l’export applicatif a réussi sans
changement de code. Les scripts de pilotage temporaires et les payloads de test ne
sont pas versionnés. Aucun dump UI ou export privé n’est ajouté au dépôt.

Commande du script réexécutée avec une découverte présente :

```bash
adb devices -l
./scripts/test-adb.sh 0N14A15I24100733
```

Ce script vérifie compilation, installation, démarrage et Room ; les parcours UI
ci-dessus ont été pilotés séparément. Ils ne sont pas ajoutés aux tests de la CI.
Couverture limitée à ce téléphone Android 15 en français et au build debug : ni
changement global de langue/réseau, ni panne disque réelle injectée, ni certification
multi-appareils. Le test Room couvre aussi une source Unicode avec saut de ligne ;
le parcours UI utilise un texte ASCII synthétique et des espaces.

## Accès et publication

GitHub : compte nikodindon, dépôt privé existant, permission push confirmée.
GitHub et Docker échouent dans le sandbox direct puis fonctionnent après escalade
require_escalated approuvée automatiquement. Gradle fonctionne de la même manière.
ADB peut aussi nécessiter cette escalade selon l’opération. Il ne s’agit pas d’une
permission globale : chaque opération reste évaluée par le mécanisme d’approbation.

L’ancien blocage DNS n’est plus un obstacle absolu. Le push de e393ba6 et 147d2b5 a réussi. Le run CI 43709542857 valide backend et
container, mais échoue avant Gradle sur le paquet SDK `tools` introuvable. L’entrée
`packages` de setup-android@v3 est explicitement fixée à `platform-tools` ; SDK 36
et Build Tools 35.0.0 restent installés par l’étape suivante. Cette configuration
est documentée dans [la définition officielle de l’action](https://github.com/android-actions/setup-android/blob/v3/action.yml).
**Run suivant réussi sur 5c91282** : [43709700219](https://github.com/nikodindon/MemoPousse/actions/runs/43709700219).
Les trois jobs backend, container et android sont verts ; l’APK CI est publié en
artefact memopousse-debug. La CI compile/tests JVM/Lint, mais ne teste pas Room
sur téléphone : ce contrôle a été exécuté séparément sur l’appareil physique. Aucun force-push,
changement de visibilité ni nouvelle création de dépôt. Aucun sprint LLM/Whisper.

## Correctifs inclus dans e393ba6

Ressources Compose via stringResource, messages export via rememberUpdatedState,
consommation de savedId après showSnackbar, pluriels FR/EN et exclusions explicites
des sauvegardes/transferts. Schéma Room versionné sans changement de table.
Les validations alternatives historiques (JUnit direct, Lint CLI, aapt2) sont
remplacées ici par les tâches Gradle complètes et le test réel sur appareil.

## Bilan exhaustif des 15 avertissements initiaux

| Nombre | Règle et objets | Décision |
|---|---|---|
| 1 | AndroidGradlePluginVersion : wrapper Gradle 8.13 → 8.14.7 | Conservé : version fixée compatible avec AGP 8.13.2, pas de migration de build dans ce correctif |
| 1 | GradleDependency : core-ktx 1.17.0 → 1.19.1 | Conservé : notification de version, aucune incompatibilité identifiée dans le rapport |
| 1 | GradleDependency : activity-compose 1.12.4 → 1.13.0 | Conservé pour la même raison |
| 2 | GradleDependency : lifecycle-runtime-compose / lifecycle-viewmodel-compose 2.9.4 → 2.11.0 | Conservés pour la même raison |
| 1 | GradleDependency : Compose BOM 2025.12.01 → 2026.09.00 | Conservé : mise à niveau coordonnée à tester séparément |
| 3 | GradleDependency : androidx.test junit 1.2.1, runner 1.6.2, core 1.6.1 | Conservés : les nouvelles versions 1.3.0 / 1.7.0 / 1.7.0 ne sont pas requises pour corriger ces erreurs |
| 2 | NewerVersionAvailable : coroutines-android et coroutines-test 1.10.2 → 1.11.0 | Conservés ensemble, sans mise à niveau arbitraire |
| 2 | PluralsCandidate : count FR/EN | Corrigés : plurals one/other et pluralStringResource, singulier correct |
| 1 | DataExtractionRules | Corrigé : exclusions cloud et transfert appareil Android 12+, et règles anciennes Android 8–11 |
| 1 | UnusedResources : dismiss | Corrigé : suppression dans les deux langues |

Soit 4 avertissements traités dans le code et 11 notifications de nouvelles versions
acceptées. Ces notifications ne sont pas des audits CVE ni une garantie générale
d'absence de vulnérabilités. Aucune dépendance n'a été modifiée.

Les règles de sauvegarde excluent explicitement les neuf domaines pris en charge,
y compris base Room et stockage protégé par appareil ; allowBackup=false reste
présent. L'export demandé par l'utilisateur via SAF est inchangé.
[Syntaxe officielle des sauvegardes Android](https://developer.android.com/identity/data/autobackup).
[Configuration et ressources Compose](https://developer.android.com/guide/topics/resources/runtime-changes).
