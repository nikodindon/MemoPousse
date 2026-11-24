# MemoPousse — instructions de reprise

Lire d'abord `docs/PROGRESS.md`, puis `docs/ARCHITECTURE.md` et les décisions.
Mission : compagnon de curiosité Android, local-first, privé, autohébergeable.
La capture et la révision sont les actions principales. Conserver la source originale.

## Architecture et modules

- `android/app` : Kotlin, Compose Material 3, ViewModel/StateFlow, Room, API 26+.
- `domain` : règles Kotlin sans dépendance Android ; `data` : Room/repository ; `ui` : état et vues.
- `backend/app` : FastAPI, Pydantic, SQLite standard, authentification Bearer mono-utilisateur.
- Android est canonique pour les futures révisions. Sync 01B : créations/suppressions
vers un serveur personnel configuré, sans téléchargement ni fusion distante.
- Sprint 03 : audio privé Room v3, permission micro explicite au premier plan,
  upload consenti, worker STT indépendant et approbation humaine avant capture.
  Aucun quiz, rappel ou FSRS. Aucun appel Qwen sans nouveau budget explicite.

Ne pas remplacer Room par une copie de notes en mémoire. Ne pas simuler une IA
en production. Garder les erreurs visibles et le brouillon après échec de sauvegarde.
Pas d'abstractions anticipées ni de modules vides.

## Conventions et dépendances

Kotlin : style officiel, coroutines structurées, pas d'accès disque sur le thread UI.
Python : Python 3.12+, types aux frontières, Ruff, SQL paramétré, connexions fermées.
Les dépendances sont fixées dans les Gradle scripts et `backend/pyproject.toml`.
Avant changement, consulter les notes officielles de compatibilité et tester.
Conserver et versionner les schémas Room générés dans `android/app/schemas`.
Ne pas utiliser de migration destructive. Versionner les migrations.

## Sécurité

Aucun secret, note privée, jeton, audio ou log personnel dans Git.
`.env`, bases, clés de signature et exports sont ignorés. Tests synthétiques uniquement.
Le backend exige un secret explicite ; un déploiement = un utilisateur.
Ne pas présenter cela comme une isolation multi-utilisateur. Tailscale ne remplace
pas l'authentification. HTTPS obligatoire pour toute future connexion distante.
Ne pas ouvrir de port public, modifier pare-feu/Tailscale ni toucher d'autres projets.
Aucune transmission cloud implicite. Aucun log de payload, jeton ou réponse privée.
Permission Internet pour la sync ; RECORD_AUDIO uniquement sur action utilisateur.
Ne jamais intégrer de clé LiteLLM dans Android. Proxy local ≠ modèle local.
HTTPS obligatoire hors exception debug 127.0.0.1 pour ADB reverse. Export explicite via SAF.

## Validation

Depuis la racine, dans un venv :

