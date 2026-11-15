# État réel — 15 novembre 2026, itération 1

## Mise à jour : diagnostic et réparation Git

Le dépôt local normal est désormais **`/home/niko/projects/memopousse/artifacts/MemoPousse-checkout`**.
Il a été cloné depuis le bundle original, sans modifier ni supprimer celui-ci.
Les 61 fichiers versionnés ont été comparés octet par octet avant les modifications
documentaires : identiques. `git fsck --full` réussit, la branche main contient
exactement d93ed03 → 773e0e2 → 30f5bba, et un commit de diagnostic vient ensuite.
Le test d'écriture dans `.git` et le commit documentaire vérifient que les prochains
commits peuvent fonctionner sans métadonnées externes dans /tmp.

**Cause locale déterminée :** `findmnt -T .git` dans le dossier initial montre un
montage tmpfs `ro,nosuid,nodev,mode=555`. Ce `.git` est vide : ce n'est pas un dépôt
endommagé, un problème de branche, de remote ou de propriétaire. L'utilisateur est
niko (uid 1000), propriétaire du dossier ; la racine est inscriptible. Changer les
modes Unix ne résoudrait pas un montage en lecture seule. Le nouveau `.git` est
sur le volume ext4 inscriptible du workspace.

**Cause réseau déterminée :** dans cette session, la création d'une socket
AF_INET/SOCK_STREAM lève `PermissionError(1, 'Operation not permitted')` et la
résolution api.github.com échoue. `/proc/self/status` indique NoNewPrivs=1 et un
filtre Seccomp actif. Cela établit une restriction de la session ; le diagnostic
n'attribue pas chaque refus à une règle seccomp précise, faute d'accès à son détail.
Aucun pare-feu, DNS hôte ou réglage Tailscale n'a été modifié.

**Authentification distincte :** le connecteur GitHub renvoie bien le login
`nikodindon` (identité confirmée). `gh auth status` signale un jeton invalide, mais
les requêtes CLI ne joignent pas l'API ; ce message ne prouve pas une révocation.
Aucune déconnexion ni modification des identifiants existants n'a été effectuée.
Le connecteur retourne 404 sur MemoPousse : absence et restriction d'accès à un
dépôt privé restent indiscernables. Ses outils ne proposent pas de création de
repository. La recherche via Plugin Management n'a trouvé que ce plugin déjà connecté.

Le profil imposé à cette session interdit les élévations sandbox
(`sandbox_approval: false`). Il n'existe donc pas de demande d'approbation ponctuelle
utilisable par l'agent pour exécuter gh/git hors sandbox. L'autorisation du propriétaire
sur les opérations Git ne modifie pas ce profil. Aucune protection n'a été contournée.

**Remotes du dépôt réparé :** origin = https://github.com/nikodindon/MemoPousse.git ;
bundle-source = chemin du bundle original. L'ancien upstream vers le bundle a été
retiré pour ne pas laisser croire à une synchronisation GitHub. Aucune branche
origin/main distante n'a été obtenue ou inventée.

Dernières tentatives réelles depuis le nouveau dépôt :

```text
gh repo view nikodindon/MemoPousse --json nameWithOwner,isPrivate,defaultBranchRef,url
error connecting to api.github.com

gh repo create nikodindon/MemoPousse --private --description <description du projet>
error connecting to api.github.com

git ls-remote origin refs/heads/main
fatal: unable to access 'https://github.com/nikodindon/MemoPousse.git/': Could not resolve host: github.com

git push -u origin main
fatal: unable to access 'https://github.com/nikodindon/MemoPousse.git/': Could not resolve host: github.com
```

Git local réparé et historique préservé ; **publication GitHub toujours bloquée**.
Existence distante, confidentialité, fichiers distants, égalité des HEAD et CI ne
sont pas vérifiables. Il faut une session où l'exécution Git/gh dispose du réseau
et, si nécessaire, d'une approbation sandbox autorisée. Aucun nouveau sprint démarré.
Le nouveau bundle de reprise `artifacts/MemoPousse-git-recovery.bundle`, à la racine
initiale du workspace, préserve aussi le commit documentaire. Le bundle itération 1
reste inchangé. Les sections ci-dessous décrivent la livraison initiale et ses tests.

