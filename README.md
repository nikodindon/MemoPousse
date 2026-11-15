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

**État actuel :** [le dépôt GitHub](https://github.com/nikodindon/MemoPousse) existe
et sa visibilité privée est confirmée. Les trois erreurs Compose du rapport Lint
ont été corrigées dans les sources ; pluriels et règles de sauvegarde sont ajustés.
Lint CLI hors ligne ne signale aucune issue. Les 13 tests backend et les 6 tests
Kotlin/JUnit (dont ViewModel) passent dans cette
session avec les méthodes alternatives décrites dans le rapport. La chaîne Gradle
complète après correction et les tests Room sur appareil restent à valider : les
restrictions de cette session bloquent Gradle/ADB. Un APK antérieur existe mais ne
contient pas ces corrections. Voir [la validation Android](docs/ANDROID_VALIDATION.md).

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
Un APK préexistant de 11 262 442 octets a été constaté ; il précède les corrections
actuelles et ne prouve pas leur compilation. Relancer la commande ci-dessus dans
un terminal autorisant Gradle avant installation.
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
L'état de la CI n'a pas été observé pour les corrections actuelles ; le push depuis
cette session reste soumis aux restrictions réseau. Dependabot est configuré.

[Architecture](docs/ARCHITECTURE.md) · [Décisions](docs/DECISIONS/0001-local-first.md) ·
[Feuille de route](docs/ROADMAP.md) · [Continuité Codex](AGENTS.md).

Licence [Apache-2.0](LICENSE). Le dépôt doit rester privé tant que le propriétaire
n'a pas explicitement autorisé son ouverture.
