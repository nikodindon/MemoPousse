# 🌱 MemoPousse

**Chaque découverte mérite de rester.** / *Every discovery deserves to stay.*

An open-source, self-hostable Android learning companion that turns everyday
discoveries into lasting knowledge through AI-assisted capture, adaptive quizzes
and spaced repetition.

## Première itération : capture locale

Le code comprend une application Kotlin/Compose avec Room et une API FastAPI/SQLite
indépendante. L'application enregistre les découvertes sur le téléphone, sans compte,
réseau ni IA. Les notes originales restent intactes. Recherche, détail, suppression
confirmée et export JSON sont prévus dans l'interface.

**État actuel :** le [dépôt GitHub](https://github.com/nikodindon/MemoPousse) existe
et reste privé. La chaîne Gradle complète du correctif e393ba6 réussit : 6 tests
JVM, Lint sans erreur et nouvel APK compilé. La CI est verte sur 5c91282
([run observé](https://github.com/nikodindon/MemoPousse/actions/runs/43709700219)).
Installation, lancement et test Room
réussissent sur Android 15. Les 13 tests backend et Ruff passent aussi. Capture UI,
persistance après arrêt du processus, recherche, navigation, export JSON fidèle et
suppression avec annulation/confirmation sont validés sur le téléphone ; voir
[la validation Android](docs/ANDROID_VALIDATION.md)
et [l’état de reprise](docs/PROGRESS.md) pour publication, CI et limites exactes.

## Backend

Python 3.12 ou supérieur. Depuis la racine :

```bash
python3 -m venv .venv
source .venv/bin/activate
python -m pip install './backend[dev]'
cp .env.example .env
python -c 'import secrets; print(secrets.token_urlsafe(32))'
```

Renseigner le jeton généré dans `.env` (ne jamais committer ce fichier), puis :

```bash
set -a
source .env
set +a
cd backend
uvicorn app.main:app --host 127.0.0.1 --port 8098 --no-access-log
```

Lancement conteneur alternatif : `docker compose up --build -d` après configuration
de `.env`. L'écoute est limitée à `127.0.0.1:8098`. Aucun service existant n'est modifié.
Le serveur refuse de démarrer sans jeton explicite d'au moins 32 caractères.

```bash
curl http://127.0.0.1:8098/health
curl -H "Authorization: Bearer $MEMOPOUSSE_API_TOKEN" http://127.0.0.1:8098/api/v1/ingestions
```

Le backend ne reçoit aucune note Android automatiquement dans cette version.
[API](docs/API.md) · [Déploiement](docs/DEPLOYMENT.md) · [Sécurité](docs/SECURITY.md).

## Android

Java 17, Android SDK 36 et Build Tools 35.0.0 ; Android 8.0/API 26 minimum.
Configurer `ANDROID_HOME` ou `android/local.properties` avec `sdk.dir`.

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

APK attendu : `android/app/build/outputs/apk/debug/app-debug.apk`.
Le nouvel APK validé fait 11 756 002 octets ; son SHA-256 et celui du package
installé concordent (voir le rapport Android). Il inclut les corrections e393ba6.
ID debug : `com.nikodindon.memopousse.debug`.
Le français est la langue par défaut ; les ressources anglaises suivent la langue du système.

Après compilation, brancher un téléphone autorisé, puis depuis la racine :

```bash
adb devices -l
./scripts/test-adb.sh SERIAL
```

Le script cible exclusivement MemoPousse et la base temporaire de ses tests ; aucune
donnée personnelle ni configuration réseau du téléphone n'est effacée.

## Validation et suite

```bash
./scripts/test-backend.sh
ruff check backend
ruff format --check backend
```

La CI prépare tests Python, lint, tests JVM, compilation APK et vérification Docker.
Les résultats de publication et de CI sont consignés dans [PROGRESS](docs/PROGRESS.md).
Les restrictions du sandbox se traitent par le mécanisme d’approbation disponible ;
les accès GitHub et Gradle ont été vérifiés avec escalade automatique. Dependabot est configuré.

[Architecture](docs/ARCHITECTURE.md) · [Décisions](docs/DECISIONS/0001-local-first.md) ·
[Feuille de route](docs/ROADMAP.md) · [Continuité Codex](AGENTS.md).

Licence [Apache-2.0](LICENSE). Le dépôt doit rester privé tant que le propriétaire
n'a pas explicitement autorisé son ouverture.
