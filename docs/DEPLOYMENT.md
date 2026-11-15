# Déploiement de développement

L'itération 1 ne déploie rien sur l'infrastructure personnelle existante.

## Python

Depuis la racine : créer un venv, installer `./backend[dev]`, copier `.env.example`
vers `.env` et générer un secret avec `secrets.token_urlsafe(32)`. Charger `.env`
explicitement dans le shell (FastAPI ne le lit pas automatiquement), puis depuis
backend : `uvicorn app.main:app --host 127.0.0.1 --port 8098 --no-access-log`.
Le dossier parent de la base est créé au démarrage. SQLite utilise WAL et un délai
de verrouillage de 5 secondes. Une base privée par utilisateur/déploiement.

## Docker

À la racine, après configuration du secret :

```bash
docker compose config --quiet
docker compose up --build -d --wait
curl --fail http://127.0.0.1:8098/health
docker compose logs --tail 30 backend
docker compose down
```

Le volume memo-data persiste. Ne pas utiliser `down -v` pour les données réelles.
Le conteneur s'exécute sous uid 10001 et expose seulement le loopback hôte au port
8098. Modifier ce port uniquement en cas de conflit vérifié ; ne pas arrêter un
service étranger. Sauvegarder SQLite avec l'API backup ou arrêter ce seul service
avant copie cohérente de la base et ses journaux.

[Le guide FastAPI Docker](https://fastapi.tiangolo.com/deployment/docker/) recommande
une image Python dédiée ; ce projet construit son propre conteneur sans serveur IA.
Le téléchargement des dépendances nécessite un accès aux registres.

## Réseau privé futur

Aucune adresse personnelle n'est codée en dur. Android n'appelle pas encore le
backend. Pour l'intégration future : HTTPS avec certificat validé et authentification,
proxy limité et joignable seulement par les appareils autorisés. Ne pas changer les
règles Tailscale/pare-feu automatiquement. Les services LLM et STT pourront avoir
des URL distinctes. Aucun secret ne doit apparaître dans les captures d'écran/logs.
