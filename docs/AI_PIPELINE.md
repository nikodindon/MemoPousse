# Pipeline IA — Sprint 02

La capture et sa synchronisation restent indépendantes de l’IA. Sans configuration,
sans consentement ou sans worker, elles fonctionnent normalement. Aucun modèle
lourd n’est chargé dans FastAPI. Aucun appel cloud n’est activé par défaut.

## Parcours et consentement

L’administrateur configure le fournisseur dans l’environnement protégé du backend
et du worker. Dans Android : Paramètres → Analyse IA du serveur, lire la destination
et le modèle, activer et enregistrer l’accord. Pour `cloud`, un accord supplémentaire
est obligatoire. Un LiteLLM local routant vers un fournisseur distant doit être
**déclaré cloud** : l’hébergement de la passerelle ne garantit pas celui du modèle.
Le type est une déclaration administrative, pas une certification réseau.

L’accord est lié à une empreinte de la destination, du type, du modèle, de la clé
et des paramètres. Un changement impose un nouvel accord ; les travaux en attente
ne sont pas transférés silencieusement. Une réaffectation explicite conserve les
limites de tentatives. Aucun secret n’est renvoyé à Android.

L’analyse manuelle concerne une capture précise, déjà synchronisée. L’automatisation
est un accord distinct, décoché initialement. Seules les **nouvelles créations** dont
`captured_at` est postérieur à cet accord et au plus cinq minutes dans le futur sont
inscrites automatiquement. Les anciennes captures, anciens clients sans date,
retards de synchronisation et répétitions ne constituent pas un consentement.
Aucun bouton d’analyse massive historique n’est ajouté.

## File durable et états

`Capture → ai_jobs → worker → adaptateur → validation → ai_results → API → Android`.
SQLite v3 ajoute `ai_consent`, `ai_jobs`, `ai_runs`, `ai_results`, `ai_reviews`,
`ai_worker_slot` et `ai_daily_usage`. La migration transactionnelle conserve les
captures, révisions et tombstones ; elle est répétable. Room reste v2, sans cache IA.

Un travail unique par UUID/révision : QUEUED → RUNNING → SUCCEEDED, RETRY_WAIT ou
ACTION_REQUIRED. La modification source rend le travail STALE ; UNANALYSED indique
son absence et DISABLED une configuration/un consentement inactif. Une absence de
worker laisse le travail en attente, sans succès fictif.

Le worker séparé réserve sous BEGIN IMMEDIATE, avec token et lease. Un slot global
sérialise les appels. Aucun verrou SQLite pendant le réseau. Un sous-processus court
supervisé borne aussi DNS/TLS/lecture ; la lease dépasse le timeout. Après crash,
le travail est récupérable, sa tentative ayant déjà été consommée. La publication
vérifie atomiquement token, lease, révision, consentement et absence de tombstone.
Un résultat tardif après modification/suppression est refusé.

Deux tentatives automatiques par cycle au maximum, quatre au total par révision,
relance explicite après 60 secondes ; backoff croissant, pas de boucle agressive.
File et budget quotidien : 100 par défaut, bornés par configuration. Les métriques
contiennent états, durées et tokens rapportés/estimés, jamais contenu ni clé. Les
compteurs quotidiens anonymes survivent aux suppressions pour conserver les limites.
Un appel fournisseur peut être répété après interruption : pas de garantie de
facturation exactement une fois ; seule la publication locale est atomique.

## Contrat et contrôle humain

Prompt `memopousse-extract-3`, schéma `1`, adaptateur `openai-chat-1`. Trois listes
indépendantes : `knowledge` (statement/theme), `explore_topics` (topic/context),
`personal_reflections` (reflection). Chaque objet possède une citation exacte,
un indice de confiance borné et, après validation, UUID, langue et provenance :
capture/révision, empreinte du texte analysé, modèle, adaptateur, versions et date.
La langue est héritée de la capture ; aucune détection multilingue parfaite promise.

