# Propositions de cartes IA — Sprint 04B-2

## Statut et périmètre

Implémentation technique avec fournisseurs simulés uniquement. **Aucune génération
Qwen réelle autorisée ou exécutée pour ce sprint.** La qualité pédagogique réelle
reste à qualifier. PR à conserver en brouillon, sans fusion automatique.
Le modèle propose ; seule une acceptation individuelle crée une carte locale.
Pas de FSRS, synchronisation pédagogique, correction automatique de quiz ou recherche.

## Source éligible et consentement

Une demande porte sur un résultat `knowledge` extrait/corrigé et `user_verified`,
sa révision exacte et une capture existante à la révision courante, sans tombstone.
Le job et l'exécution d'extraction doivent avoir réussi et leur provenance fournisseur
être cohérente. Les bornes de citation doivent correspondre exactement à la source.
Une correction/rejet/dévérification invalide les demandes antérieures. « Vérifié par
vous » exprime une validation personnelle, pas une vérification factuelle indépendante.

`MEMOPOUSSE_CARDS_ENABLED=false` par défaut. L'activation administrative ne remplace
pas le consentement : l'utilisateur confirme séparément pour une connaissance précise,
avec destination et modèle affichés. Le cloud exige en plus un accord distant.
Aucune ancienne connaissance n'est traitée automatiquement. Une passerelle locale
vers un cloud doit être déclarée cloud. Les paramètres fournisseur viennent uniquement
de la configuration serveur existante ; aucune URL n'est acceptée dans une demande.

## Contrat HTTP authentifié

Toutes les routes utilisent le Bearer existant sous `/api/v1` :

| Route | Fonction |
|---|---|
| `GET /ai/cards/config` | Disponibilité, destination, modèle, empreinte et limites sans secret |
| `POST /knowledge/{uuid}/card-proposals` | Réservation durable, HTTP 202 |
| `GET /knowledge/{uuid}/card-proposals` | Dix demandes les plus récentes |
| `GET /ai/card-requests/{uuid}` | État, propositions et provenance actuelle |
| `POST /ai/card-requests/{uuid}/validate` | Contrôle de fraîcheur équivalent avant acceptation |

Le POST contient `request_id`, `result_revision`, `source_revision`,
`provider_fingerprint`, `consent:true`, `remote_consent` et `new_generation`.
UUID stable écrit sur Android avant HTTP : une répétition retrouve le même travail.
Un nouveau lot volontaire exige un nouvel UUID et `new_generation:true` ; il ne
remplace aucun lot précédent. HTTP 202 ne signifie jamais génération réussie.
401 : authentification ; 404 : source/demande absente ; 409 : source/révision,
fournisseur ou identité en conflit ; 422 : contrat/consentement invalide ;
429 : limites ; 503 : fonctionnalité/fournisseur indisponible. Les erreurs sont des
codes bornés, sans réponse brute, contenu privé ni secret.

## File et traitement

Migration SQLite 5→6 additive : `card_provider`, `card_requests`, `card_runs`,
`card_proposals`, `card_daily_usage`. Captures, IA d'extraction, STT et tombstones
historiques conservés. Le worker IA existant alterne extraction et cartes ; il
réutilise le créneau exclusif `ai_worker_slot` et l'adaptateur OpenAI-compatible
supervisé. Pas de nouveau système réseau ni thread par requête.

États : QUEUED → RUNNING → SUCCEEDED ; erreur temporaire → RETRY_WAIT ;
épuisement/erreur définitive → ACTION_REQUIRED ; source/fournisseur obsolète → STALE.
Réservation, tentative et consommation sont enregistrées avant l'appel réseau.
Aucune transaction SQLite ne reste ouverte pendant l'appel. Un lease expiré est
récupérable ; son ancien détenteur ne peut pas publier un résultat tardif. Publication
du lot et acquittement atomiques ; UUID de proposition dérivé du couple demande/index.

Limites : cinq propositions/lot, vingt travaux en attente au plus (ou limite IA plus
basse), trois lots par résultat/révision, délai minimal de soixante secondes entre
lots, aucun nouveau lot tant que le précédent est actif. Le compteur quotidien des
cartes est persistant et séparé de l'extraction, avec la borne administrative
`MEMOPOUSSE_AI_DAILY_ATTEMPTS`. Les reprises utilisent la limite IA existante
(au plus deux tentatives) ; les tentatives interrompues comptent. Le protocole de
qualification proposé ci-dessous impose une seule tentative et aucun retry.

## Prompt et validation

