## Revue06B RUNNING — 24 novembre2026

Le risque du HEAD e5d5697 est reproduit sur Android15/WorkManager réel : la réconciliation
froide peut supprimer un RUNNING valide avant execute. Correctif : préserver RUNNING
compatible, updateWork pour avancer un ENQUEUED/BLOCKED compatible sans interruption,
REPLACE pour génération/configuration obsolète et chaînage borné du successeur.
Voir REMINDER_DELIVERY, section de revue et protocole futur de notification réelle.
Banc UUID/debug uniquement, permission/diffuseur simulés, aucun essai réel autorisé.
Room8, FSRS/21paramètres,30/5 et sauvegardesv1/v2 inchangés. Référence05B et inventaires
privés préservés ; aucune inférence IA/STT. PR#37 reste en brouillon, sans fusion.

## Sprint06B — état courant

06A est fusionné PR#36/main3476fb1, qualification physique finale réussie :9 tests
persistance,1 UI opt-in,114 instrumentés actifs et14 ignorés ; voir la PR pour les
preuves finales. Les mentions historiques d'attente ci-dessous sont conservées.
06B ajoute Room8 et le registre local, activation réelle distincte désactivée par
défaut, worker unique sans réseau et notification générique secrète. Aucune activation
du profil personnel ou notification réelle de test autorisée. Les garanties, limites
et procédures sont dans [REMINDER_DELIVERY](REMINDER_DELIVERY.md). Pas d'exactement
une fois ; consommation avant appel, reprise incertaine sans rejeu. FSRS-6/quotidien,
sauvegardesv1/v2, budgets et backend inchangés. PR06B en brouillon, aucun07/08.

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

Le backend reste facultatif et ne remplace
jamais une sauvegarde locale. Aucune fausse réponse IA ni donnée de démonstration
n'est injectée en production. Les erreurs conservent la saisie côté téléphone.

## Synchronisation 01B

Android reste la source des créations et suppressions, sans téléchargement ni
fusion des modifications backend. Room v2 conserve captures, sync_outbox et
sync_config. Capture/CREATE sont atomiques ; DELETE masque la note et remplace
l’identité de l’opération jusqu’au tombstone confirmé. Les opérations restent liées
à leur origine. Une ancienne note n’est inscrite qu’avec consentement explicite.

WorkManager assure une chaîne ponctuelle unique, une contrainte réseau, un backoff
persisté et un rattrapage périodique. Un mutex sérialise les workers. Keystore
chiffre le Bearer avec AES-GCM et l’origine comme AAD. HttpURLConnection utilise
TLS système, refuse les redirections et borne les réponses. Exception HTTP debug
uniquement pour 127.0.0.1 ; la release refuse HTTP.

SQLite backend v2 (conservé en v3) ajoute les tombstones durables. Les transactions BEGIN IMMEDIATE
arbitrent créations, corrections et suppressions par révision ; une création tardive
ne peut réutiliser un UUID supprimé. Aucun compte multi-utilisateur ajouté.
[Protocole et états](SYNCHRONIZATION.md) · [ADR 0002](DECISIONS/0002-sync-outbox-tombstones.md).

## Autorité des révisions

Android est canonique pour les cartes et ReviewEvent. Le futur planificateur sera
local ; le backend orchestre extraction et transcription, pas les autoévaluations.
Le serveur ne recalcule pas en parallèle les dates. Événements UUID et version du
planificateur permettent une future sauvegarde ; multi-appareils reporté. Voir la
stratégie de répétition espacée pour le choix encore ouvert.

## Dépendances

WorkManager 2.10.5 est ajouté pour la sync, avec compileSdk 36 et minSdk 26 conservés.
org.json:json:20240303 est uniquement un runtime de test JVM du JSON Android.
Le helper room-testing inutilisé est retiré : la migration instrumentée construit
la base v1 depuis le JSON versionné et la fait migrer/valider par Room lui-même.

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

## Extraction structurée — Sprint 02

FastAPI → file SQLite v3 → worker Python séparé → adaptateur Chat Completions →
validation Pydantic stricte → résultats/provenance/corrections → API authentifiée.
Aucun verrou SQL pendant l’appel fournisseur, réservation avec lease/token et
vérification de révision/tombstone/consentement avant publication atomique.
Les budgets persistants bornent les reprises ; aucune dépendance de la capture à l’IA.

Room reste v2. Android utilise le transport sécurisé commun, un ViewModel injectable
et des résultats en mémoire effacés à la sortie/arrière-plan. Les réponses sont liées
à la source locale par UUID/révision/empreinte/citations. Aucun import automatique
d’édition backend, aucune synchronisation bidirectionnelle générale. Les anciennes
captures ne sont pas analysées implicitement. Contrôle humain avec révision optimiste.
[Pipeline et machine à états](AI_PIPELINE.md) · [ADR 0003](DECISIONS/0003-ai-jobs-and-human-knowledge.md).

## Sprint 03 — sources audio et transcription

Room v3 conserve `audio_drafts` et les fichiers sous stockage privé, séparément des
captures. AudioRepository/VoiceRecorder/AudioViewModel/AudioScreen gèrent enregistrement
explicite, réécoute, consentement et correction. AudioWorker utilise WorkManager unique
et le seul backend configuré. La transaction d’approbation réutilise CaptureRepository :
UUID capture stable et outbox existante ; aucune importation bidirectionnelle générale.

