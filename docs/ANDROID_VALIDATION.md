# Validation Android — Sprint 01B, 15 novembre 2026

## Sources et build observés

Base du sprint : 3583b9a. Branche : feat/android-backend-sync.
Implémentation : 1b0c755 (backend), 103b528 (Android/outbox), 5f247c2 (banc physique),
4c5d242 (export et confidentialité), 3939e69 (erreurs des paramètres),
2b7b758 (réponses périmées/configuration et relance). Aucun LLM, audio ou déploiement personnel.

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug \
  :app:assembleDebugAndroidTest :app:lintRelease :app:assembleRelease
```

**BUILD SUCCESSFUL**, dernière exécution complète : 33 s, 143 tâches (24 exécutées).
Debug 0.2.0/versionCode 2 compilé et installé ; release non signée compilée pour
contrôler sa politique réseau, sans publication ni installation de release.

APK debug : android/app/build/outputs/apk/debug/app-debug.apk, 12 136 841 octets.
SHA-256 du build final :
`801fb1cbdc1ba71541392d87e849c738e36b23d8f837520fd31dac799b6bd41d`.
Les sources du banc E2E sont celles du code final ; le script recompilait/installe
l’APK à chaque exécution. Une recompilation après commit peut changer la signature
ou les métadonnées de l’APK sans modifier les sources fonctionnelles.

Lint debug **et** release : zéro erreur, 13 avertissements de versions de dépendances
(9 GradleDependency, 3 NewerVersionAvailable, 1 AndroidGradlePluginVersion).
Aucune baseline, règle désactivée ou mise à niveau arbitraire. La ressource française
ayant provoqué un faux positif orthographique a été reformulée.

## Tests automatisés

| Groupe | Résultat observé |
|---|---|
| JVM | 25 réussis : CaptureRules 3, CaptureViewModel 3, HttpSyncApi 13, SyncPolicy 4, CaptureExport 2 |
| Room/Keystore sur Android 15 | 19 réussis : 1 test historique + 18 de persistance/sync/sécurité |
| Backend | 34 pytest réussis, anciens tests conservés ; Ruff check/format et pip check réussis |
| E2E physique réel | 5 phases strictes réussies : online, offline, restart, resume, cleanup |

JVM : sérialisation fidèle (Unicode/espaces et source fortement échappée), réponses
200/201/401/403/409/410/5xx, 429, timeout, JSON invalide/trop volumineux, dates/révision
invalides, révisions entières 64 bits et dépassement SQLite rejeté côté API, redirection inter-origines non suivie, certificat TLS auto-signé refusé,
URL release/debug, injection d’en-tête refusée, backoff borné. L’export utilise une
liste explicite de champs, sans destination, état de sync, configuration ou jeton ;
les suppressions masquées ne sont jamais exportées.

Room : insertion atomique capture/outbox et rollback via trigger SQLite en échec,
consentement des anciennes notes, désactivation, changement de destination sans
réaffectation, retry/backoff, réponse perdue et réouverture de base, auth bloquée,
conflit sans modification de révision, ancien 401 après réparation du jeton et
ancien échec après relance manuelle ignorés, suppressions avant/après envoi, acquittement
de création concurrent à une suppression, absence de doublon et conservation locale.
Keystore : round-trip après réinstanciation, AAD d’une autre origine et ciphertext
altéré refusés. NetworkSecurityPolicy debug : seul 127.0.0.1 accepte HTTP.

Migration : le helper room-testing initial présentait un AbstractMethodError dû au
mélange JSON serialization 1.8.1/core 1.7.3 dans son classpath de test. Aucune version
applicative n’a été forcée pour le contourner. Ce helper inutilisé est retiré : le
test construit la vraie base SQLite v1 depuis le JSON versionné, insère une source
Unicode, puis fait ouvrir/migrer la base par Room et son validateur de schéma v2.
Les assertions contrôlent source, dates, langue, état LOCAL_ONLY et outbox vide.
Aucune migration destructive ou réduction de couverture.

## Banc de synchronisation physique reproductible

```bash
# Dans le venv backend dev, depuis la racine, avec SDK/Java/ADB disponibles :
python scripts/test-sync-adb.py SERIAL_AUTORISE
```

Le script compile/tests/lint le debug, installe sans désinstallation ni pm clear,
puis crée un backend FastAPI réel sur un port loopback éphémère. Base, Bearer et
répertoire temporaires sont isolés ; le seul tunnel ADB reverse créé est retiré.
Aucun Docker, serveur personnel, réglage réseau global ou Tailscale modifié.

PhoneSyncTest utilise le vrai Application/repository/Room/WorkManager/HttpSyncApi et
le ViewModel des paramètres. Le fixture privé est transmis par stdin ADB shell -T,
jamais en argument de commande ni dans les logs ; il est retiré après les essais.
Le script refuse de remplacer une configuration serveur personnelle déjà présente.
Les captures préexistantes ne sont pas inscrites, envoyées ou supprimées.

Sur **0N14A15I24100733 / RMX3834 / Android 15**, phases réussies :

1. Création d’une note locale avant configuration, puis configuration via le vrai
   ServerViewModel (HTTP distant rejeté, jeton chiffré, test /ready authentifié).
   Nouvelle découverte créée localement et envoyée automatiquement par WorkManager.
2. Vérification SYNCED/Room et backend ; vrai POST répété depuis Android donnant
   200 sans doublon. La note antérieure reste LOCAL_ONLY et absente du serveur.
3. Arrêt du backend isolé. Nouvelle capture conservée dans Room avec outbox,
   tentative/erreur RETRY et état RETRY_WAIT.
4. Force-stop du seul processus MemoPousse, PID absent, relance puis nouveau
   processus d’instrumentation : UUID, source, configuration et file retrouvés.
5. Rétablissement du même backend/base et retour au premier plan : envoi automatique
   observé côté SQLite serveur, **sans Synchroniser maintenant** pour cette reprise.
6. Suppression locale masquée, tombstone confirmé, absence de ligne backend.
   Ancien CREATE rejoué depuis Android : 410/CONFLICT, sans résurrection.
7. Nettoyage des seules notes synthétiques ; UUID des notes préexistantes conservés,
   aucune opération de cette destination restante, oubli du serveur via ViewModel,
   jeton/fixtures/tunnel/backend temporaires retirés.

À chaque phase éligible, le banc lit les logs du **seul PID MemoPousse connu**, sans
les afficher ni les conserver, et vérifie l’absence du jeton temporaire. Le secret
stocké dans Room est vérifié chiffré, et n’entre pas dans le sérialiseur d’export.
Les cinq phases ont été réexécutées après l’ajout de ces contrôles et ont réussi.

Le script général `scripts/test-adb.sh SERIAL` exécute les 19 tests indépendants du
backend. PhoneSyncTest est conditionnel sans `sync_phase`/fixture : il peut apparaître
comme un test ignoré dans cette suite générale. Il a bien été exécuté séparément
avec les cinq phases strictes du script E2E ; aucun échec de phase n’est accepté.

## Politique release vérifiée dans l’APK

AAPT2 a inspecté les XML binaires réellement empaquetés :

- Debug : base cleartextTrafficPermitted=false, exception de domaine 127.0.0.1,
  includeSubdomains=false ; comportement aussi testé via Android NetworkSecurityPolicy.
- Release : base cleartextTrafficPermitted=false, aucune exception de domaine.
  L’optimisation renomme le fichier XML : le chemin est résolu depuis les ressources.
- Aucun TrustManager permissif ni HostnameVerifier personnalisé. TLS négatif testé
  avec un serveur de test auto-signé JVM, sans toucher aux certificats du téléphone.

## Limites précises

L’écran du téléphone reste verrouillé : les nouveaux champs/boutons Compose ne sont
pas pilotés visuellement. Leur vrai ViewModel, la configuration, la connexion,
l’outbox et les workers réseau ont été testés par instrumentation. Les parcours
visuels capture/recherche/détail/export/suppression de 01A avaient été validés sur
ce téléphone ; ils n’ont pas été rejoués visuellement pendant 01B. Les tests de
non-régression du ViewModel et du sérialiseur restent verts.

Pas de redémarrage physique du téléphone, mode avion imposé, disque réellement
plein ni matrice API 26→36. Le force-stop avec réouverture et l’arrêt/reprise du
backend ont été réellement exécutés. WorkManager reste soumis à Doze/contraintes
fabricant ; son planning ne garantit pas une minute exacte. HTTPS/Tailscale sur un
serveur personnel n’a pas été déployé/testé : procédure seulement documentée.
Le warning Starlette/httpx et les annonces de versions restent visibles.

État CI/publication à consulter dans [PROGRESS](PROGRESS.md) ; la CI ne remplace pas
le banc physique. [Protocole et garanties](SYNCHRONIZATION.md).

## Publication

[PR #16](https://github.com/nikodindon/MemoPousse/pull/16) fusionnée dans main
(659ea7d), après six checks verts sur cdc8b82 :
[run push](https://github.com/nikodindon/MemoPousse/actions/runs/43730318076),
[run PR](https://github.com/nikodindon/MemoPousse/actions/runs/43730401844).
Le SHA-256 matériel du dernier APK installé a été relu et correspond au build
`801fb1cbdc1ba71541392d87e849c738e36b23d8f837520fd31dac799b6bd41d`.
Les fichiers fixture/état sont absents et aucun tunnel ADB reverse ne reste.

Correctif de frontière : un entier de révision hors domaine SQLite renvoyait 500.
Six cas supplémentaires (PATCH/DELETE/tombstone, deux dépassements) renvoient
désormais 422 ; les 34 tests backend passent. Le client valide les entiers signés
64 bits sans accepter chaîne/flottant : 25 tests JVM. Les cinq phases physiques
ont été rejouées avec ce correctif et réussissent ; aucun changement de migration.

Le correctif de borne est fusionné via [PR #17](https://github.com/nikodindon/MemoPousse/pull/17)
en 8151d0a, après six checks verts sur 2b21198 :
[CI push](https://github.com/nikodindon/MemoPousse/actions/runs/43733568963),
[CI PR](https://github.com/nikodindon/MemoPousse/actions/runs/43733573986).
Un test supplémentaire vérifie qu’à la révision maximale, PATCH renvoie 409 sans
mutation, tandis que lecture et tombstone restent possibles (34 tests backend).
La release du parseur final a aussi été recompilée : BUILD SUCCESSFUL en 17 s.
