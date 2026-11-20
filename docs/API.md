# API v1

Sprint 02 : API de captures/synchronisation conservée ; extraction IA facultative ajoutée.

Serveur local de développement : http://127.0.0.1:8098. HTTPS est obligatoire pour
une future connexion Android distante. Aucun endpoint audio, quiz ou FSRS n’est exposé.
Swagger /docs et OpenAPI /openapi.json décrivent les contrats réels (sans données).

Toutes les routes sauf /health demandent Authorization: Bearer TOKEN.
Le démarrage refuse MEMOPOUSSE_API_TOKEN absent ou de moins de 32 caractères.
Réponses privées avec Cache-Control: no-store. Aucun accès cross-origin autorisé.

| Méthode | Route | Comportement |
|---|---|---|
| GET | /health | 200, processus vivant |
| GET | /ready | 200 après lecture SQLite, authentifié |
| POST | /api/v1/ingestions | 201 nouvelle capture ; 200 reprise identique ; 409 collision |
| GET | /api/v1/ingestions | liste, limit 1..100 (50 par défaut), offset >=0 |
| GET | /api/v1/ingestions/{uuid} | capture complète ou 404 |
| PATCH | /api/v1/ingestions/{uuid} | text et revision obligatoires ; 409 si ancien |
| DELETE | /api/v1/ingestions/{uuid}?revision=N | 204, 404 absent, 409 révision ancienne |
| GET | /api/v1/export | toutes les captures, schema_version 1 |

Création :

```json
{"id":"2dbb0ab0-38aa-4fdf-9136-dfd03f61d3f2","original_text":"Le Japon possède 47 préfectures.","language":"fr"}
```

UUID obligatoire fourni par le client. original_text contient entre 1 et 20 000
points Unicode côté serveur, ne peut être entièrement blanc et reste strictement
inchangé. Android borne plus conservativement en unités UTF-16. language accepte
un code de langue de 2–3 lettres minuscules et une région optionnelle (fr, en, fr-FR).
Champs inconnus rejetés. Une correction change seulement text et incrémente revision.
Rejouer la création initiale après correction retourne l'état courant sans l'écraser.

401 : authentification absente/invalide ; 422 : payload/paramètre invalide ; 404 :
UUID inconnu ; 409 : conflit. Les erreurs HTTP ont un champ detail ; les erreurs
Pydantic détaillent les champs. Ne jamais journaliser ces payloads privés.

Pas de garantie de pagination stable pendant des créations concurrentes. Pas de téléchargement incrémental ni de synchronisation multi-utilisateur.
Le protocole 01B ci-dessous ajoute uniquement les tombstones.

## Validation du 15 novembre 2026

Contrat API inchangé lors de la validation Android : 13 tests backend réussis avec
le lancement pytest standard, Ruff check/format et pip check réussis. Aucun appel
réseau Android ni intégration LLM/Whisper ajouté.

Export Android via SAF vérifié sur téléphone : schema_version=1, source et texte
strictement identiques à la saisie synthétique (espaces compris), UUID, langue,
révision et dates vérifiés. Aucun changement du contrat backend ni appel distant.

## Protocole de synchronisation 01B

`GET /ready` authentifié vérifie les tables captures/tombstones et user_version=2.
Réponse 200 : `{"status":"ready","sync_protocol":1}` ; base indisponible : 503.
Un ancien backend sans sync_protocol n’est pas compatible avec l’activation Android.

`POST /api/v1/ingestions` conserve les contrats 201/200/409 et ajoute 410 si l’UUID
est tombstoné. Un retry conserve l’UUID, original_text et language. Une correction
distante peut encore apparaître dans la réponse 200 existante : Android la classe
CONFLICT (révision/texte divergents) et ne la télécharge ni ne l’écrase.

`POST /api/v1/sync/tombstones`, Bearer obligatoire, corps strict :

```json
{"id":"2dbb0ab0-38aa-4fdf-9136-dfd03f61d3f2","revision":1,"protocol_version":1}
```

201 si l’UUID vient d’être réservé/supprimé ; 200 s’il est déjà tombstoné :

```json
{"id":"2dbb0ab0-38aa-4fdf-9136-dfd03f61d3f2","revision":1,"deleted":true,"protocol_version":1}
```

409 si la capture présente a une autre révision ; elle reste intacte. 422 pour
UUID/révision/protocole/champs invalides ; 401 sans Bearer valide. La révision doit
être un entier JSON strict >=1 (pas un booléen). L’UUID est réservé même en absence
de capture. Une répétition sur un UUID déjà tombstoné confirme sa suppression,
y compris si l’appelant connaissait une ancienne révision : aucune ligne vivante
n’existe alors à écraser. Le tombstone ne conserve ni source ni jeton.

