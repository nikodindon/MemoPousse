# 🌱 MemoPousse

**Sprint06B en revue : rappels Android facultatifs.** Activation réelle distincte,
permission Android sur action dédiée, registre durable anti-doublon et travail unique
hors ligne. Désactivés par défaut, y compris après06A ; aucune heure exacte garantie.
Un rappel peut être manqué pour éviter un doublon après crash. Notification réelle
non qualifiée faute d'autorisation distincte de test ; PR en brouillon.
[Garanties et limites](docs/REMINDER_DELIVERY.md).

**Chaque découverte mérite de rester.** / *Every discovery deserves to stay.*

**« Pilote vocal français supervisé validé sur un corpus limité ; relecture et correction obligatoires, fiabilité générale non garantie. »**

Clôture vocale approuvée après examen du propriétaire ; détails et publication dans
[PR #25](https://github.com/nikodindon/MemoPousse/pull/25).

**Sprint 05B : révisions quotidiennes locales.** Depuis Accueil → Mes révisions,
consultez les cartes échues, nouvelles et à venir. Les sessions sélectionnent au plus
30 cartes échues ou 5 nouvelles, avec reprise durable. La révision libre demeure
accessible. Room v8, FSRS-6 et les sauvegardes v1/v2 sont conservés.
[Parcours, règles et limites](docs/DAILY_REVIEW.md). Aucun appel IA implicite.

MemoPousse est un compagnon de curiosité Android, local-first, privé et
autohébergeable. Capture, liste, recherche, détail, suppression confirmée et export
JSON fonctionnent localement. La synchronisation facultative envoie les nouvelles
découvertes et suppressions vers votre backend personnel, avec reprises persistantes.

**Sprint 02 :** extraction IA facultative, connaissances/sujets/réflexions séparés,
file SQLite durable et worker indépendant, fournisseur OpenAI-compatible configurable.
Activation et consentement cloud explicites ; aucune ancienne note analysée en lot.
Android consulte les résultats, leur provenance et permet leur correction/rejet.
Les extractions sont **non vérifiées** ; le récit original reste intact.
La synchronisation 01B et la capture locale continuent sans IA.

**Sprint 03 :** capture vocale privée (AAC/M4A, deux minutes), réécoute, upload consenti,
transcription différée et correction humaine. Une transcription ne crée une découverte
qu’après approbation explicite. Worker STT durable séparé, adaptateurs LiteLLM multipart
et faster-whisper facultatif sans téléchargement implicite. Captures texte et sync
fonctionnent toujours sans STT.

**Sprint 03C : vraie voix française, comparaison de quatre clips.** WER regroupé
Small 7,35 % / Medium 2,45 %, temps moyens 20,8 s / 67,4 s sur i5 CPU INT8.
Medium améliore les passages importants de H1/H4 ; correction humaine toujours requise.
H2 a traversé la vraie API/worker, puis correction et approbation humaines : une
capture Room/API synchronisée, source audio et transcription brute conservées.
[Bilan et limites](docs/WHISPER_03C_FRENCH_VOICE.md). examen du propriétaire favorable à la fusion,
pas de fiabilité générale garantie.

Historique — **Sprint 03B : qualification acoustique partielle.** Small/Medium réellement testés
CPU INT8 ; deux parcours Android avec TTS vocal importé et vraie inférence réussis
techniquement, mais erreurs de sens, comparaison FAST incomplète et nouvelle voix
humaine non qualifiée. 24/24 tentatives consommées, aucun cloud/LLM. 59 JVM et 31 tests
instrumentés actifs réussis ; Lint/builds debug/release réussis. **Pas de validation
quotidienne générale ni de fusion revendiquée** : voir le
[rapport Small/Medium](docs/WHISPER_SMALL_MEDIUM_BENCHMARK.md).

Historique Sprint 03 (avant qualification acoustique 03B) :
Validation technique : 58 JVM, 29 tests Room sur Android 15 ; parcours physique WAV
synthétique → API/worker → correction → capture/sync, panne et arrêt réel du processus
réussis. Docker isolé API + workers IA/STT + faux fournisseurs réussi. Les contrôles
visuels du microphone sont détaillés dans [ANDROID_VALIDATION](docs/ANDROID_VALIDATION.md).

**Limite du Sprint 03 initial** : LiteLLM répond sur 4000 plutôt que 8080,
quatre alias chat/cloud et aucun modèle STT déclaré. Route audio présente, sans
transcription réelle effectuée. Aucun modèle Whisper alors chargé ni nouvel appel Qwen. Un contrôle chat ERNIE
synthétique explicitement autorisé a réussi le 17 novembre ; aucune note/audio personnel
transmis et aucun cloud automatique activé. [Audio](docs/AUDIO_PIPELINE.md) · [LiteLLM](docs/LITELLM_INTEGRATION.md) ·
[Qualification Whisper](docs/WHISPER_QUALIFICATION.md).

Sprint 02C clos après examen humain, PR #23 fusionnée : **« Qualification favorable
pour un pilote supervisé ; fiabilité générale et exactitude factuelle non garanties. »**
Prompt `memopousse-extract-3` conservé. Les faits restent non vérifiés.
[Qualification Qwen](docs/QWEN_FINAL_QUALIFICATION.md) · [publication/CI](docs/PROGRESS.md).

## Cartes locales — Sprint 04A

Depuis une découverte, **Créer une carte de révision** permet de saisir une question
et sa réponse sans modifier la source. **Réviser** depuis Accueil ouvre les cartes,
le quiz avec révélation explicite, l'historique et les indicateurs de difficulté.
Tout reste sur le téléphone, hors ligne, sans IA ni planificateur. Une autoévaluation
ne prouve pas une mémorisation. [Fonctionnement et limites](docs/REVIEW_CARDS.md).

**Sauvegarde pédagogique locale (04B-1)** : Paramètres → Sauvegarde et restauration.
Archive JSON v2 (lecture v1 maintenue) vérifiable des découvertes, cartes, sessions et évaluations ; aperçu,
confirmation et restauration transactionnelle sans écrasement ni envoi réseau.
Fichier non chiffré, sans audio, secrets ou configuration serveur.
Voir [format, récupération et limites](docs/BACKUP_RESTORE.md).

Historique 04A : migration Room 4→5 additive ; backend alors inchangé. Validation :
[PROGRESS](docs/PROGRESS.md), examen en PR avant fusion.

## Backend

Python 3.12 ou supérieur. Depuis la racine :

```bash
python3 -m venv .venv
source .venv/bin/activate
python -m pip install './backend[dev]'
cp .env.example .env
python -c 'import secrets; print(secrets.token_urlsafe(32))'
```

Renseigner le jeton généré dans `.env` (ne jamais committer ce fichier), puis :

```bash
set -a
source .env
set +a
cd backend
uvicorn app.main:app --host 127.0.0.1 --port 8098 --no-access-log
```

Lancement conteneur alternatif : `docker compose up --build -d` après configuration
de `.env`. L'écoute est limitée à `127.0.0.1:8098`. Aucun service existant n'est modifié.
Le serveur refuse de démarrer sans jeton explicite d'au moins 32 caractères.

```bash
curl http://127.0.0.1:8098/health
curl -H "Authorization: Bearer $MEMOPOUSSE_API_TOKEN" http://127.0.0.1:8098/api/v1/ingestions
```

Les envois Android nécessitent une configuration et une activation explicites ;
les anciennes notes restent locales sans accord séparé.
[API](docs/API.md) · [Déploiement](docs/DEPLOYMENT.md) · [Sécurité](docs/SECURITY.md).

## Android

Java 17, Android SDK 36 et Build Tools 35.0.0 ; Android 8.0/API 26 minimum.
Configurer `ANDROID_HOME` ou `android/local.properties` avec `sdk.dir`.

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

APK debug : `android/app/build/outputs/apk/debug/app-debug.apk` (version 0.3.0).
Le SHA-256 et les preuves de build sont dans le rapport Android.
ID debug : `com.nikodindon.memopousse.debug`.
Le français est la langue par défaut ; les ressources anglaises suivent la langue du système.

Après compilation, brancher un téléphone autorisé, puis depuis la racine :

```bash
adb devices -l
./scripts/test-adb.sh SERIAL
# Depuis le venv backend dev, test réseau complet avec backend isolé :
python scripts/test-sync-adb.py SERIAL
# Même scénario avec extraction synthétique, panne et reprise :
python scripts/test-sync-adb.py --ai SERIAL
```

Le script ADB utilise l’instrumentation directe sans désinstallation ni effacement
des données. Le banc réseau crée son propre backend loopback/base/secret et retire
ses notes, configuration, tunnel et fichiers synthétiques. Il refuse de remplacer
un serveur personnel configuré. N’utilisez pas le runner connectedDebugAndroidTest
sur des notes à préserver : son nettoyage peut désinstaller le package cible.

## Serveur personnel sur Android

Dans Paramètres → Serveur personnel : origine HTTPS, jeton API, activation puis
Enregistrer le serveur. Tester la connexion vérifie /ready (auth, base et protocole).
Le champ jeton est masqué ; vide, il conserve le secret uniquement pour la même
origine. La case d’envoi des découvertes existantes est décochée par défaut.
La capture reste locale pendant les pannes ; WorkManager reprend automatiquement.
Une suppression distante modifiée produit un conflit, sans écrasement.

[Configuration, migrations et résolution](docs/SYNCHRONIZATION.md).
Pour le debug, seul HTTP vers 127.0.0.1 est autorisé pour ADB reverse. La release
exige HTTPS, y compris via Tailscale. Le guide décrit Serve sans activer de service
ni modifier l’infrastructure du propriétaire.

## Validation et suite

```bash
./scripts/test-backend.sh
ruff check backend
ruff format --check backend
```

La CI conserve trois jobs : backend, Android et container. Android teste le JVM,
Lint et les APK debug/release et compile les tests instrumentés ; les tests physiques
sont lancés séparément par ADB. Voir [PROGRESS](docs/PROGRESS.md) pour les runs
réellement observés. Dependabot reste configuré. Audio/quiz/FSRS ne sont pas commencés.

## Analyse IA facultative

Configurer le fournisseur côté serveur, puis autoriser le traitement séparément dans
Paramètres → Analyse IA du serveur. Un proxy local routant vers le cloud exige aussi
le consentement cloud. Le worker Docker est facultatif (`--profile ai`) ; l’API de
captures reste autonome. Voir [pipeline, configuration LiteLLM/llama-server, limites
et sauvegardes](docs/AI_PIPELINE.md). Aucun modèle lourd n’est installé par MemoPousse.

[Architecture](docs/ARCHITECTURE.md) · [Décisions](docs/DECISIONS/0001-local-first.md) ·
[Feuille de route](docs/ROADMAP.md) · [Continuité Codex](AGENTS.md).

Licence [Apache-2.0](LICENSE). Le dépôt doit rester privé tant que le propriétaire
n'a pas explicitement autorisé son ouverture.

## Transcription facultative

Installer FFmpeg sur l’hôte (déjà inclus dans l’image). Fournir un vrai identifiant
STT et sa destination via les variables `.env.example` ; secrets dans un fichier
protégé monté en lecture seule, jamais dans l’APK. Lancer `docker compose --profile stt
up -d` uniquement après configuration explicite. Le profil `ai` reste indépendant.
Ne pas appliquer cette commande à une infrastructure personnelle pendant un simple test.
Voir les règles de réseau conteneur/hôte et consentement dans le guide LiteLLM.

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

## Propositions de cartes IA — Sprint 04B-2

Depuis une connaissance **vérifiée par vous**, demander des propositions après un
consentement distinct, puis modifier/accepter/rejeter chaque question. Aucune carte
n'entre automatiquement dans les quiz. Provenance consultable et révisions conservées ;
validation personnelle et citation ne constituent pas une garantie factuelle.

Archive pédagogique v2 incluant les cartes IA acceptées et leur provenance ; anciennes
archives v1 toujours restaurables. JSON non chiffré, sans audio ni secrets. Room6 et
backend SQLite6 utilisent des migrations additives. [Contrat et limites](docs/AI_CARD_PROPOSALS.md).
Développement testé avec fournisseurs simulés ; aucun appel Qwen réel de ce sprint.
PR #28 en brouillon : parcours physique avec fournisseur simulé, migrations, quiz et
SAFv2 validés sur Android15. Qualité Qwen réelle et TalkBack complet non qualifiés.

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

## État actuel — Sprint05B (23 novembre2026)

05A est fusionné par PR#30 en05758e6. Les mentions de brouillon/exclusion05B dans
les comptes rendus précédents sont historiques. Le parcours quotidien05B est
fusionné par PR#35/mainceaebf5. Les résultats et limites du parcours restent
conservés ; la préparation des rappels relève désormais du Sprint06A séparé.
[Documentation du parcours](docs/DAILY_REVIEW.md).

## État actuel — Sprint06A

05B fusionné PR#35/mainceaebf5. Paramètres → **Rappels de révision** prépare un accord
volontaire désactivé par défaut, horaires/jours, silence, report24h et vacances.
**Aucune notification n'est programmée ou envoyée en06A, aucune permission demandée.**
Moteur de décision local testable, indépendant des IA ; préférences exclues des sauvegardes.
[Politique, refus et limites06B](docs/REMINDER_POLICY.md). Les mentions antérieures de
05B en brouillon sont historiques. Le Sprint06B n'est pas commencé.
