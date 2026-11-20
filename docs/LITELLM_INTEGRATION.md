# Intégration LiteLLM — diagnostic initial Sprint 03

Contrôle réel du 16 novembre 2026, sans génération ni audio transmis. La clé fournie
est protégée côté machine de développement et n’est pas reproduite ici ni dans Git.

- Adresse annoncée 127.0.0.1:8080 : connexion refusée, aucun listener.
- Conteneur personnel identifié litellm-proxy : publié sur 4000, état unhealthy.
  Aucun redémarrage ou changement de configuration effectué.
- Adresse effective interrogée en lecture seule : http://127.0.0.1:4000/v1.
- /v1/models sans clé : 401 ; avec authentification : 200.
- /health/liveliness : 200 ; OpenAPI annonce LiteLLM API.
- Catalogue exact : ollama-cloud-model, openrouter-cloud-model, ollama-pool, openrouter-pool.
- Les métadonnées montrent notamment un routage vers https://ollama.com et des alias
  cloud. Une origine locale n’est pas une preuve d’autohébergement du modèle.
- /v1/chat/completions existe et rejette un corps non JSON en 400.
- /v1/audio/transcriptions existe et rejette un multipart sans fichier en 422.
  Ce contrôle ne prouve ni une route STT fonctionnelle ni une qualité acoustique.

/model_group/info annonce le mode chat pour les quatre groupes. Les trois alias
openrouter-cloud-model, openrouter-pool et ollama-cloud-model utilisent le fournisseur
openrouter et le modèle upstream baidu/ernie-5.5-flash-preview:free ; ollama-pool
utilise le protocole openai vers https://ollama.com/v1, modèle beam. Ces informations
proviennent des métadonnées du proxy, pas d’un appel aux modèles.

Aucun modèle STT opérationnel n’est établi par ce catalogue. La phase L2 est donc
non exécutée. Aucun appel Qwen (budgets antérieurs épuisés), aucun cloud autorisé
implicitement. Pour un essai acoustique réel, fournir/configurer un identifiant STT
valide et sa destination ; un routage cloud exige un consentement et budget explicites.
Ne pas modifier le proxy personnel pour faire réussir un test.

## Configuration facultative

Configurer `MEMOPOUSSE_STT_ENABLED=true`, `MEMOPOUSSE_STT_ENGINE=litellm`,
`MEMOPOUSSE_STT_KIND=self_hosted` ou `cloud` selon **la destination réelle**,
`MEMOPOUSSE_STT_URL`, `MEMOPOUSSE_STT_MODEL` avec l’identifiant STT exact.
Secret via `MEMOPOUSSE_STT_KEY_FILE`, monté en lecture seule dans API et worker,
ou variable protégée `MEMOPOUSSE_STT_KEY` hors Git. Préférer une clé virtuelle
restreinte au STT à une master key. Ne jamais fournir ce secret à Android.

L’URL désigne la base `/v1`. Le moteur envoie un multipart `/audio/transcriptions`
avec model, file, response_format=json et langue facultative. Aucun retry HTTP caché :
seule la file durable décide des reprises bornées. Redirections interdites ; TLS système,
résolution vérifiée et connexion épinglée à l’adresse résolue. Les règles réseau sont
celles de l’adaptateur IA existant. Pour un proxy local routant vers le cloud, déclarer
`kind=cloud` et `PRIVATE_GATEWAY=true` explicitement ; l’accord cloud reste obligatoire.

Dans Docker, `127.0.0.1` appartient au conteneur. Le test de CI utilise un réseau Docker
**internal** et le nom `fake-stt`, sans port publié. Pour joindre un proxy hôte lié
uniquement au loopback sous Linux, une configuration locale choisie par l’administrateur
peut donner `network_mode: host` **au seul worker STT**, avec sa clé montée en lecture
seule ; il n’écoute aucun port. L’API peut conserver son réseau privé et la même URL de
provenance. Ne pas activer cet accès automatiquement : il élargit l’accès réseau du worker.
Une autre solution est un service STT sur un réseau interne explicitement partagé.
Aucune configuration de ce type n’a été appliquée au proxy personnel pendant le sprint.

## Validation L1–L4

L1 exécutée réellement : authentification/catalogue/routes ci-dessus.
L2 non exécutable : aucun modèle STT déclaré, aucun appel d’inférence réel.
L3 : adaptateur testé avec serveur multipart synthétique, statuts 401/403/404/413/429/5xx,
redirection et réponses malformées ; pas de retry ni fuite du corps d’erreur.
L4 : backend et worker séparés, SQLite isolée et Android 15 avec WAV synthétique,
correction/approbation/synchronisation, reprise après panne et arrêt du processus.
Docker : même protocole testé sur réseau interne avec fournisseur synthétique.
Ces validations ne qualifient aucune acoustique Whisper.

## Contrôle chat ERNIE autorisé — 17 novembre 2026

À la demande explicite du propriétaire, **un seul** appel synthétique de chat a été
réalisé via `http://127.0.0.1:4000/v1`, sans retry. `/v1/models` : 200 avec clé,
401 sans clé ; `/health/readiness` : 200, statut healthy. `/model/info` confirme
`openrouter-pool` → `baidu/ernie-5.5-flash-preview:free` (fournisseur OpenRouter).
Les alias ollama-cloud-model et openrouter-cloud-model déclarent le même upstream ;
aucune requête de génération n’a été faite à ces autres alias ni à ollama-pool.

Question de contrôle : train de 265 km, départ 9 h 15, arrivée 13 h 40.
Réponse correcte : 4 h 25 min = 265 minutes, vitesse **60,0 km/h**.
HTTP 200, finish_reason=stop, texte final non vide, **2,258 s**.
Température 0, plafond 3 000 tokens, timeout 120 s. Usage annoncé : 78 tokens d’entrée,
208 de sortie dont 141 de raisonnement, **286 au total**. Le raisonnement séparé
n’est pas ajouté une seconde fois au compteur. Aucun coût monétaire mesuré.

Ce test confirme une réponse de chat utile, pas une qualification d’extraction
MemoPousse ni une capacité STT. Un plafond de 3 000 tokens a suffi à cette question,
sans garantie pour les suivantes. Le client existant refuse déjà finish_reason différent
de stop (TRUNCATED) et un contenu final absent/vide (EMPTY), même si un champ de
raisonnement est présent. Il n’utilise pas le raisonnement comme texte final.

L’autorisation ne concerne que cette question synthétique : aucune note ou audio
personnel transmis, aucun traitement cloud automatique activé, aucun nouvel appel
Qwen. Le secret est resté dans l’environnement du processus, hors argv/fichiers/Git.
La disponibilité d’ERNIE pour le chat ne remplace pas un modèle de transcription.

## Qualification cartes du 20 novembre2026

Prévol renouvelé et campagne autorisée : LiteLLM1.109.0 sur4000, openrouter-pool →
OpenRouter/Baidu ERNIE5.5FlashPreview:free. Modèle distant malgré loopback ; pool22 vers
le même modèle, sans fallback configuré. Paramètres figés : température0, sortie4096,
timeout cloud120s et zéro retry par requête (routeur personnel par défaut2, non modifié).
Dix tentatives, neuf réponses200, un429 ; journal privé, aucune reprise. Recommandation
B avec réserves pédagogiques ; aucun STT ni Qwen. Voir CARD_LITELLM_QUALIFICATION pour
prévol, tarifs publiés/limites et résultats agrégés ; les réponses réelles restent hors Git.