DELETE existant garde 204/404/409 et inscrit aussi un tombstone après une suppression
réussie. Il ne remplace pas le nouvel endpoint pour les suppressions avant création.
Les listes et exports backend n’incluent pas les tombstones. Ils ne doivent pas être
purgés lors d’une restauration. Aucune route IA ni protocole multi-appareils.

[Garanties, courses et résolution](SYNCHRONIZATION.md).

Les révisions de PATCH, DELETE et tombstones sont bornées à l’entier SQLite signé
64 bits : 1..9223372036854775807. Un dépassement renvoie 422 avant tout accès SQL,
sans erreur 500. Le client accepte les révisions entières 64 bits dans les accusés
et conserve la classification CONFLICT pour une version distante modifiée ; ni
chaîne ni flottant n’est converti en révision valide.

Une capture à la révision maximale reste lisible/supprimable ; une correction
renvoie 409 sans mutation, afin de ne pas déborder le compteur SQLite.

## Extraction IA — protocole 1

`/ready` annonce `sync_protocol:1` et `ai_protocol:1` après vérification SQLite v3.
`captured_at` facultatif à la création est une date ISO 8601 avec fuseau, destinée
uniquement à l’éligibilité de l’automatisation IA. Il ne modifie ni la source ni le
contrat d’idempotence. Android ne l’envoie qu’après négociation ai_protocol=1.

Toutes les routes suivantes exigent le Bearer du serveur personnel. L’URL fournisseur
n’est jamais choisie par le client. Les erreurs sont des codes fixes dans `detail`.

| Méthode | Route | Contrat |
|---|---|---|
| GET | /api/v1/ai/config | Destination/type/modèle, empreinte, capacités et accords ; aucun secret |
| PUT | /api/v1/ai/consent | provider_fingerprint, enabled, remote_consent=false, automatic_new=false |
| GET | /api/v1/ingestions/{uuid}/analysis | État, source/révision, résultats et provenance |
| POST | /api/v1/ingestions/{uuid}/analysis | 202 ; source_revision, provider_fingerprint, consent=true |
| POST | /api/v1/ingestions/{uuid}/analysis/retry | 202 ; même corps, après échec et cooldown |
| GET | /api/v1/ai/results | kind obligatoire : knowledge, explore_topic ou personal_reflection ; limit 1..25, offset >=0 |
| PATCH | /api/v1/ai/results/{uuid} | revision, action correct/reject/verify ; content obligatoire seulement pour correct |
| POST | /api/v1/ai/results/{uuid}/review | Alias du PATCH pour les clients sans support PATCH |
| DELETE | /api/v1/ai/results/{uuid}?revision=N | 204, suppression explicite avec révision attendue |
| GET | /api/v1/ai/metrics | Compteurs/états/durées/tokens sans contenu privé |

Une analyse répétée retrouve le même travail par capture/révision, même après succès,
sans nouvel appel au modèle ni écrasement d’une correction. `confirm_provider_change`
(default false) autorise explicitement la réaffectation d’un travail en échec au
nouveau fournisseur, après nouvel accord ; le budget total n’est pas réinitialisé.
Un succès n’est pas régénérable sur la même révision dans ce sprint.

401 sans authentification ; 404 source/résultat absent ou supprimé ; 409 révision,
état ou fournisseur incompatible ; 422 schéma invalide ; 429 file/budget/cooldown
(`Retry-After:60`) ; 503 configuration/consentement indisponible. Un worker absent
ne transforme pas une capture en erreur : le travail reste QUEUED.
Les erreurs modèle temporaires sont persistées dans le travail, pas des succès HTTP
fictifs. Un 202 signifie admission, jamais analyse terminée.

Les résultats portent UUID, capture/révision, empreinte SHA-256 du texte analysé dans l’état de capture,
kind/content/theme/context, citation et positions en points Unicode, confiance,
langue, statut/revision de résultat, vérification, modèle/adaptateur/prompt/schéma/date.
Les listes excluent les résultats obsolètes/rejetés/supprimés selon leur contrat ;
la consultation d’une capture explique son état. « user_verified » concerne seulement
les connaissances et exige une action explicite ; aucune vérification factuelle externe.
Le contrôle optimiste évite les corrections concurrentes silencieuses. Une correction
réinitialise la vérification et ne modifie jamais la source.

[Machine à états, limites et confidentialité](AI_PIPELINE.md).

## Qualification Qwen — 02B

