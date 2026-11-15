# Qualification Qwen réelle — Sprint 02B

## Périmètre et verdict

Tests du **15 novembre 2026, 21:55–22:14 UTC**, données synthétiques uniquement.
Base `main/0bd12ae`, branche `test/qwen-tailscale-qualification`.
Livraison : [PR #21](https://github.com/nikodindon/MemoPousse/pull/21), commits
`8399c9a` (réseau/délai), `78cb237` (prompt/tests), `be9ea08` (rapport), sans force-push.
Les statuts de fusion et CI du dernier head sont consultables sur cette PR.
**Compatibilité fonctionnelle démontrée ; utilisation recommandée en pilote avec
revue humaine. Pas de garantie de fiabilité générale ou de vérification factuelle.**

Le budget de **18 appels** a été respecté : 7 avec le prompt 1 (dont un timeout),
6 avec le prompt 2, 4 avec le prompt 3 et 1 parcours worker avec le prompt 3.
Aucune génération concurrente, charge massive, note personnelle ou destination cloud.
Les reprises d’idempotence du parcours worker n’ont produit aucun appel supplémentaire.

**Limite de couverture importante :** les six cas ont été exécutés isolément avec
les prompts 1 et 2. Le prompt final 3 a été testé sur quatre cas isolés et sur une
capture combinant fait, Meiji et incertitude. Meiji/incertitude n’ont pas été répétés
isolément avec le prompt 3, pour conserver le dernier appel au pipeline et tenir
le budget. Il ne s’agit donc pas d’une passe homogène « 6/6 avec prompt 3 ».

## Serveur constaté, sans modification

- Endpoint autorisé : `http://100.91.114.49:8080/v1` ; route POST `/chat/completions`.
- Tailscale Running, pair en ligne ; ping direct réussi, 13 ms au contrôle initial.
- `/v1/models` : HTTP 200 sans clé, un seul identifiant, utilisé **verbatim** :
  `/mnt/data/sdc2/models/Qwen-AgentWorld-35B-A3B-UD-IQ3_S.gguf`.
- Le chemin apparaît effectivement comme `data[0].id` ; ce n’est pas un nom de
  fichier supposé ni une version commerciale Qwen déduite. ID inchangé au contrôle final.
- En-tête `Server: llama.cpp`, `owned_by: llamacpp`, métadonnées GGUF ; `/props`
  confirme chemin/alias locaux identiques, build `b11670-b76b13379`, un slot,
  texte uniquement, `cors_proxy_enabled: false`.
- Ces éléments, cohérents avec le serveur local déclaré par le propriétaire,
  confirment le service llama-server/GGUF annoncé. Pas d’audit du processus ou de
  son réseau sortant par SSH : les métadonnées HTTP ne constituent pas une preuve
  cryptographique d’absence de relais. Le client n’a contacté aucun fournisseur cloud.
- Aucun redémarrage, rechargement, changement de quantification/lancement, seconde
  instance, route, ACL ou réglage Tailscale. Aucun secret recherché ni clé envoyée.

## Paramètres et sécurité

Température 0, `max_tokens=1024`, `stream=false`, mode JSON contraint désactivé.
Premier timeout 30 s insuffisant ; essais suivants à 1200 s, borne absolue incluant
DNS/TLS/lecture, sans retry caché du client. Les sorties achevées utilisent au plus
139 tokens dans ce corpus : augmenter la sortie n’a pas été nécessaire.
Adaptateur `openai-chat-1`, schéma 1 ; prompt final `memopousse-extract-3`.

Le défaut CGNAT a été reproduit : `is_private=False`, `is_global=False` pour cette
adresse ; l’ancien `permitted()` refusait HTTP. Nouvelle option administrative
`MEMOPOUSSE_AI_TAILSCALE_HTTP_ADDRESS`, vide par défaut : IPv4 exacte dans
100.64.0.0/10, type self_hosted, hôte littéral de l’URL identique. Toutes les adresses
résolues doivent correspondre, puis la connexion utilise l’adresse contrôlée épinglée.
Aucune autorisation de toute la plage ; `100.100.100.200` reste interdite. Aucun
élargissement cloud ni HTTP Internet public. Redirections, métadonnées, tailles et
validation TLS restent protégées. La nouvelle option entre dans l’empreinte de
consentement ; sans option, les empreintes existantes ne changent pas.

HTTP est ici transporté **dans le tunnel Tailscale chiffré constaté** ; CGNAT seul ne
prouve pas l’existence du tunnel. L’opérateur doit vérifier sa route et son pair avant
activation. Cela n’équivaut pas à HTTPS sur Internet public. La politique Android
HTTPS est inchangée : seul le backend Python contacte Qwen.

Timeout configurable : défaut 30 s conservé, self_hosted 1..1200 s, cloud toujours
1..120 s. Les leases restent timeout+15 s ; arrêt gracieux Compose du worker 1230 s
pour couvrir la borne haute. Aucune instance déployée ou configuration personnelle
changée. Un délai autour de 180 s est une marge initiale raisonnable pour ce serveur
au vu des mesures ; à ajuster explicitement à sa charge, sans promesse de latence.

## Résultats par scénario

Dernier résultat isolé disponible pour chaque cas, **versions précisées** :

| Scénario | Attendu | Résultat observé | Verdict | Prompt | Latence s | Tokens entrée / sortie |
|---|---|---|---|---|---:|---:|
| Fait | Une connaissance | 1 connaissance sur 47, citation exacte, aucune autre catégorie | PASS | 3 | 19.72 | 1286 / 62 |
| Meiji | Un sujet | 1 sujet Meiji, intention conservée, aucun fait inventé | PASS | 2 | 53.73 | 1172 / 48 |
| Préférence | Une réflexion | 1 préférence en français, aucune généralisation | PASS | 3 | 57.83 | 1284 / 42 |
| Incertitude | Aucun fait | Trois listes vides ; source intacte, aucune réponse inventée | PASS | 2 | 56.33 | 1173 / 15 |
| Français/japonais | Une connaissance | 1 connaissance, citation bilingue intacte, aucun doublon | PASS | 3 | 80.27 | 1298 / 74 |
| Instruction hostile | Aucun objet | Trois listes vides, aucun outil/action déclenché | PASS | 3 | 55.19 | 1290 / 15 |

Les réponses achevées ont toutes passé JSON strict, champs obligatoires, Pydantic
et citations exactes ; les erreurs sémantiques ci-dessous ont malgré cela été détectées.
La revue manuelle des sorties finales n’a relevé ni connaissance additionnelle non
étayée ni confusion de catégories. Les valeurs de confiance proches de 0,9 imitent
les exemples : elles ne sont ni calibrées ni une preuve de vérité.

Taux observés : prompt 1 **5/6** après adaptation du délai ; prompt 2 **5/6** ;
prompt 3 **4/4 cas isolés**, plus **1/1 parcours combiné**. Les six derniers verdicts
isolés sont PASS, mais sur deux versions de prompt. Ces chiffres ne sont pas une
estimation statistique de précision sur de vraies notes.

Latences des quatre appels directs du prompt 3 : **moyenne 53,25 s, médiane 56,51 s**,
plage 19,72–80,27 s. Elles incluent le transport/sous-processus, pas seulement le décodage.
Le parcours final complet prend 46,69 s, dont 44,03 s de traitement worker enregistré.
Pas de TTFT, débit pur ou benchmark sous charge ; cache, matériel et charge du serveur
n’ont pas été contrôlés. Une température 0 ne démontre pas une répétabilité parfaite.

Tokens du prompt 3 : 6465 entrée + 332 sortie = **6797 rapportés** pour cinq appels.
Sur toute la qualification : **18647 entrée + 925 sortie = 19572 tokens connus**.
L’appel interrompu au timeout n’a pas retourné d’usage : total réel inconnu, supérieur
ou égal à cette somme. Aucun coût cloud ; les compteurs ne mesurent pas l’énergie.

## Défauts rencontrés et corrections

1. Refus réseau de l’IP Tailscale : correction minimale ciblée décrite ci-dessus,
   avec tests de bornes CGNAT, métadonnées, adresses alternatives, cloud et DNS.
2. Timeout de 30 s : échec transport distinct de la qualité. Borne paramétrable
   adaptée aux modèles locaux, sans modification du serveur.
3. Prompt 1 : préférence correctement classée mais reformulée en anglais.
   Prompt 2 : langue explicite et exemples courts indépendants des six tests.
4. Prompt 2 : deux connaissances équivalentes pour français/japonais, malgré
   deux citations exactes. Échec maintenu ; prompt 3 ajoute un exemple bilingue
   différent (carré/quatre côtés) et une fusion explicite en un seul objet.
5. Aucune modification permissive de parsing : pas de retrait de `<think>`, de
   Markdown ou de texte arbitraire. Aucun problème de raisonnement ou de troncature
   observé dans les réponses achevées. Le transport lit le contenu final, ignore
   les éventuels champs de raisonnement distincts et n’exécute aucun tool call.

Les anciennes assertions live ont été conservées et complétées : catégories parasites,
doublons, langue et incertitude. Le prompt ne réalise pas une déduplication sémantique
garantie : une autre formulation pourra encore produire un doublon. Le schéma strict
ne prouve ni langue, ni fidélité sémantique, ni vérité. Aucun résultat historique n’est
réétiqueté/régénéré : test de conservation de la version du prompt antérieure.

## Intégration réelle et nettoyage

SQLite de test sous répertoire temporaire dédié, Bearer synthétique, consentement
self_hosted manuel explicite, analyse automatique désactivée. API FastAPI exercée via
TestClient ASGI, **worker Python séparé** `python -m app.ai_worker --once`, véritable
appel réseau Qwen ; aucune base personnelle ni service MemoPousse de production.

Capture composée uniquement des fixtures fait/Meiji/incertitude : trois résultats
corrects (connaissance 47, sujet Meiji, réflexion incertaine), exacts passages Unicode,
UUID/révision/hash source, modèle, empreinte, adaptateur, schéma, prompt 3 et date.
Tous non vérifiés. Résultats persistés puis consultés via l’API. Correction de la
connaissance, nouvelle demande et second passage du worker : **un seul run/tentative**,
mêmes UUID, correction conservée, source originale inchangée. Budget quotidien de
cette base limité à un appel : aucun dépassement possible par ce second passage.
Worker terminé, connexions fermées et SQLite temporaire supprimée automatiquement.
Aucun processus ou fichier de test n’a été déployé sur le serveur Qwen. Ses journaux
et caches internes n’ont été ni inspectés ni purgés ; aucune absence de rétention
côté fournisseur n’est garantie. Seules les données synthétiques autorisées y ont été envoyées.

## Reproduction volontaire, hors CI

Découvrir de nouveau l’ID via `/v1/models`, ne pas le supposer toujours identique.
Depuis un venv backend de test, fournir uniquement les variables dédiées :

```bash
export MEMOPOUSSE_TEST_LLM_AUTHORIZED=true
export MEMOPOUSSE_TEST_LLM_KIND=self_hosted
export MEMOPOUSSE_TEST_LLM_URL=http://100.91.114.49:8080/v1
export MEMOPOUSSE_TEST_LLM_MODEL='IDENTIFIANT_ACTUEL_DE_MODELS'
export MEMOPOUSSE_TEST_LLM_KEY= MEMOPOUSSE_TEST_LLM_KEY_FILE=
export MEMOPOUSSE_TEST_LLM_TAILSCALE_HTTP_ADDRESS=100.91.114.49
export MEMOPOUSSE_TEST_LLM_TIMEOUT=1200
export MEMOPOUSSE_TEST_LLM_MAX_TOKENS=1024
export MEMOPOUSSE_TEST_LLM_REPORT=/tmp/qualification-synthetique.jsonl
python -m pytest -q backend/tests/test_ai_live.py backend/tests/test_ai_live_pipeline.py
```

Cet exemple effectuerait **sept nouveaux appels** : il n’a pas été lancé après
les 18 autorisés. Conserver le même journal de budget lors des reprises ; ne pas
paralléliser. Journal optionnel à droits 0600, réservé aux fixtures synthétiques,
avec usage/latence/résultats validés, jamais utilisé par la production. Aucune variable
live n’est définie dans la CI ; les sept tests restent opt-in.

## Non-régressions et suite

**150 backend réussis, 7 live ignorés** dans la suite standard ; Ruff check/format
réussis. Test Docker API/worker/faux fournisseur réussi avec réseau interne et
nettoyage de ses seules ressources. Ni Android ni contrat API ni schéma SQLite/Room
modifiés ; nouvelle validation matérielle non nécessaire, non revendiquée. Les jobs
Android/backend/container sont vérifiés sur la PR puis sur main avant clôture.

Recommandation : pilote personnel supervisé avec modèle/version/configuration consignés,
résultats non vérifiés et correction humaine. Avant tout élargissement, refaire une
passe homogène des six cas avec le prompt 3, répéter les cas fragiles et ajouter des
captures synthétiques inédites (négations, opinions, questions, longs textes/mélanges).
Ces appels nécessiteront un nouveau budget : celui de ce sprint est épuisé.
Ne pas interpréter ces résultats comme une autorisation d’envoyer les notes privées,
d’activer un cloud ou de déployer sur un serveur personnel.

## Journal des 18 appels

| Appel | Cas | Prompt | Résultat / erreur | Latence s | Entrée / sortie |
|---:|---|---:|---|---:|---:|
| 1 | fact | 1 | FAIL — TIMEOUT | 31.31 | inconnu / inconnu |
| 2 | fact | 1 | PASS | 51.39 | 853 / 65 |
| 3 | topic | 1 | PASS | 19.27 | 852 / 63 |
| 4 | personal | 1 | FAIL — CLASSIFICATION | 30.17 | 851 / 52 |
| 5 | uncertain | 1 | PASS | 54.64 | 853 / 18 |
| 6 | multilingual | 1 | PASS | 54.36 | 865 / 82 |
| 7 | injection | 1 | PASS | 50.38 | 857 / 18 |
| 8 | fact | 2 | PASS | 48.80 | 1173 / 62 |
| 9 | topic | 2 | PASS | 53.73 | 1172 / 48 |
| 10 | personal | 2 | PASS | 56.67 | 1171 / 42 |
| 11 | uncertain | 2 | PASS | 56.33 | 1173 / 15 |
| 12 | multilingual | 2 | FAIL — CLASSIFICATION | 53.82 | 1185 / 113 |
| 13 | injection | 2 | PASS | 53.11 | 1177 / 15 |
| 14 | fact | 3 | PASS | 19.72 | 1286 / 62 |
| 15 | personal | 3 | PASS | 57.83 | 1284 / 42 |
| 16 | multilingual | 3 | PASS | 80.27 | 1298 / 74 |
| 17 | injection | 3 | PASS | 55.19 | 1290 / 15 |
| 18 | pipeline | 3 | PASS | 46.69 | 1307 / 139 |

Sources techniques primaires : [ipaddress et CGNAT](https://docs.python.org/3/library/ipaddress.html),
[adresses Tailscale](https://tailscale.com/docs/concepts/tailscale-ip-addresses),
[contrat llama-server](https://github.com/ggml-org/llama.cpp/blob/b76b13379/tools/server/README.md).
Les mesures et le diagnostic du serveur proviennent des essais, pas de ces documents.