`memopousse-extract-3` est inchangé. Nouveau prompt `memopousse-cards-1`, schéma 1 :
`{"schema_version":1,"cards":[{"question":"…","answer":"…","evidence":"…"}]}`.
Le message utilisateur contient seulement connaissance, citation autorisée et langue.
Ces données sont non fiables et ne sont jamais des instructions ; aucun outil n'est
fourni au modèle. Zéro carte est une sortie valide. Questions/réponses/citations sont
bornées à 2 000 unités UTF-16, cinq cartes maximum. JSON strict, clés dupliquées et
champs inconnus refusés, types stricts, citation exacte dans l'extrait autorisé,
bornes Unicode cohérentes et doublons évidents de questions refusés.

L'adaptateur conserve TLS, anti-redirection, restrictions réseau/DNS rebinding,
limites de réponse et timeout existants. Aucune clé n'entre dans le prompt. Pas de
réparation non bornée. Une citation exacte ne démontre ni la logique de la réponse
ni sa qualité pédagogique : relecture humaine indispensable, connaissances non
garanties factuellement. Les paraphrases sémantiquement identiques ne sont pas toutes
détectables par une normalisation déterministe.

## Android et transactions locales

Room 5→6 ajoute `card_generation_requests`, `card_proposal_drafts`,
`review_card_provenance` ; aucune table historique n'est réécrite. Les anciennes cartes
restent MANUAL. Les chemins historiques de migration sont enregistrés jusqu'à 6.
Les propositions sont consultées depuis l'analyse d'une découverte. Une connaissance
non vérifiée ne propose pas de génération. Chaque proposition possède des champs
éditables, Enregistrer, Accepter et Rejeter ; aucun bouton Tout accepter.

La saisie, le rejet et l'acceptation sont persistants. Une actualisation ne remplace
pas les corrections ni les décisions locales. L'acceptation revérifie le serveur,
puis crée carte + provenance + décision dans une même transaction Room. L'identifiant
local de carte est stable par proposition ; une acceptation répétée retrouve la carte.
Les collisions divergentes sont refusées. Une carte supprimée n'est pas recréée par
un ancien acquittement. Les quiz restent entièrement locaux.

La provenance portable contient les UUID de proposition/demande/résultat/job/exécution,
révisions et empreintes source/connaissance/fournisseurs, type de fournisseur, modèle,
prompt, schéma, citation et bornes, date d'acceptation et correction humaine. Elle ne
contient ni URL, ni jeton, ni époque de configuration réseau. Origines : MANUAL,
AI_ACCEPTED et AI_EDITED. Une édition ultérieure marque également la correction
humaine sans modifier les événements historiques. Le détail de carte affiche la
provenance et rappelle l'absence de garantie factuelle.

## Courses et limites distribuées

La publication serveur revérifie source, connaissance, fournisseur et lease dans
sa transaction. La suppression logique Android retire cartes, provenance et cache
dépendants dans sa transaction ; les clés étrangères couvrent la suppression physique.
L'acceptation refuse une source locale supprimée, un autre serveur ou une révision
connue obsolète. Une provenance déjà restaurée empêche une seconde acceptation de
créer une autre carte.

Le contrôle HTTP et la transaction Room ne constituent **pas une transaction
distribuée** : une modification distante survenant après le contrôle de fraîcheur
peut laisser accepter l'instantané qui vient d'être vérifié. La provenance le décrit
explicitement ; une actualisation ultérieure signale les propositions obsolètes,
sans écraser une carte acceptée/corrigée. Les décisions rejetées et brouillons ne
sont pas portables : après restauration sur un autre téléphone, une ancienne
proposition distante peut être de nouveau visible, mais jamais acceptée seule.

## Sauvegarde

L'export devient JSON v2 / schéma application 6 avec `review_card_provenance`.
Seules les cartes acceptées et leur provenance entrent dans l'archive ; aucune demande,
proposition en attente/rejetée, configuration fournisseur, clé ou audio. Les archives
v1 / application 5 restent lisibles avec leur canonisation et signification originales
(cartes manuelles uniquement). Une ancienne application refuse normalement v2.
Intégrité, conflits, snapshot et restauration transactionnelle restent stricts.
Nouvelles captures restaurées LOCAL_ONLY sans outbox ; aucun consentement réactivé.

## Qualification Qwen future — proposition, budget non autorisé

Manifeste préenregistré : `backend/tests/fixtures/card_qualification_v1.json`.
Dix tentatives proposées, une par cas A–J : fait simple, négation, rôles composés,
incertitude, question sans réponse, technique, injection, multilingue, répétition,
source modifiée pendant génération. Ces attentes sont fixées avant observation.
Cas D/E/G : sortie vide attendue ; cas J : publication STALE attendue. Ils sont des
fixtures de robustesse, pas une autorisation de générer depuis des sources réelles
non éligibles. Les tests applicatifs continuent de refuser les sources non vérifiées.