SQLite v4 ajoute audio_drafts/audio_tombstones/stt_runs/stt_worker_slot/stt_daily_usage.
L’API écrit en streaming, puis un worker STT séparé réserve, décode et appelle un moteur
supervisé sans verrou réseau. La suppression clôt la possibilité de publication.
Les secrets du moteur restent sur le backend. [ADR 0004](DECISIONS/0004-audio-consent-transcription.md),
[pipeline et limites](AUDIO_PIPELINE.md). Les workers IA et STT sont facultatifs et indépendants.

## Qualification Whisper 03B

SQLite **v5** ajoute seulement `stt_configurations`, snapshot immuable des paramètres
publics par empreinte. Room v3 et protocole sync inchangés. Profil administratif,
révision, beam/threads/VAD entrent dans l'empreinte ; paramètres retournés dans config
et statut, anciens snapshots inconnus explicitement vides. Changer la configuration
ne réaffecte pas une tâche en attente sans nouvel accord. Langue audio découplée de
la locale Android, détection conservée sans importer de modifications de captures.

faster-whisper 1.2.1 / CTranslate2 4.9.0 / PyAV 16.1.0 testés CPU INT8 ; modèle complet
strictement local, enfant neuf supervisé par travail, aucun verrou durant inférence.
Les timings internes ne contiennent aucun texte. Le cache d'instance ne rend pas le
worker résident. [Comparaison réelle et limitations](WHISPER_SMALL_MEDIUM_BENCHMARK.md) :
Small/Medium fonctionnent, mais qualification acoustique quotidienne non acquise.

## Sprint 04A — cartes et événements pédagogiques locaux

Compose ReviewArea → ReviewViewModel (SavedStateHandle/StateFlow) → ReviewRepository
→ ReviewDao/Room v5. Dépendances explicites via MemoPousseApplication ; aucun réseau.
Migration 4→5 additive : review_cards, review_sessions, review_steps, review_events.
Source/UUID des captures et audios restent inchangés. SQLite serveur reste v5.
Étapes persistantes et événement UUID unique assurent le premier choix exactement
une fois. Édition optimiste et instantané historique évitent de réinterpréter une
ancienne évaluation. Suppression logique via CaptureDao retire les dépendances
transactionnellement ; clés étrangères pour la suppression physique. Requêtes SQL
bornées pour listes/historique et agrégats pour statistiques. Ni planificateur ni IA.
[Contrats et limites](REVIEW_CARDS.md) · [ADR 0005](DECISIONS/0005-local-review-cards-and-events.md).


## Sauvegarde pédagogique 04B-1

Le package Android `backup` sépare format/validation, accès Room transactionnel, plan de conflits et UI/ViewModel SAF. Room reste v5 et le backend SQLite v5 inchangé. Les nouvelles captures restaurées sont LOCAL_ONLY sans outbox ; aucun ordonnanceur ou client réseau dans BackupRepository. Les cinq ensembles forment un snapshot cohérent ; IO externe après libération de la transaction. Détails : [BACKUP_RESTORE](BACKUP_RESTORE.md).

## Évolution 04B-2 — cartes proposées et provenance

SQLite6 ajoute une file de demandes, exécutions, lots et quotas ; worker IA/transport
supervisé/slot exclusif partagés avec l'extraction. Le prompt d'extraction est inchangé.
Room6 ajoute cache de demandes, brouillons/décisions et provenance des cartes acceptées.
Accepter est une transaction locale, pas une synchronisation pédagogique. Archive v2
portable (v1 lisible). Voir [AI_CARD_PROPOSALS](AI_CARD_PROPOSALS.md) pour états, courses,
limites distribuées, migrations et sources éligibles.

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

[Référence, licence, équations, politique, tests et limites](FSRS_SCHEDULER.md).

## État actuel — Sprint 05B (23 novembre 2026)

05A est fusionné (PR#30, main05758e6) ; les états en attente ci-dessus sont historiques.
DailyDao fournit des agrégats et sélections SQL bornées avec jointures capture/carte/
projection/dernier événement. DailyRepository lit un snapshot cohérent ; DailyViewModel
observe Room et les frontières temporelles, sans service permanent. ReviewRepository
crée les sessions30échues/5nouvelles atomiquement, ou reprend ACTIVE.
Room7, moteur FSRS et sauvegardesv1/v2 inchangés. [Contrat quotidien](DAILY_REVIEW.md).

## Sprint06A — décision, aucun envoi

05B est fusionné PR#35/mainceaebf5. Le domaine pur domain/reminders calcule une décision
à partir d'entrées explicites et ne modifie pas le calendrier. ReminderReader consomme
le snapshot canonique DailyRepository et ACTIVE en transaction, sans abonnement/worker.
ReminderStore conserve un record AtomicFile borné dans noBackupFilesDir, résolu/lu/écrit
sur IO sous Mutex ; pas de nouvelle table/dépendance. L'UI prépare les préférences mais
ne demande aucune permission et ne programme rien. [Contrat et limites06B](REMINDER_POLICY.md).
