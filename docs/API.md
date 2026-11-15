# API v1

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

Pas de garantie de pagination stable pendant des créations concurrentes. Pas de
sync incrémentale, tombstones, multi-utilisateur ni upload dans ce contrat.

## Validation du 15 novembre 2026

Contrat API inchangé lors de la validation Android : 13 tests backend réussis avec
le lancement pytest standard, Ruff check/format et pip check réussis. Aucun appel
réseau Android ni intégration LLM/Whisper ajouté.

Export Android via SAF vérifié sur téléphone : schema_version=1, source et texte
strictement identiques à la saisie synthétique (espaces compris), UUID, langue,
révision et dates vérifiés. Aucun changement du contrat backend ni appel distant.
