# Correction Android et validation — 15 novembre 2026

## Résultat actuel

Corrections écrites, 6 tests Kotlin/JUnit et 13 tests backend réussis. La validation
Gradle complète après modification n'a pas pu être exécutée dans cette session.
Un APK antérieur existe ; il ne doit pas être confondu avec le résultat des corrections.
GitHub existe en privé, confirmé par le connecteur ; aucun repository recréé.

## Trois erreurs Compose

Les trois erreurs LocalContextGetResourceValueCall du rapport initial étaient bien
les appels context.getString pour export, sauvegarde et erreur dans MemoPousseApp.kt.
Les textes sont maintenant lus avec stringResource dans le contexte composable.
Les messages export utilisent rememberUpdatedState : une coroutine d'export encore
en cours lit la traduction courante après l'I/O. Les effets de sauvegarde/erreur
sont indexés par l'événement et le message traduit afin de se mettre à jour lors
d'un changement de langue. LocalContext reste utilisé pour ContentResolver.

Un problème de cycle de vie a aussi été identifié par lecture du code : consommer
savedId avant showSnackbar changeait immédiatement la clé du LaunchedEffect et
pouvait annuler l'affichage. L'événement est maintenant consommé après l'affichage.
Pas de baseline, suppression de règle ou modification des sévérités Lint.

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

## Tests exécutés dans cette session

- 6 tests Kotlin/JUnit : 3 CaptureRulesTest et 3 CaptureViewModelTest, tous réussis.
  Sources recompilées avec K2JVMCompiler 2.2.21 puis JUnitCore, en utilisant les
  JARs du modèle Gradle unit_test_lint_model déjà généré. Résultat : OK (6 tests).
  Cette exécution directe ne remplace pas la chaîne Gradle ni un test Compose.
- 13 tests backend réussis en 5,19 s avec la politique uvloop disponible, sans
  modification du backend. Le script standard lancé avec timeout se bloque ici
  sur asyncio inter-thread ; le lancement alternatif documenté ci-dessous passe.
- Ruff check backend et format --check backend : réussis, 6 fichiers déjà formatés.
- XML Android parsé, déclarations plurales vérifiées ; aapt2 compile --dir
  android/app/src/main/res réussit sur toutes les ressources modifiées.
- Schéma Room version 1 réellement généré lors du build précédent, contrôlé et
  ajouté au suivi Git ; aucune migration ou modification de table.
- Tests instrumentés Room et parcours UI sur téléphone : non exécutés, ADB bloqué.
- APK préexistant : signature vérifiée avec apksigner verify, résultat réussi.

Commande backend de remplacement réellement exécutée :

```bash
.venv/bin/python -c 'import uvloop,pytest; uvloop.install(); raise SystemExit(pytest.main(["-q", "-p", "no:cacheprovider", "backend/tests"]))'
```

Le venv local de cette session réutilise les bibliothèques déjà installées en lecture
seule ; aucun paquet global ni autre projet n'a été modifié.

## Lint après correction

Une analyse Lint CLI 31.13.2 complète des sources de la variante debug a été
exécutée directement avec les JARs de l'outillage en cache et les **18 JARs de règles
Lint des bibliothèques** explicitement chargés (dont Compose). Résultat final :
**No issues found**, code de sortie 0 ; rapport XML sans issue.

Le modèle Gradle déjà généré a été copié dans artifacts/android-validation/lint-model.
Son manifeste fusionné, antérieur aux changements, a été actualisé dans cette copie
avec les deux attributs de sauvegarde réellement ajoutés à la source. Les sources,
ressources et dépendances sont celles du projet ; aucun filtre de règle, baseline
ou sévérité modifiée. Les caches Lint sont placés dans un répertoire local inscriptible
via la propriété Java user.home ; la dernière exécution n'a aucune erreur de cache.
Les rapports initiaux et les fichiers de build Gradle antérieurs n'ont pas été réécrits.

Limites : exécution **hors ligne**, donc les annonces de versions de dépendances
ne sont pas recherchées ; les 11 alertes acceptées sont celles du rapport initial.
Cette analyse ne remplace pas :app:lintDebug avec un modèle régénéré par Gradle,
ni le build complet. Rapports locaux : artifacts/android-validation/lint-final.txt,
lint-final.xml et lint-final-run.txt. Les premiers essais avec le cache global en
lecture seule ou l'ancien manifeste fusionné ne sont pas utilisés comme résultat final.

## Gradle et APK

Commande demandée, lancée depuis android :

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Échec avant les tâches : FileNotFoundException sur le verrou du wrapper dans
/home/niko/.gradle/.../gradle-8.13-bin.zip.lck (Read-only file system).
Nouvel essai avec GRADLE_USER_HOME=/tmp/memopousse-gradle, distribution déjà présente :
Could not create service of type FileLockContentionHandler puis
Could not determine a usable wildcard IP for this machine.
Aucune protection n'a été contournée ; aucun cache global modifié.

**Aucun nouvel APK compilé avec ces corrections.** L'APK antérieur est :

- Chemin : android/app/build/outputs/apk/debug/app-debug.apk.
- Taille : 11 262 442 octets.
- Modification : 15 novembre 2026 à 11:47:37 CET, avant les changements.
- SHA-256 : bbd88056f42b99cdc1470f67489aaf29cd48125f5f656168a48fb1889174dd8e.

Des rapports Gradle antérieurs prouvent aussi 6 tests réussis lors du lancement du
propriétaire (timestamp UTC 10:47:34–35). Ils ont été distingués des 6 tests
recompilés et réexécutés directement par cette session.

## ADB et étapes à exécuter dans le terminal normal

adb devices -l échoue au démarrage du serveur : could not install *smartsocket*
listener: Operation not permitted. La présence d'un appareil reste indéterminée ;
aucune installation, collecte de logs ni manipulation de données de téléphone.
Aucun bug d'exécution UI observé puisque l'application n'a pas été lancée ici.

```bash
cd /home/niko/projects/memopousse/artifacts/MemoPousse-checkout/android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
cd ..
adb devices -l
./scripts/test-adb.sh SERIAL_AUTORISE
```

Le script compile/installe, lance MainActivity et exécute le test Room instrumenté.
Après succès : capture, liste, arrêt uniquement du processus MemoPousse et relance,
recherche, détail, export JSON, suppression avec annulation puis confirmation,
utilisation sans réseau, rotation et changement de langue. Le script ne réalise
pas automatiquement tous ces parcours manuels. Il ne supprime que sa base de test
uniquement nommée et jamais les notes réelles de l'application.

## GitHub et fin d'itération

Le dépôt privé nikodindon/MemoPousse et les permissions push sont confirmés via
le connecteur. Le shell ne résout toujours pas github.com : git fetch origin
échoue. Un commit local conserve les corrections et la documentation. Le push effectif
`git push origin main` a échoué avec :
`fatal: unable to access 'https://github.com/nikodindon/MemoPousse.git/': Could not resolve host: github.com`.
Le fetch a échoué pour la même raison ; aucun push forcé ni recréation de dépôt.
Depuis le terminal normal :

```bash
cd /home/niko/projects/memopousse/artifacts/MemoPousse-checkout
git push origin main
```

La CI des corrections ne sera considérée verte qu'après observation effective.
Aucun sprint LLM, Whisper ou FSRS commencé. Critère non atteint à ce stade :
chaîne complète Gradle/APK corrigé et validation matérielle.