Pydantic strict refuse champs inconnus, valeurs hors bornes, clés JSON dupliquées,
NaN, réponse tronquée ou citation absente. Au plus 20 éléments par liste et 30 au total.
Les positions de citation sont des points Unicode calculés côté serveur ; Android
les convertit en indices UTF-16. Une sortie invalide n’est jamais une connaissance.
La nouvelle tentative bornée sert de réparation ; aucun nettoyage permissif infini.

La capture est un message de données non fiable, séparé des instructions système.
Le modèle n’a aucun outil ni destination choisie par le texte. Une injection dans
la note ne peut changer l’URL, les credentials ou le pipeline. Cela ne garantit pas
la fidélité sémantique : une citation exacte peut soutenir un résumé erroné.
Les faits sont **non vérifiés**, la confiance est non calibrée, sans preuve de vérité.
Aucune recherche ni vérification factuelle externe n’est implémentée.

Corrections/rejets/suppressions explicites utilisent la révision du résultat. Une
correction conserve l’original IA et réinitialise la vérification. « Vérifié par vous »
est une attestation personnelle, jamais une vérification MemoPousse. Une réussite
n’est pas régénérée par répétition : les corrections humaines ne sont pas écrasées.
Une suppression de résultat efface texte/citations/historique et conserve un marqueur
anti-régénération. Une suppression de capture purge ses résultats et interdit leur
publication tardive. WAL, pages et sauvegardes peuvent conserver des traces physiques.
Les résultats d’une ancienne révision restent obsolètes, sans réimport de la capture.
La réextraction d’un succès après changement de modèle/prompt est reportée.

## Fournisseurs et lancement