Aucun endpoint, schéma ou contrat Android modifié. Les nouvelles options réseau et
de délai sont administratives côté Python ; elles ne proviennent jamais du contenu
d’une capture ni d’un client API. Le prompt des nouveaux runs devient extract-3 ;
les anciens runs gardent leur version et leurs corrections. [Qualification réelle](QWEN_LIVE_QUALIFICATION.md).

## Campagne 02C

Aucun contrat API modifié. Douze appels directs à l’adaptateur du prompt 3 ont été
qualifiés, sans nouvelle génération worker/Android ; les preuves d’intégration 02B
restent distinctes. [Bilan en examen](QWEN_FINAL_QUALIFICATION.md).

## Audio — protocole 1, SQLite v4

Authentification Bearer existante sur toutes les routes. `/ready` ajoute `audio_protocol: 1`.

| Route | Contrat |
|---|---|
| GET /api/v1/stt/config | disponibilité, moteur, type réel, modèle, URL et empreinte, limites ; aucun secret |
| POST /api/v1/audio/{uuid} | corps audio **binaire brut** borné (8 Mio/120 s), M4A AAC ou WAV PCM ; 201 créé, 200 répétition identique |
| GET /api/v1/audio/{uuid} | état, texte éventuel et provenance, jamais le chemin privé |
| GET /api/v1/audio/{uuid}/transcription | même réponse, sans création canonique implicite |
| POST /api/v1/audio/{uuid}/retry | 202 après accord renouvelé et limites ; résultat réussi conservé |
| DELETE /api/v1/audio/{uuid} | 204 idempotent, tombstone même si création non observée, aucun résultat tardif |

Upload : Content-Type audio/mp4 ou audio/wav (audio/x-wav accepté),
`X-Audio-SHA256` hex64, `X-STT-Provider` empreinte hex64, `X-STT-Consent: true`,
`X-STT-Cloud-Consent: true|false` (accord séparé obligatoire si cloud),
`X-Audio-Language` optionnel ISO 2–3 minuscules. Retry reprend les en-têtes de consentement.
L’UUID est une clé idempotente ; contenu/langue/destination différents → 409.
Le multipart est utilisé **du worker vers le fournisseur**, pas pour l’upload Android.

401 auth, 404 audio absent, 408 upload au-delà de 120 s, 409 collision/destination changée/travail actif,
410 UUID supprimé, 413 taille/durée, 422 format/hash/accord invalide,
429 upload/file/budget/cooldown, 503 STT non configuré/base inaccessible,
507 stockage insuffisant. Les erreurs exposent seulement un code maîtrisé.
GET n’appelle jamais le fournisseur. Les fichiers sont conservés jusqu’à suppression
explicite, sous quota ; aucune transcription ne modifie une capture existante.

## Extension additive STT 03B

`GET /api/v1/stt/config` et `GET /api/v1/audio/{uuid}` ajoutent `parameters` : profil,
modèle/révision, device, compute_type, beam_size, cpu_threads, vad,
condition_on_previous_text=false et task=transcribe. Instantané lié à l'empreinte
au consentement, aucun secret/chemin modèle. Les anciennes tâches sans snapshot
renvoient `{}` ; la provenance inconnue n'est pas inventée. SQLite 4→5 non destructive.
Un changement de paramètres suspend une ancienne tâche (PROVIDER_CHANGED), pas de
retargeting implicite. Routes/codes et consentements existants conservés.
L'upload peut omettre X-Audio-Language pour détection automatique ; `fr`/`ja` uniquement
si choisis explicitement. Android n'impose plus sa locale UI à Whisper.

## Sprint 04A — aucun nouveau contrat HTTP

Cartes, sessions et autoévaluations restent strictement locales dans Room v5.
Aucune route de cartes, synchronisation, génération ou évaluation pédagogique n'est
ajoutée. API de captures/audio/IA et SQLite serveur v5 inchangés. L'export de captures
ne contient aucun champ pédagogique. Voir [REVIEW_CARDS](REVIEW_CARDS.md).

## Propositions de cartes (04B-2)

Nouvelles routes authentifiées sous /api/v1 : GET /ai/cards/config ; POST/GET
/knowledge/{uuid}/card-proposals ; GET /ai/card-requests/{uuid} ; POST
/ai/card-requests/{uuid}/validate. Révisions et fournisseur exacts, consentement
spécifique obligatoire, 202 asynchrone, UUID de demande idempotent, sources knowledge
user_verified uniquement. Contrats HTTP/états/limites dans [AI_CARD_PROPOSALS](AI_CARD_PROPOSALS.md).
Aucun endpoint de synchronisation de cartes ni changement des routes historiques.

Validation physique du contrat cartes avec API/worker simulés isolés : voir PR #28
et ANDROID_VALIDATION. Aucun changement de route lors du complément, aucun modèle réel.
