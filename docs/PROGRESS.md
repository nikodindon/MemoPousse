# État du projet — correction Android du 15 novembre 2026

## Dépôt actif et publication

- Dépôt local normal : /home/niko/projects/memopousse/artifacts/MemoPousse-checkout.
- Branche main ; origin = https://github.com/nikodindon/MemoPousse.git.
- **Le dépôt GitHub existe et est privé**, confirmé via le connecteur pendant
  cette session. La création et le push initiaux ont été effectués par le propriétaire.
  Ne jamais recréer le repository.
- Historique préservé : d93ed03 (backend), 773e0e2 (Android/CI), 30f5bba (documentation),
  be5f69e (réparation Git). Le commit courant ajoute les corrections Android.
- Le shell reste restreint : fetch/push peuvent échouer malgré l'accès du terminal
  habituel. `git push origin main` a effectivement échoué avec
  `Could not resolve host: github.com` ; le correctif est conservé localement,
  non synchronisé depuis cette session. La CI de ce commit n'a pas été observée.

## Fonctionnalités

Capture texte Android locale Room, liste/recherche/détail, suppression confirmée,
export JSON ; backend FastAPI/SQLite avec authentification, création idempotente,
correction avec révision, lecture, suppression et export. Aucun LLM ni réseau requis
pour enregistrer une découverte. Pas encore de synchronisation, audio, quiz ou FSRS.

## Corrections de cette session

- Trois erreurs Compose LocalContextGetResourceValueCall : stringResource dans le
  composable, textes export actualisés par rememberUpdatedState et clés d'effets traduites.
- Consommation de savedId après showSnackbar pour éviter l'annulation de l'effet.
- Pluriels FR/EN avec pluralStringResource ; ressource dismiss inutilisée supprimée.
- Règles explicites d'exclusion des sauvegardes et transferts Android, versions
  anciennes et Android 12+, en complément de allowBackup=false.
- Schéma Room réellement généré ajouté au suivi Git, sans changement de table.
- 15 avertissements initiaux analysés : 4 traités, 11 annonces de nouvelles versions
  acceptées sans modification arbitraire des dépendances. Aucun Lint désactivé/baseline.

## Validation réellement exécutée

- **6 tests Kotlin/JUnit passent**, dont **3 tests ViewModel**, après recompilation
  directe des sources avec Kotlin 2.2.21 et dépendances du modèle Gradle existant.
- **13 tests backend passent** (5,19 s) avec uvloop ; Ruff check et format réussis.
  Aucun code backend modifié. Le script pytest standard se bloque sur asyncio dans
  ce contexte ; le lancement alternatif documenté dans ANDROID_VALIDATION passe.
- XML et pluriels vérifiés ; toutes les ressources Android compilées avec aapt2.
- Tests Room instrumentés et parcours UI non exécutés, car ADB ne démarre pas.
- **Lint CLI hors ligne : No issues found**, sortie 0, avec les règles Compose
  chargées explicitement et le manifeste actualisé ; aucune erreur de cache lors
  du dernier essai. Cela ne remplace pas la tâche Gradle lintDebug complète.
  Détails et limites dans docs/ANDROID_VALIDATION.md.
- **La chaîne Gradle complète reste bloquée** : verrou wrapper global en lecture
  seule ; cache temporaire essayé, mais service réseau interne Gradle interdit.
- APK antérieur présent, signature valide, 11 262 442 octets ; daté du 15 novembre
  à 11:47:37 CET et antérieur aux modifications. **Pas un APK corrigé recompilé.**
- Les anciens XML Gradle attestent déjà 6 succès lors du lancement du propriétaire ;
  ils ne sont pas présentés comme un nouveau build de cette session.

Rapport détaillé, erreurs exactes, inventaire Lint et commandes :
[ANDROID_VALIDATION.md](ANDROID_VALIDATION.md).

## Prochaine étape : terminal normal puis appareil

```bash
cd /home/niko/projects/memopousse/artifacts/MemoPousse-checkout/android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
cd ..
adb devices -l
./scripts/test-adb.sh SERIAL_AUTORISE
```

Room est un test instrumenté : le script l'exécute avec un appareil autorisé.
ADB échoue ici avec could not install *smartsocket* listener: Operation not permitted ;
on ne peut donc pas conclure à l'absence de téléphone. Aucun appareil n'a été touché.
Après compilation, valider capture, relance/persistance, recherche, détail, export,
suppression confirmée, hors ligne, changement de langue et accessibilité.

En cas de push bloqué ici, depuis le terminal normal dans ce dépôt : git push origin main.
Ne pas forcer le push ; ne pas déclarer la CI verte avant lecture du résultat.

## Contexte historique conservé

Le .git de la racine initiale /home/niko/projects/memopousse est un montage tmpfs
vide en lecture seule. Le dépôt actif a été restauré dans artifacts/MemoPousse-checkout,
avec son .git inscriptible. Le bundle original artifacts/MemoPousse-iteration1.bundle
et le bundle de réparation Git ont été préservés dans la racine initiale.
Les anciennes restrictions n'impliquent pas une déconnexion du compte : le terminal
habituel a publié le dépôt et le connecteur le confirme aujourd'hui.

## Décisions en attente

Compléter le build Gradle et les tests physiques avant l'outbox/synchronisation HTTPS.
FSRS reste à évaluer sur maintenance/licence/tests amont. Conserver l'original des
captures et ne pas dupliquer la responsabilité des futures révisions côté backend.
Aucun grand sprint fonctionnel supplémentaire engagé.
