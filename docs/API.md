# API v1

Clôture UX 01B : aucun endpoint ni contrat réseau modifié ; seuls les retours
du formulaire Android et son accessibilité sont améliorés.

Serveur local de développement : http://127.0.0.1:8098. HTTPS est obligatoire pour
une future connexion Android distante. Aucun endpoint IA/audio/révision n'est exposé.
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
