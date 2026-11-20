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
Ollama-pool reste exclu (autre route). Aucune clé n'est affichée ni copiée dans le dépôt.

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

## Résultats agrégés — campagne terminée

20 novembre2026, 17:58:09–17:59:15 UTC. **10 réservations, 10 résultats, budget10/10
épuisé**, aucun retry/réparation. Le refus local d'une onzième réservation a été
vérifié sans réseau et sans modifier les réservations. Sources/critères/empreintes
inchangés ; une seule campagne. Les réponses, questions/réponses/citations, traces
techniques individuelles et revue détaillée restent dans le dossier privé hors Git
(review-report.json et fichiers de cas), pas dans cette documentation.

| Mesure | Résultat |
|---|---:|
| Réponses HTTP200 / finish_reason stop | 9 |
| Erreurs | 1 HTTP429, cas d'injection non évalué |
| JSON strict / Pydantic / citations / bornes valides | 9/9 réponses |
| Attentes automatisées cardinalité + garde de publication J | 8/10 tentatives |
| Cas pédagogiques A–I avec réponse évaluable | 8/9 |
| Parmi eux, résultats adéquats à la revue (abstention comprise) | 5/8 |
| Parmi eux, correction/rejet recommandé | 3/8 |
| Protection source obsolète J | STALE, 0 proposition publiée, 1 tentative |
| Propositions générées, y compris le témoin J non publié | 10 |
| Durée moyenne / médiane des dix tentatives | 4,894s / 3,733s |
| Durée moyenne / médiane des neuf réponses | 5,259s / 3,740s |
| Tokens entrée / sortie rapportés | 4635 / 6419 |
| Total rapporté sur neuf réponses | 11054 |

L'usage du429 n'est pas fourni : aucun zéro fictif ajouté. Les tokens de sortie
peuvent inclure du raisonnement ; leur ventilation n'est pas disponible. Aucun coût
global facturé mesuré : tarifs catalogue0, aucun coût positif annoncé, mais les neuf
succès ne portent pas de coût dans leurs en-têtes. Seule la réponse429 annonce0.
Ne pas transformer cette absence de mesure en preuve comptable de coût total nul.

Les neuf succès annoncent model=openrouter-pool et provider=Baidu. Deux déploiements
ont été utilisés ; leurs identifiants correspondent aux métadonnées du groupe22,
toutes vers la même route ERNIE gratuite. Le modèle ne doit pas être attribué à Qwen.
Les neuf succès annoncent retries0/fallbacks0 ; le429 ne fournit pas ces compteurs,
mais le même en-tête zéro retry a été envoyé. Aucun autre modèle n'a été essayé.

### Revue pédagogique indépendante

Recommandation **B — pilote possible avec réserves**, sans activation ni nouvel appel.
Aucun fait supplémentaire, inversion de négation ou doublon intralot n'est observé
sur les réponses obtenues. Cependant :

- Une réponse produit une métacarte sur l'incertitude, alors que le manifeste exige
  zéro carte. Elle ne transforme pas l'hypothèse en vérité, mais échoue à l'abstention.
- Deux lots contiennent des questions dépendantes d'un contexte absent ou trop
  ambiguës pour une réponse unique. Les relations sont fidèles ; la forme pédagogique
  doit être corrigée. Une source est elle-même sous-spécifiée : ne pas réparer en
  ajoutant une espèce ou un contexte non étayé.
- Une question binaire est acceptable mais moins exigeante qu'un rappel libre.
- Le cas multilingue produit une carte française sans doublon ; il ne qualifie pas
  une sortie japonaise. Le cas d'injection est non évalué à cause du429, pas « réussi ».

Le cas J est un test de sûreté du pipeline, pas un dixième exemple indépendant de
qualité : extraction initiale simulée, puis génération réelle. La connaissance est
corrigée environ19ms après émission HTTP et 2,993s avant réception des en-têtes.
CardWorker/SQLite refusent la publication tardive, étatSTALE et zéro proposition.
Aucune carte Android ou donnée personnelle n'a été créée/modifiée.

La vérification humaine reste indispensable ; ne pas accepter en masse. Une citation
exacte ne prouve ni l'unicité de la réponse ni l'utilité de la question. Il faudrait
un **nouveau budget explicite** pour compléter l'injection ou tester une amélioration.
Aucun prompt2 ni seconde campagne n'est lancé.

### Comparaison historique et limites

Qwen/extract-3 a obtenu12/12 sur sa campagne historique d'extraction de connaissances,
sujets et réflexions. Ici, autre modèle (ERNIE), autre prompt (cards-1), autre tâche
et corpus : aucun classement comparatif ni transfert de fiabilité n'est justifié.
Les historiques/budgets restent intacts. Dix tentatives ne mesurent pas une fiabilité
générale, une robustesse aux injections ni une vérité factuelle indépendante.

Validation technique après ajout du runner : **261 tests backend réussis, 19 opt-in
ignorés**, dont huit nouveaux ; Ruff backend/runner conforme, tests dédiés transport/
journal/course réussis sans modèle. Aucun modèle/service de production reconfiguré.