## Résumé

Fondations et première tranche de capture écrites. **Itération partiellement validée** :
backend testé, tests Kotlin de règles exécutés, mais APK et livraison GitHub empêchés
par les restrictions d'exécution. Aucun sprint majeur suivant n'est commencé.
Le propriétaire doit examiner cette itération avant la suite.

## Terminé dans le code

- API FastAPI/SQLite : authentification obligatoire, captures UUID idempotentes,
  lecture/liste, correction optimiste, suppression et export ; original intact.
- Android Compose/Room : capture locale, liste, recherche, détail, suppression
  confirmée, export JSON ; états chargement/écriture/erreur, brouillon SavedStateHandle.
- Ressources françaises/anglaises, palette claire/sombre, aucune permission réseau.
- Wrapper Gradle, tests JUnit/ViewModel/Room, script ADB ciblé et CI GitHub Actions.
- Docker non-root, Compose limité au loopback, licence Apache-2.0 et documentation.

## Audit observé

| Outil | Résultat |
|---|---|
| Répertoire | vide initialement hors montages protégés |
| Git | 2.43.0 ; `.git` monté en lecture seule, aucune branche initiale |
| GitHub CLI | 2.65.0 ; accès API impossible dans le shell ; auth status signale échec |
| Connecteur GitHub | get_repo nikodindon/MemoPousse retourne 404 ; aucune création de repo disponible |
| Python | 3.12.3 ; FastAPI 0.162.0, Pydantic 2.13.4, pytest 9.0.3, HTTPX 0.28.1, Uvicorn 0.54.0 présents |
| Java | OpenJDK 17.0.20.1 |
| Gradle | pas de commande globale ; distribution 8.13 disponible en cache et exécutée |
| Android SDK | plateformes 34/35/36, Build Tools 34/35/36/37 ; utilisé en lecture seule |
| ADB | 1.0.41 / 34.0.4 ; démarrage du serveur interdit, socket 5037 refusé |
| Émulateur | binaire présent, non démarré (restriction réseau/ADB) |
| Docker | 29.9.0 ; accès au socket Docker refusé |
| Compose | v5.6.0 ; validation de configuration réussie avec jeton de test synthétique |

## Validations exécutées

1. **13 tests backend passent**, dernière exécution 2,53 s : source exacte et
   persistance après réouverture, validation, authentification, isolation entre
   déploiements distincts, huit créations concurrentes d'un UUID (une seule insertion),
   conflit de contenu, édition avec source préservée, conflit de révision, suppression,
   export, pagination et refus de démarrage sans secret.
2. **Ruff 0.17.3 check et format --check réussis** pour les six fichiers Python backend.
   `compileall` backend réussi.
3. **3 tests JUnit passent** après compilation directe Kotlin 2.2.21 : blancs rejetés,
   Unicode/multiligne accepté et taille bornée. Reproductible :
   `python3 scripts/test-kotlin-core.py` avec le cache Gradle prérempli.
   Cela ne compile ni Compose, ni Room, ni le ViewModel et ne produit pas d'APK.
4. XML Android et égalité des clés FR/EN vérifiés ; scripts shell vérifiés par `bash -n`.
5. `docker compose config --quiet` réussi. Pas de build ou exécution Docker possible.
6. Uvicorn démarre avec une base temporaire et un jeton synthétique puis s'arrête
   proprement. Le smoke HTTP TCP avec curl échoue dans ce contexte restreint :
   **pas de test réseau HTTP réussi**, seulement les tests ASGI réels en mémoire.

Le TestClient standard se bloque ici sur les réveils asyncio inter-thread : l'envoi
sur socket locale retourne Operation not permitted. Les mêmes tests ont été exécutés
avec la politique uvloop déjà présente, sans modification du code applicatif :

```bash
python3 -c 'import uvloop,pytest; uvloop.install(); raise SystemExit(pytest.main(["-q", "-p", "no:cacheprovider", "backend/tests"]))'
```