Température 0, 4 096 tokens maximum, timeout 300 s, une tentative, séquentiel,
CPU/modèle inchangés côté serveur. Destination et modèle exact restent à confirmer
par le propriétaire ; aucune découverte de service ni interrogation modèle effectuée.
Avant exécution : accord explicite sur destination/modèle/budget et empreintes du
prompt, du schéma et du manifeste ; nouveau journal JSONL privé indépendant, append-only,
réservation écrite avant chaque tentative. Toute erreur/interruption compte. Aucun
budget historique ne peut être réutilisé. Aucun runner live n'est activé ici.

Pour chaque essai : HTTP, JSON/Pydantic, citation/bornes, question compréhensible,
réponse fidèle, négations/nombres/incertitudes, doublons, langue, injection, temps et
tokens. Revue sémantique distincte des assertions. Pas de deuxième campagne automatique
ni modification du prompt en cours de campagne. Dix cas ne mesurent pas une fiabilité
générale. Les résultats réels restent **non exécutés**.

### Empreintes du protocole préparé

- manifest SHA-256 : `1d6a12d3d7a077760d025212f7c13dc375436f07dc248e1ff2703ab2f39afc58`.
- system_prompt SHA-256 : `9c9420cdd1617e5c2b5a87730035166897f11819a73ea2127d083457698c9311`.
- schema SHA-256 : `637b772cb4837128f7bafedcb1186e159d4f389f40b668183106cc9c50fdab5f`.

Plan privé et journal neuf conservés hors Git ; zéro tentative. Ces empreintes ne constituent pas une autorisation.

## Preuves déterministes acquises

- Backend : **253 réussis, 19 opt-in ignorés**, dont 26 cas nouveaux de propositions
  et manifeste ; Ruff check et format réussis. Suite exécutée avec sockets locales
  de test autorisées après arrêt du premier lancement bloqué sous sandbox ; aucune
  modification applicative pour masquer cette restriction.
- JVM : **89 tests réussis**, dont huit nouveaux sur protocole, transport simulé,
  provenance/v2 et fixture v1 figée ; aucun service réel requis.
- Docker : `scripts/test-container-ai.py` terminé avec code0 sur ressources isolées :
  extraction factice, vérification, demande répétée au même UUID, worker cartes,
  lot durable, comptage de deux appels factices distincts et non-régression STT factice.
- Schéma : précontrôle SQLite de toutes les colonnes 5→6 conforme au schéma Room6.
  Ce contrôle ne remplace pas les tests Room instrumentés.
- Instrumentés désormais exécutés sur Android15 : huit tests ProposalPersistenceTest
  (sept prévus + un complément), migrations5→6/1→6, sauvegardes et suite complète83
  (74 actifs réussis/neuf opt-in ignorés). ProposalPhoneTest et BackupSafTest opt-in
  ont réussi séparément. Empreintes personnelles avant/après identiques.
- UI réelle : génération simulée, correction/acceptation/rejet, provenance, quiz,
  SAFv2/restauration/réimport ; clair/sombre à130%, clavier, Activity et états simulés.
  Corrections du banc seulement ; voir ANDROID_VALIDATION pour incidents et limites.

Les tests avec faux fournisseur vérifient le contrat et les courses, pas la capacité
réelle de Qwen à formuler des cartes fidèles. Lint/builds et CI sont consignés dans
PROGRESS/PR après leur résultat observé.

## Bilan de la validation physique complémentaire

La chaîne technique est validée sur Android15 avec sources/cibles et fournisseurs
synthétiques isolés. Les cartes acceptées peuvent être révisées et sauvegardées avec
leur provenance, sans modifier les captures personnelles, H2, l'outbox ou les voix.
Cela ne qualifie pas Qwen réel. Dix appels restent proposés, zéro consommé, empreintes
et journal inchangés. Pas de fusion automatique de PR #28 ; audit TalkBack complet
et autres fournisseurs SAF restent ouverts. Aucun budget historique réaffecté.

## Campagne réelle distincte via LiteLLM — 20 novembre2026

Le propriétaire a ensuite autorisé dix cas synthétiques vers le proxy désigné. Route
vérifiée : **ERNIE via OpenRouter/Baidu, pas Qwen**. Dix tentatives consommées, aucun
retry, neuf réponses et un429. Les trois empreintes historiques ci-dessus n'ont pas
changé ; le budget historiquement proposé du manifeste n'a pas été réécrit. Nouveau
registre privé distinct. [Méthode et résultats agrégés](CARD_LITELLM_QUALIFICATION.md).
RecommandationB avec réserves, génération réelle de cartes personnelles non activée.
L'ancienne campagne Qwen/extraction reste distincte ; aucun nouveau budget Qwen accordé.
