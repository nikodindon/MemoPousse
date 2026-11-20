# Qualification des cartes via LiteLLM — prévol du 20 novembre 2026

## Campagne autorisée, distincte des historiques

Le propriétaire autorise au plus dix inférences synthétiques A–J, une par cas, sans
retry ni réparation, séquentielles. Manifeste card_qualification_v1 inchangé (il porte
historiquement PROPOSED_NOT_AUTHORIZED). L'accord courant est consigné dans un nouveau
registre privé sous artifacts/qualification/cards-litellm-20261120-v1, sans réutiliser
le registre préparatoire Qwen, ni les journaux STT/extraction. Aucun traitement personnel.

Les trois empreintes figées dans AI_CARD_PROPOSALS sont contrôlées avant démarrage.
Prompt memopousse-cards-1 et schéma1 inchangés. Données/prévisions A–J inchangées.
Un verdict JSON/Pydantic/citation/cardinalité est distinct de la revue pédagogique
Codex, qui n'est pas une approbation humaine du propriétaire. Le cas J teste la
publication obsolète, séparément de la qualité de ses éventuelles questions.

## Prévol sans génération

Base effective http://127.0.0.1:4000/v1 ; API LiteLLM1.109.0 ; readiness/liveliness et
catalogue authentifiés répondent200. Statut Docker unhealthy malgré readiness healthy,
sans redémarrage ni modification. Quatre alias existants ; le groupe directement
sélectionné openrouter-pool possède22 déploiements, tous vers le même modèle distant
OpenRouter : baidu/ernie-5.5-flash-preview:free. Least-busy répartit les clés, pas les
modèles. Les alias cloud sont liés au groupe actif ; ils ne sont pas utilisés ici.
Ollama-pool reste exclu (autre route). Aucune clé n'est affichée/copiedansle dépôt.

Le [catalogue officiel des endpoints](https://openrouter.ai/api/v1/models/baidu/ernie-5.5-flash-preview%3Afree/endpoints)
annonce Baidu, révision publicisée20261110, tarifs entrée/sortie0, température et max_tokens
supportés, plafond de complétion supérieur à4096. Il s'agit d'une qualification **ERNIE
via LiteLLM/OpenRouter**, pas de Qwen. La version des poids réellement servis n'est
pas inspectable ; les métadonnées/réponses annoncées font foi avec cette limite.
Les rôles système sont prévus dans le [contrat Chat Completions](https://openrouter.ai/docs/api_reference/overview).

Aucun fallback configuré dans les trois catégories du routeur ; le catalogue expose
un endpoint gratuit Baidu pour cet identifiant. RPM configuré20, espacement minimal
3,2s entre débuts d'appels ; quota quotidien restant non connu. Les [limites OpenRouter](https://openrouter.ai/docs/api_reference/limits)
restent applicables : une erreur compte, aucune reprise. Aucun achat/crédit ajouté.

Le routeur personnel a num_retries2 par défaut ; son client fournisseur a max_retries0.
Le runner envoie x-litellm-num-retries:0 par requête. La priorité de cet en-tête est
[documentée par LiteLLM](https://docs.litellm.ai/docs/routing) et confirmée en lecture seule
dans le code1.109.0 installé (test explicite is not None préservant zéro). Aucun réglage
persistant du proxy n'est changé. Ses éventuels compteurs de retries/fallback/coût sont
contrôlés dans les réponses ; une valeur non nulle interrompt la campagne.

## Paramètres et isolation

Température0, sortie4096, json_modefalse, une tentative, source/fr selon manifeste.
**Écart annoncé avant génération : timeout300s proposé réduit à120s**, plafond cloud
AISettings ; private_gatewaytrue pour le proxy loopback, kindcloud. Paramètres de test
uniquement, sans toucher .env, consentements ou empreintes de production.

Le secret provient uniquement de l'environnement protégé du conteneur désigné,
lu en mémoire ; jamais en argv, JSON de résultats ou logs. Aucun accès à d'autres clés.
L'adaptateur OpenAI-compatible existant conserve DNS épinglé, blocages réseau/TLS,
interdiction des redirections, taille bornée et processus supervisé. Mode à tentative
unique explicite, désactivé par défaut ; métadonnées bornées facultatives, pas de contenu
brut dans les exceptions. Aucune modification du prompt ou des règles de parsing.

Runner scripts/qualify-card-proposals.py : import sans réseau/inférence, --run et
MEMOPOUSSE_TEST_CARDS_LITELLM_CONFIRMED=true requis. Il contrôle à nouveau route, image,
prix et paramètres avant chaque réservation. Journal verrouillé append-only, fsync
avant émission ; réservation sans résultat reste consommée, aucun rejeu et refus de
la onzième tentative. Une incohérence/ligne tronquée impose arrêt, jamais remise à zéro.
Un modèle/route inattendu, prix/retry/fallback non nul ou erreur de configuration arrête
les appels suivants. Aucun autre modèle n'est essayé.

J utilise Store/AIStore/CardStore/CardWorker réels sur SQLite synthétique privée,
avec extraction injectée sans inférence puis vérification synthétique. Un signal
REQUEST_SENT du processus HTTP déclenche une correction révisionnée avant livraison
de la réponse au worker ; aucun verrou SQLite durant l'appel réseau. Publication
attendue STALE et zéro proposition persistée. Une seule inférence est possible.

Les sorties réelles, citations et revues détaillées restent privées hors Git ; seuls
méthode/critères/résultats agrégés peuvent être publiés ici. Le bilan sera ajouté après
exécution, sans altérer les attentes ni lancer une seconde campagne. Le budget ne
rouvre aucun historique Qwen/Whisper et n'autorise pas les notes personnelles/FSRS.