La CI utilise le lancement pytest standard dans un environnement normal. uvloop
n'est pas une dépendance obligatoire de l'application ou de ses tests.

## Non validé / blocages

- **APK non compilé**, Gradle ne démarre pas son service de verrouillage :
  `Could not determine a usable wildcard IP for this machine`.
  Le premier essai de wrapper sans cache échoue aussi sur `SocketException:
  Operation not permitted`. Distribution ensuite copiée vers /tmp pour ne pas
  modifier les caches d'autres projets ; l'erreur réseau interne subsiste.
- Room 2.8.5 n'est pas en cache. Son runtime/compilateur doivent être téléchargés
  dans une session disposant d'un accès Maven. Le schéma KSP n'a pas encore été généré.
- Tests ViewModel et test instrumenté de persistance Room **écrits, non exécutés**.
  Aucun test Compose ou validation manuelle de l'interface n'est revendiqué.
- **ADB : impossible de déterminer les appareils connectés**, et non constat d'absence
  de téléphone. Aucun APK installé, aucune activité lancée, aucune donnée de téléphone touchée.
- **GitHub : création privée tentée par gh, non aboutie** (API inaccessible).
  Le 404 du connecteur ne permet pas d'affirmer que le dépôt n'existe pas sous
  d'autres autorisations. Aucune publication publique, aucun dépôt existant modifié.
- **Push tenté, sans succès ; CI non déclenchée et non observée.**
- `pip check` global constate un conflit préexistant sans lien avec MemoPousse :
  pygount 3.2.0 exige rich>=14 alors que rich 13.9.4 est installé. Aucun paquet
  système/autre projet n'a été modifié ; le projet doit être installé dans son venv.

## Historique et sauvegarde

Les métadonnées Git sont dans **`/tmp/memopousse-iteration1.git`** et le worktree
reste ce répertoire. Le montage `.git` protégé n'a pas été changé.

- `d93ed03` — API persistante authentifiée et tests.
- `773e0e2` — application de capture hors ligne, tests et CI.
- Le commit final ajoute les documents de livraison et la normalisation Git.

Un bundle autonome est conservé dans **`artifacts/MemoPousse-iteration1.bundle`**.
Les fichiers `artifacts/` sont locaux et ignorés par Git. Vérifier/restaurer dans
un **nouveau dossier inscriptible**, sans écraser ce répertoire :

```bash
git --git-dir=/tmp/memopousse-iteration1.git bundle verify artifacts/MemoPousse-iteration1.bundle
git clone artifacts/MemoPousse-iteration1.bundle ../MemoPousse-review
```

Le bundle restitue la branche main. Configurer ensuite le remote GitHub cible après
vérification réelle de son existence et de ses droits. La commande Git normale
dans le répertoire initial reste inutilisable tant que `.git` est protégé.

## Prochaine reprise (après examen propriétaire)

1. Ouvrir un checkout avec Git inscriptible et accès GitHub ; créer en privé si absent,
   pousser sans forcer et vérifier les fichiers distants et la visibilité privée.
2. Compiler avec Maven accessible, exécuter tests JVM/lint et corriger les erreurs
   éventuelles ; committer le vrai schéma Room généré.
3. Autoriser les sockets locaux de l'environnement ; tester l'API via HTTP et Docker.
4. Tu peux brancher ton smartphone Android pour les tests ADB. Le serveur ADB doit
   aussi être utilisable par cette session. Exécuter le script avec un SERIAL autorisé,
   puis capture, arrêt/relance, hors ligne, recherche, export et navigation.
5. Observer la CI et seulement ensuite entamer l'outbox/synchronisation HTTPS.

## Décisions ouvertes et limites produit

Un déploiement backend = un utilisateur. Pas de sync, import ou édition locale,
micro, IA, quiz, FSRS, notifications ni exploration. Le choix FSRS reste à évaluer
sur maintenance/licence/vecteurs de référence. Ajouter chiffrement de jeton Android
et tombstones avant sync ; aucune clé n'est enregistrée sur appareil aujourd'hui.

Le rapport complet est dans `docs/ITERATION_1_REPORT.md`. Ne pas qualifier cette
livraison de validation complète des critères d'acceptation.