Client Chat Completions OpenAI-compatible, sans SDK spécifique :
[LiteLLM](https://docs.litellm.ai/docs/proxy/client_setup/overview) et
[llama-server](https://github.com/ggml-org/llama.cpp/blob/master/tools/server/README.md).
La compatibilité effective et la qualité doivent être testées avec chaque modèle.
`JSON_MODE=true` est facultatif : tous les modèles ne le supportent pas.

Exemple **synthétique**, à adapter explicitement dans `.env` protégé (`chmod 600`) :

```dotenv
MEMOPOUSSE_AI_ENABLED=true
MEMOPOUSSE_AI_KIND=self_hosted
MEMOPOUSSE_AI_URL=http://127.0.0.1:8080/v1
MEMOPOUSSE_AI_MODEL=local-model
MEMOPOUSSE_AI_TIMEOUT=30
MEMOPOUSSE_AI_TEMPERATURE=0
MEMOPOUSSE_AI_MAX_TOKENS=2048
MEMOPOUSSE_AI_MAX_ATTEMPTS=2
MEMOPOUSSE_AI_DAILY_ATTEMPTS=100
MEMOPOUSSE_AI_QUEUE_LIMIT=100
MEMOPOUSSE_AI_JSON_MODE=false
MEMOPOUSSE_AI_PRIVATE_GATEWAY=false
```

LiteLLM distant : `KIND=cloud`, `URL=https://gateway.example/v1`, modèle déclaré,
clé via `MEMOPOUSSE_AI_KEY_FILE=/chemin/protege/llm-key`. Pour une passerelle privée
routant vers le cloud, `PRIVATE_GATEWAY=true` autorise explicitement son réseau privé,
y compris HTTP privé ; l’accord cloud demeure obligatoire. HTTP public est refusé.
Le mode désactivé est `ENABLED=false`, `KIND=disabled`. Voir `.env.example`.

Après chargement explicite de l’environnement, depuis `backend` :

```bash
uvicorn app.main:app --host 127.0.0.1 --port 8098 --no-access-log
# Dans un processus supervisé séparé, même environnement/base :
python -m app.ai_worker
# Traitement ponctuel d’un travail disponible :
python -m app.ai_worker --once
```

Docker : `docker compose --profile ai up --build -d` ajoute le worker facultatif ;
sans ce profil, la capture fonctionne. Base partagée uniquement entre API et worker,
utilisateurs non-root, port API loopback, aucun port worker, système en lecture seule.
Le loopback du conteneur est celui du conteneur : utiliser un hôte/réseau interne
explicitement configuré pour le fournisseur, pas l’adresse localhost du PC.
Ajouter un montage secret en lecture seule **aux deux services** si KEY_FILE est
utilisé ; fichier lisible par UID/GID 10001 (droits minimaux), jamais dans Git/image.
L’environnement peut être lu par l’administrateur Docker ; un fichier secret est
préférable à KEY. Ne pas exposer le fournisseur ou modifier un serveur personnel
pour exécuter les tests. Healthcheck worker : processus supervisé et accès SQLite ;
il ne promet ni disponibilité du modèle ni épuisement de la file.

## Réseau, confidentialité et erreurs

TLS système et nom d’hôte vérifiés, redirections refusées, pas de proxy implicite.
Résolution validée puis destination numérique épinglée : pas de seconde résolution
permettant un rebinding. Métadonnées cloud, link-local, multicast, plages interdites
refusées. Self-hosted autorise les destinations privées explicitement configurées ;
cloud impose normalement HTTPS/public, sauf passerelle privée autorisée ci-dessus.
Ni capture ni appel API utilisateur ne peuvent choisir une destination fournisseur.
Clés, prompts, réponses brutes et textes privés ne sont jamais journalisés.
Les erreurs exposées sont des codes fixes, pas des corps HTTP ou exceptions brutes.
Timeout/429/5xx : reprises bornées ; auth/TLS/redirection/refus/modèle incompatible :
action requise. Réponses HTTP limitées à 256 Kio ; appels et tokens bornés.

## Android et sauvegardes

Lecture explicite, aucune synchronisation bidirectionnelle générale. Android vérifie
UUID, révision, empreinte originale et citations avant affichage. Les résultats ne
sont pas conservés dans Room ; l’écran les efface en arrière-plan, à la sortie ou
au changement de configuration. Une reprise recharge ; un travail en attente est
actualisé au plus douze fois à cinq secondes par visite au premier plan. Hors ligne,
la source reste disponible, les résultats distants ne sont pas prétendus actuels.

Avant migration : sauvegarde SQLite cohérente (API sqlite3.backup, ou arrêt API et
worker avant copie), pas une copie du seul fichier actif en WAL. Restaurer dans une
base séparée avant remplacement ; préserver captures/tombstones/tables IA/consentement
et compteurs. Protéger sauvegardes et clés séparément. Une modification de fournisseur
à la restauration exige un nouvel accord. Ne jamais supprimer/recréer la base.

## Validation et limites

Tests déterministes : fournisseur HTTP synthétique, SQLite temporaire, horloge/leases
contrôlées, pannes, JSON, Unicode, injections, quotas, migrations, concurrence et
corrections humaines. `scripts/test-container-ai.py` valide API + worker dans un réseau
Docker interne sans port public. `scripts/test-sync-adb.py --ai SERIAL` exerce le vrai
transport Android/backend/worker/faux fournisseur, panne/reprise et nettoyage limité.

La qualification initiale Qwen du 15 novembre 2026 reste documentée dans
[QWEN_LIVE_QUALIFICATION](QWEN_LIVE_QUALIFICATION.md). La campagne homogène du
16 novembre ferme sa lacune de couverture : **6/6 historiques et 6/6 inédits** sur
extract-3, assertions et revue Codex indépendantes, douze appels autorisés sans retry.
[Rapport final 02C](QWEN_FINAL_QUALIFICATION.md), maintenu en PR brouillon pour examen
humain. Ces cas ne mesurent pas une fiabilité statistique générale ni la vérité.
Le contrôle humain et le consentement distinct restent nécessaires pour le pilote.
Les six tests `backend/tests/test_ai_live.py` et le parcours séparé
`test_ai_live_pipeline.py` sont optionnels et exigent
`MEMOPOUSSE_TEST_LLM_AUTHORIZED=true`, URL/modèle/type dédiés et accord cloud explicite
si nécessaire (voir leur en-tête). Ils n’utilisent jamais de clé générique découverte.
Les tests synthétiques prouvent le protocole, pas la qualité d’un vrai LLM.
Audio, quiz, FSRS, recherche web et exploration autonome restent hors périmètre.

## Compatibilité Tailscale et modèles lents — Sprint 02B

`MEMOPOUSSE_AI_TAILSCALE_HTTP_ADDRESS` est vide par défaut. Pour un fournisseur
self_hosted HTTP sur CGNAT, renseigner **son IPv4 exacte** dans 100.64.0.0/10 ; elle
et l’hôte littéral de l’URL doivent être identiques. Toutes les réponses de résolution
sont vérifiées puis la destination est épinglée. Aucun HTTP public, élargissement
cloud ou exception pour les métadonnées 100.100.100.200. Vérifier administrativement
le tunnel Tailscale chiffré : CGNAT seul ne le prouve pas. Android reste HTTPS.
L’option participe à l’empreinte de consentement, sans changer les anciennes
empreintes lorsque vide. Ne jamais la déduire d’une capture.

`MEMOPOUSSE_AI_TIMEOUT` : 30 s par défaut, borne 1200 s pour self_hosted uniquement ;
cloud reste à 120 s. Tests live : TIMEOUT/MAX_TOKENS paramétrables via le préfixe
MEMOPOUSSE_TEST_LLM_, maximum 8192 tokens toujours conservé. Le worker réserve pour
timeout+15 s, Compose attend jusqu’à 1230 s à l’arrêt. Configurations de test isolées,
aucune activation sur un serveur personnel. Le journal live facultatif (0600) suit
un budget partagé de 18 appels ; conserver le même fichier lors des reprises.
Les sorties enregistrées sont uniquement celles des fixtures synthétiques validées.
Aucune sortie brute ou donnée privée n’est journalisée en production.

## Campagne 02C terminée — aucune autorisation live restante

Le banc spécifique `test_qwen_final_live.py` reste optionnel : confirmation 02C et
journal distinct obligatoires. Les 12 générations autorisées ont été consommées.
Le journal et son archive locale sont conservés, avec verdicts automatiques et revues
Codex séparées ; aucune réinitialisation ou nouvelle campagne implicite. Les 19 cas
live au total (6 historiques, 1 pipeline, 12 campagne) restent ignorés en CI ordinaire.
Aucune modification du prompt ou du pipeline de production pendant cette qualification.

## Source vocale (Sprint 03)

Le worker STT est séparé de la file d’extraction. Une transcription n’entre dans
les captures qu’après correction/approbation humaine sur Android ; cette capture suit
ensuite la synchronisation et les consentements IA existants. Aucun appel Qwen
supplémentaire effectué pendant le Sprint 03. `memopousse-extract-3` inchangé.
Les budgets STT ne réouvrent pas les budgets Qwen épuisés. Le résultat extrait reste
non vérifié, même quand sa source est une transcription approuvée.
[Audio](AUDIO_PIPELINE.md), [qualification acoustique non réalisée](WHISPER_QUALIFICATION.md).

## Branche pédagogique 04B-2

Après vérification personnelle explicite d'une knowledge, un consentement distinct
peut créer une demande cards-1 ; extraction extract-3 reste inchangée. Worker IA partagé,
propositions durables, aucune carte publiée automatiquement. Corrections/révisions,
tombstones et changements de fournisseur invalident la publication obsolète.
[Contrats, quotas et qualification future non autorisée](AI_CARD_PROPOSALS.md).
Aucune génération réelle nouvelle n'a été exécutée pendant le développement.