```bash
python -m pip install './backend[dev]'
./scripts/test-backend.sh
ruff check backend
ruff format --check backend
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Si l'environnement refuse le réveil asyncio inter-thread mais possède uvloop :

```bash
python3 -c 'import uvloop,pytest; uvloop.install(); raise SystemExit(pytest.main(["-q", "-p", "no:cacheprovider", "backend/tests"]))'
```

Ce lancement alternatif est uniquement un outil de test ; ne pas modifier la logique
applicative pour masquer une restriction. Décrire exactement la couverture exécutée.
Docker : `docker compose config --quiet`, puis `docker compose up --build -d --wait`
avec jeton local ; ne pas toucher aux autres conteneurs.

## ADB

À chaque phase Android : `adb devices -l`. Utiliser explicitement `-s SERIAL`,
ignorer les appareils unauthorized. `scripts/test-adb.sh SERIAL` compile, installe
et lance l'activité déclarée dans le manifest, puis les tests instrumentés.
Logs uniquement du PID MemoPousse. Ne pas modifier les réglages globaux du téléphone,
vider ses données, le réinitialiser ou désinstaller une autre application.
Sans appareil, continuer les tests disponibles et annoncer la validation matérielle en attente.

## Git et livraison

Cible privée : `nikodindon/MemoPousse`, branche `main`. Vérifier l'existence et les
permissions avant modification ; ne jamais recréer ce dépôt, écraser son historique ou forcer un push.
Commits cohérents, pas d'artefacts générés sauf wrapper/schémas Room.
Dans l'environnement initial, le dépôt actif restauré se trouve à
`/home/niko/projects/memopousse/artifacts/MemoPousse-checkout`. Utiliser ce dossier
pour les commandes Git ordinaires, sans GIT_DIR externe. Son `.git` est inscriptible.
Le `.git` de `/home/niko/projects/memopousse` est un montage tmpfs en lecture seule :
ne pas le remplacer ni le démonter. Les bundles originaux restent préservés.
Le remote origin pointe vers le dépôt GitHub privé existant ; sa visibilité privée
a été confirmée par le connecteur. La publication initiale a été effectuée par le
propriétaire depuis son terminal. Ne pas tenter de recréer le repository.
Le compte GitHub authentifié est nikodindon. Le sandbox peut bloquer réseau, caches
Gradle et socket Docker ; utiliser le mécanisme require_escalated disponible,
évalué automatiquement au cas par cas. Les accès GitHub et Docker ont été validés.
Ne pas déconnecter/réauthentifier gh sur la seule foi d'un échec réseau.
Voir la mise à jour diagnostic de PROGRESS. Dans une autre machine/session,
réévaluer les chemins et permissions avant toute opération.

## Acceptation et documentation

Capture conservée après fermeture réelle du processus, hors ligne ; échec disque
sans perte de saisie ; export fidèle ; authentification testée ; reprises sans doublons.
Ne pas déclarer un APK recompilé ni une CI verte sans preuve observée. Un APK
préexistant ne valide pas les modifications courantes. Ne pas désactiver Lint ni
ajouter de baseline pour masquer une erreur. Les alertes de nouvelles versions
ne justifient pas une mise à niveau arbitraire des dépendances.
Mettre à jour `docs/PROGRESS.md`, API, décisions et CHANGELOG à chaque livraison.
Sprint 01B autorisé : outbox transactionnelle, WorkManager, Keystore et tombstones.
Consulter docs/SYNCHRONIZATION.md et ADR 0002. Ne pas purger les tombstones ni
réaffecter automatiquement les opérations à un nouveau serveur. Les anciennes notes
restent locales sans consentement explicite. Room v2 exige MIGRATION_1_2 ; SQLite
serveur utilise user_version=3 (migration additive IA). Ne jamais utiliser connectedDebugAndroidTest sur les
notes du propriétaire (nettoyage du runner par désinstallation) : le script ADB
emploie l’instrumentation directe et conserve les données. Pour l’E2E, backend/base/
jeton isolés et ADB reverse, sans exposition publique ni modification Tailscale.
Sprint 02 explicitement autorisé : extraction facultative, worker séparé, consentement,
provenance et contrôle humain ; voir ADR 0003 et AI_PIPELINE. Conserver Room v2 et
le protocole sync 1. Aucun Whisper, quiz, FSRS, recherche web ou agent explorateur.
Ne jamais découvrir/utiliser des instances ou clés LLM personnelles pour les tests.
Un endpoint live doit être explicitement fourni et autorisé ; sinon le déclarer non testé.
S’arrêter au rapport 02 ; attendre une autorisation pour les prochains sprints.

## Sprint 02 livré

Consulter docs/AI_PIPELINE.md et ADR 0003 avant de modifier le worker ou les contrats IA.
IA désactivée par défaut : configuration admin ≠ consentement utilisateur. Une passerelle
locale routant vers un cloud exige le type cloud et le consentement distant. Aucun
traitement implicite des anciennes captures. Tests déterministes sans service personnel ;
le test live est strictement opt-in. Room reste v2, backend SQLite v3. Aucune fausse
réponse IA en production ; les fixtures restent dans les tests. Ne pas commencer audio,
quiz ou FSRS sans nouvelle instruction.

## Qualification 02B

Voir docs/QWEN_LIVE_QUALIFICATION.md pour les 18 appels synthétiques autorisés et
leurs limites (pas de passe homogène des six cas sur le prompt final). Budget épuisé,
ne pas rejouer automatiquement les tests live. Ne pas déduire une autorisation pour
les notes privées ou un cloud. MEMOPOUSSE_AI_TAILSCALE_HTTP_ADDRESS porte uniquement
sur une IPv4 exacte self_hosted de l’URL, vide par défaut ; vérifier le tunnel sans
modifier Tailscale. Timeout maximal local 1200 s, cloud 120 s ; prompt extract-3.
Android et schémas inchangés. Les sprints suivants restent hors périmètre.

## Qualification 02C — budget épuisé, PR en examen

Les 12 générations supplémentaires explicitement autorisées ont été exécutées le
16 novembre : 6/6 historiques et 6/6 inédits passent sur extract-3 inchangé. Voir
QWEN_FINAL_QUALIFICATION pour revue Codex et limites ; ce n’est pas une approbation
humaine du propriétaire ni une fiabilité générale mesurée. Conserver les journaux
indépendants, ne pas les vider/réinitialiser pour relancer. Aucun nouvel appel au
modèle sans nouveau budget. La PR #23 DOIT rester brouillon jusqu’à notre examen
du bilan : pas de ready/merge automatique, même après CI verte. Aucun prompt 4,
Whisper ou activation sur de vraies notes autorisé par ces tests.

## Audio / Sprint 03

Lire AUDIO_PIPELINE, LITELLM_INTEGRATION et WHISPER_QUALIFICATION. Le proxy personnel
observé répond sur 4000, pas 8080 ; seuls des alias chat/cloud sont déclarés. Aucune
transcription réelle qualifiée. Tests standards avec fake_stt.py uniquement, sans
cloud, téléchargement de modèle, GPU Qwen ou modification du proxy personnel.
SQLite v4 ajoute la file STT et ses tombstones. Installer FFmpeg pour les tests audio.
`python scripts/test-sync-adb.py --audio SERIAL` utilise WAV synthétique, backend et
worker isolés ; refuse de remplacer un serveur personnel déjà configuré.
L’approbation reste atomique avec l’outbox ; ne jamais republier un brouillon supprimé.

Le 17 novembre 2026, un appel chat ERNIE via openrouter-pool a été explicitement
autorisé pour une question synthétique (réussi). Ce n’est pas un accord général
pour transmettre notes/audio au cloud ni une qualification STT. Aucun budget Qwen
n’est rouvert. Validation physique micro/réécoute maintenant effectuée ; voir le
bilan daté dans ANDROID_VALIDATION avant de répéter des essais sur les données du propriétaire.

## Sprint 03B — état courant prioritaire

La PR #23 est fusionnée après accord du propriétaire : les consignes historiques de
maintien en brouillon de 02C sont closes. Budget Qwen toujours épuisé, extract-3 inchangé.
Sprint 03 est fusionné (#24, main/06baa72). 03B autorise uniquement Small/Medium locaux,
**24 tentatives STT maintenant consommées** (erreurs comprises). Ne pas réinitialiser
le registre ni relancer sans budget explicite. Aucun Qwen, ERNIE, cloud ou changement
Tailscale/LiteLLM. Lire WHISPER_SMALL_MEDIUM_BENCHMARK avant toute suite.

SQLite v5 ajoute la provenance publique STT ; Room reste v3. Modèle complet local
obligatoire : model.bin/config.json/tokenizer.json, aucune tentative de téléchargement.
Standard pytest/CI sans Whisper ni modèle ; bancs réels strictement opt-in hors CI.
Ne pas considérer une synthèse TTS importée comme un nouvel enregistrement microphone.
Deux E2E réels Small/Medium importés réussis, acoustique négative/partielle ; conserver
la PR ouverte tant que les critères majeurs manquent. Pas de Sprint 04 autorisé.
Les notes antérieures restent intactes ; aucune modification globale de volume/thème,
aucun pm clear, uninstall ni connectedDebugAndroidTest sur l'app du propriétaire.

## Préparation 03C — 17 novembre 2026, aucune nouvelle inférence

Voir [diagnostic acoustique 03C](docs/WHISPER_03C_ACOUSTIC_DIAGNOSIS.md).
Huit WAV historiques intacts et décodages PCM/PyAV/FFmpeg identiques ; pas de clipping.
Intelligibilité TTS non certifiée sans écoute humaine ; aucune conclusion générale sur
Whisper. Auto/fr/ja explicites avant envoi, langue détectée séparée de la correction
et capture approuvée protégée. Migration Room 3→4 additive, backend SQLite v5 inchangé.
Chronologie et métriques de segments préparées sans changer les paramètres d'inférence.
Corpus humain seulement proposé : consentement, voix japonaise et fichiers manquants.
Nouveau budget **20 proposé, non autorisé, zéro appel exécuté** ; ancien 24/24 inchangé.
Aucun Qwen/cloud ni activation du microphone. Volume média nul ne bloque pas la parole
humaine directe. PR #25 reste brouillon ; ne pas fusionner sur la seule CI ni lancer 04.

## Budget 03C désormais autorisé — ne pas confondre budget et prérequis

Vingt appels Small/Medium CPU INT8 autorisés : 5 compléments, 8 voix humaines,
3 diagnostics, 4 réserves justifiées. Approval privé créé, 0/20 consommé. Ancien 03B
24/24 inchangé. Aucun cas n'a de validation d'écoute ; aucun fichier/consentement
humain reçu. Ne pas lever les flags acoustiques faute de réponse. Attendre la revue
aurale et les accords de locuteurs ; ne pas redemander le budget déjà accordé.
Vérifier la RAM avant chaque Medium. PR #25 brouillon sans fusion. Aucun Qwen/cloud.

## 03C-FR-v2 — huit comparaisons sur voix naturelle, 18 novembre 2026

[Rapport français](docs/WHISPER_03C_FRENCH_VOICE.md). Quatre clips enregistrés et écoutés
par le propriétaire dans MemoPousse, mêmes fichiers Small/Medium, CPU INT8/fr explicite.
Huit appels sur huit consommés, sans retry, 8/20 au registre 03C ; ancien 03B 24/24 intact.
TTS/japonais suspendus explicitement, aucun budget réaffecté ni voix privée publiée.
WER regroupé : Small 7,35 % contre Medium 2,45 % ; temps moyens 20,8 s / 67,4 s,
pics RSS 827 / 2217 Mio. Medium meilleur sur H1 et H4, pas de gain de sens sur H2/H3.
Négation H2 conservée dans les deux, écholocation à corriger ; H4 sans phrase entière
manquante repérée, mais sommeil/souhait altérés par Small et corrects dans Medium.
Une faible erreur de mots ne garantit pas la fidélité du sens. Pas de comparaison
auto/fr indépendante ni de généralisation au bruit, à d'autres voix ou langues.

Pipeline H2 complet vérifié : véritable upload Android, worker Small réel compté
comme troisième essai, réception Room, correction/approbation par le propriétaire,
une seule capture Room/API au même UUID et texte identique, SYNCED et outbox vide.
Transcription brute, audio et provenance préservés, approbation répétée idempotente.
Les quatre originaux et copies voix restent conservés jusqu'à accord explicite de
nettoyage. Paramètres/tunnel/API temporaires retirés après contrôle, sans effacer les
données. Acoustique et parcours favorables à un pilote français **supervisé**.
PR #25 reste brouillon, aucune fusion, aucun appel cloud/Qwen/LiteLLM ni Sprint 04.

## Instruction courante prioritaire — clôture 03B/03C — examen du propriétaire terminé

**« Pilote vocal français supervisé validé sur un corpus limité ; relecture et correction obligatoires, fiabilité générale non garantie. »**

Le propriétaire approuve la fusion de PR #25 après revue. HEAD examiné :
`2c2fbd69b614be992d308b646ca9fafcebe832cd`, six checks CI verts observés. Ce complément
documentaire est contrôlé à son propre HEAD avant fusion ; résultat de publication,
SHA de fusion et CI main consultables sur [PR #25](https://github.com/nikodindon/MemoPousse/pull/25).
Aucun changement du moteur, de ses paramètres ou des garanties de contrôle humain.

Revue de clôture : Room 3→4 ajoute seulement trois colonnes, sans destruction ;
`migrationV3PreservesAudioAndUnknownLanguageProvenance` et migration 2→4 vérifient les
données conservées. SQLite 4→5 ajoute `stt_configurations` avec CREATE IF NOT EXISTS ;
`test_configuration_snapshot_survives_admin_change_and_migration_v4` vérifie la reprise
répétée et l'absence de provenance inventée. Tests de consentement lié au backend,
correction résistante aux réponses tardives, approbation atomique/idempotente et
outbox conservés. Six checks backend/Android/container requis au HEAD final.

H2 : une capture Room/API au même UUID, texte corrigé identique, SYNCED, outbox vide,
raw STT et source audio conservés. Petit corpus : Medium améliore H1/H4 ; Small plus
rapide mais erreurs de sens, les deux nécessitent relecture/correction. Français
imposé, pas de preuve indépendante sur détection auto, bruit, autres voix ou langues.
Japonais/TTS suspendus ; aucune garantie factuelle ou acoustique générale ajoutée.

Journaux 03B 24/24 et 03C **8/20** conservés, aucune nouvelle transcription ou requête
Qwen/cloud. Les douze autres appels ne sont pas librement réaffectés. Les quatre
originaux et copies privées sont préservés, exclus de Git, aucune suppression
approuvée. Ne pas commencer le Sprint 04 ; attendre une décision distincte.

L'autorisation de fusion du propriétaire remplace les consignes historiques de
maintien en brouillon de cette PR. Marquer prête puis fusionner seulement sur HEAD
final inchangé et checks verts ; jamais force-push. Conserver les fichiers ignorés
lors du passage à main ; aucune purge Git clean, données ou cache.

## Instruction courante — Sprint 04A explicitement autorisé

Les interdictions historiques de commencer 04 sont levées uniquement pour les cartes
manuelles/quiz/historique locaux. Branche feat/04a-local-review-cards depuis daa4a5c.
Lire REVIEW_CARDS et ADR 0005. Room v5 : migration 4→5 additive, chemin 1→5 conservé.
Backend SQLite v5/API inchangés. Aucun appel IA/STT/cloud ni modèle téléchargé.
Cartes et événements ne sont jamais exportés ou synchronisés automatiquement.
Capture supprimée : cartes/étapes/événements retirés dans la même transaction, même
avant acquittement du tombstone. Édition optimiste, événements append-only avec
révision et contenu évalués, UUID d'étape pour idempotence ; correction humaine intacte.
Pas de FSRS, date future, rappels ou génération IA. Quatre audios/journaux privés
préservés ; budgets 03B 24/24 et 03C 8/20 inchangés. PR à examiner par le propriétaire,
aucune fusion automatique. Téléphone attendu 0N14A16I24104423 ; confirmer toute
substitution avant manipulation. Instrumentation directe, jamais uninstall/pm clear.

### Livraison 04A pour examen — PR #26, aucune fusion automatique

Room 5, SQLite backend 5 ; tests 65 JVM, 55 instrumentés actifs + 6 opt-in ignorés,
227 backend + 19 live ignorés, builds/Lint debug/release réussis. Lire PROGRESS et
ANDROID_VALIDATION pour preuves physiques, SHA APK et limites. Migration réelle de
la base propriétaire vérifiée par empreintes **sur le téléphone**, sans copie des
contenus privés. Quatre audios conservés ; aucun budget de modèle consommé.
Liste/Progression séparées après inspection ; clair/sombre et texte 130 % limités à
l'app, vrai clavier et boutons accessibles. Banc sync/audio avec fake STT réussi,
config/tunnel temporaires retirés ; seuls UUID 04A enregistrés nettoyés. Ne pas
réinitialiser les preuves de migration ou journaux privés ; pas de transfert de base
ou audio personnel pour un diagnostic quand des empreintes sur appareil suffisent.
La PR #26 reste en brouillon pour le propriétaire, aucun ready/merge automatique.
FSRS, génération IA, planification et synchronisation de cartes restent reportés.

## Clôture 04A — accord du propriétaire du 19 novembre 2026

L'examen de PR #26 au HEAD b8dcd11094d64f0c45ef555f359d213ff18bcfeb est favorable.
Le propriétaire autorise le correctif de pagination d'historique, puis ready/merge
sur HEAD final contrôlé et six checks verts. Cet accord remplace le maintien en
brouillon historique de cette PR. Aucun force-push ni purge des fichiers privés.
Room 5 et ses migrations restent inchangés. Pas de sauvegarde/export pédagogiques
actuellement : priorité avant usage intensif, avec restauration vérifiée à prévoir.
Conclusion : Sprint 04A validé pour un pilote local supervisé, sans prétendre qu'une
sauvegarde pédagogique est déjà disponible. Ni FSRS, génération IA, synchronisation
pédagogique, ni preuve scientifique de mémoire. Aucun appel modèle ou consommation
des budgets 03B 24/24 et 03C 8/20 ; H2 et quatre audios préservés. Ne pas commencer
04B/05. Résultats et SHA de fusion consultables sur la PR #26 après contrôles finaux.


## Instruction prioritaire Sprint 04B-1 — sauvegarde locale

Sprint explicitement autorisé après fusion #26/main 9477829. Sauvegarde portable JSON v1 des captures visibles et quatre tables pédagogiques, SAF explicite, preview/confirmation et restauration transactionnelle idempotente sans écrasement. Room5 et backend inchangés, captures nouvelles LOCAL_ONLY sans outbox. Aucun média/secret/config réseau/tombstone exporté, aucune transmission. Lire docs/BACKUP_RESTORE.md. Tests sur bases isolées, jamais vider la vraie base. Quatre voix privées/H2 préservées ; budgets 03B24/24 et 03C8/20 inchangés, aucun appel modèle. PR de 04B-1 obligatoirement en brouillon pour examen ; aucune fusion automatique, FSRS ou génération IA.

## Instruction courante prioritaire — Sprint 04B-2

Les PR #25/#26/#27 sont fusionnées après accord du propriétaire ; leurs anciennes
consignes de brouillon sont historiques. Base main369d755. Sprint04B-2 autorisé :
propositions IA uniquement sur knowledge user_verified actuel, consentement distinct,
validation humaine individuelle, provenance durable et sauvegarde v2 lisant v1.
Lire docs/AI_CARD_PROPOSALS.md. Room6 / SQLite6, migrations5→6 additives, ancien extract-3
inchangé. Réutiliser adaptateur/worker IA et slot exclusif, ne pas créer un agent.

**Aucun budget live Qwen/cards autorisé** : faux fournisseurs uniquement. Les dix
appels du manifeste sont une proposition, ne pas exécuter ni sonder un service personnel.
Budgets historiques STT24/24 et8/20 intacts. Aucun cloud, Whisper, téléchargement ni
réaffectation des réserves. Préserver voix privées, H2, anciens journaux et données.
Nouvelle PR obligatoirement en brouillon, aucune fusion automatique, aucun Sprint05/FSRS.
ADB unauthorized : ne pas installer/contourner ; attendre réautorisation puis utiliser
instrumentation directe sur bases synthétiques, jamais connectedDebugAndroidTest.

## Qualification cartes LiteLLM — campagne close, budget épuisé

PR#28 fusionnée après accord, main/bd7f622. Une autorisation ultérieure a accordé dix
inférences synthétiques via LiteLLM4000/openrouter-pool : route vérifiée ERNIE5.5Flash
Preview:free/OpenRouter/Baidu, **pas Qwen local**. Dix tentatives consommées sans retry,
neuf réponses et un429. Lire CARD_LITELLM_QUALIFICATION. Prompt/cards-1, schéma et
manifeste historiques inchangés ; résultats/journaux réels privés sous artifacts, jamais
Git. Ne pas relancer un cas raté, vider le registre ou réutiliser un autre dossier pour
récupérer un budget. Aucun appel restant, aucun budget Qwen rouvert. STT24/24 et8/20 et
historiques d'extraction intacts. Aucun05/FSRS, activation personnelle ni fusion de PR
automatique. Le mode transport single_attempt est explicite et désactivé par défaut ;
les réglages personnels LiteLLM ne sont jamais modifiés par le runner.

## État actuel — Sprint 05A (21 novembre 2026)

PR#27/#28/#29 fusionnées ; les anciens comptes rendus de brouillon ci-dessus sont
historiques. Sauvegardev2/lecturev1 et provenance durables conservées. Qualification
ERNIE via LiteLLM : dix tentatives10/10 consommées, recommandation B, injection
non qualifiée ; aucune qualification Qwen déduite.

FSRS-6 local est ajouté au Sprint05A : moteur Kotlin pur py-fsrs6.3.3/e40a5a7 MIT,
Room7 additive et chaîne1→7. Historique append-only canonique par séquence/révision ;
projection reconstruisible par lots, temps effectif monotone et grade atomique.
Cartes manuelles/IA acceptées utilisent le même moteur. Modification effective =NEW,
ancienne révision exclue, suppression en cascade. Les sauvegardesv1/v2 n’exportent
pas le cache : reconstruction depuis les dates historiques, jamais la date d’import.
Un réimport identique ne décale pas les échéances. Une future version pourra recalculer
les estimations différemment.

Aucun appel IA/STT, changement backend ou service personnel. Budgets ERNIE10/10,
Whisper03B24/24 et03C8/20 intacts. H2/quatre voix/journaux préservés. Pas de fuzz,
optimisation personnelle, notification, nouvelle sélection quotidienne ou écran
d’échéances. 05B/06 exclus ; PR05A en brouillon sans fusion automatique. Les états
sont des estimations statistiques, pas des preuves de mémorisation.

[Référence, licence, équations, politique, tests et limites](docs/FSRS_SCHEDULER.md).

## Instruction courante — Sprint 05B

05A fusionné PR #30/main05758e6 ; ses mentions de brouillon sont historiques.
05B explicitement autorisé : écran quotidien, compteurs canoniques, sessions bornées
et déterministes (30 échues, 5 nouvelles/session), révision libre conservée.
Lire docs/DAILY_REVIEW.md. Room7/schémas, équations/paramètres FSRS et sauvegardesv1/v2
inchangés. La validité dépend de pending réel, révision, fingerprint et dernier événement,
jamais du seul statut READY d'une instance. Sélection+étapes transactionnelles ; session
ACTIVE reprise sans nouvelle sélection. Aucun calendrier partiel annoncé comme définitif.
Fixtures et bases isolées uniquement ; instrumentation directe sans effacement.
H2/voix/historiques préservés, ERNIE10/10,Whisper24/24 et8/20,Qwen inchangés.
Aucun appel IA/STT, service personnel modifié, notification ou Sprint06.
PR05B en brouillon pour examen ; aucune fusion automatique.

## Instruction courante — Sprint06A explicitement autorisé

05B fusionné PR#35/mainceaebf5 ; ses consignes de brouillon antérieures sont historiques.
Branche feat/06a-reminder-policy : préférences désactivées par défaut et moteur Kotlin
pur, aucun envoi/programme de notification. Lire docs/REMINDER_POLICY.md.
AtomicFile dans noBackupFilesDir, IO/Mutex, format strict borné ; aucune nouvelle
dépendance, migration Room, modification FSRS/sélection ou sauvegardesv1/v2.
Le consentement est distinct des permissions Android/IA/audio/sync. Pas de demande
POST_NOTIFICATIONS, alarme exacte, worker pédagogique, service ou réveil ajouté.
Une décision éligible n'est ni une réservation ni une délivrance ; registre durable
et exécution atomique des règles restent un prérequis06B, non implémenté ici.
Tests synthétiques/fichiers et bases isolés, instrumentation directe ; préserver
référence05B incluant schedules et inventaires privés sans les réinitialiser.
Aucun appel IA/STT, Docker/service personnel/Tailscale modifié. Budgets ERNIE10/10,
Whisper24/24 et8/20,Qwen inchangés ; H2/voix/journaux/config/outbox intacts.
PR06A obligatoirement en brouillon ; ne pas fusionner ni commencer06B/07/08.

## Instruction courante — Sprint06B

06A fusionné PR#36/main3476fb1 après qualification finale Android15. Les interdictions
historiques06B ci-dessus sont remplacées par cette mission. Lire REMINDER_DELIVERY.
Room8, migration additive7→8, chaîne1→8 et schéma versionné ; registre local hors
sauvegardesv1/v2. enabled06A ne vaut jamais activation réelle : singleton Room distinct,
absent/désactivé par défaut et génération durable. Ne pas activer la production lors
qualifications. Consommation avant notify, aucun rejeu d'une tentative incertaine ;
pas d'exactement une fois. Révocation mémoire immédiate, deux barrières durables tentées,
limite explicite si aucun disque ne peut persister avant mort du processus.
Travail pédagogique unique sans réseau, notification générique SECRET, pas d'alarme
exacte. Tests factices et fichiers/bases/travaux UUID isolés ; référence privée05B
réutilisée avec expected_version8 après migration, jamais remplacée. Garder59 fichiers
privés et67preuves, aucun appel IA/STT ni modification de services personnels.
Notification réelle : accord distinct et profil isolé obligatoires, pas de dialogue
sur le téléphone personnel. PR06B en brouillon, six checks verts requis, pas de fusion
automatique. Aucun07/08. Budgets ERNIE10/10,Whisper24/24 et8/20,Qwen inchangés.

### Revue06B — RUNNING et campagne réelle

Reproduction/correctif documentés dans REMINDER_DELIVERY. Ne pas réintroduire REPLACE
pour un RUNNING compatible lors d'une réconciliation froide ; les horaires/générations
obsolètes restent remplaçables. WorkManager réel testé avec debug FixtureWorker, base,
fichier et nom UUID dédiés ; aucun callback de fixture dans le release. Pas de changement
global WorkManager ou de permission du téléphone personnel. Protocole réel préparé
pour AVD/profil isolé : autorisation distincte requise avant tout dialogue/notify,
Doze ou reboot. PR#37 toujours brouillon ; aucun merge ni07/08.
