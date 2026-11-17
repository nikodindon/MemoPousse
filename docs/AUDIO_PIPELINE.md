# Pipeline audio — stratégie Sprint 03

Android conserve un brouillon audio privé et durable, séparé des captures canoniques.
Room v3 ajoute les métadonnées et l’association unique audio/capture. L’enregistrement
est explicite, limité à deux minutes et 8 Mio, arrêté à la sortie du premier plan.
Aucun binaire dans SQLite, aucun micro au lancement. Les fichiers incomplets sont
signalés ; les fichiers valides ne sont pas effacés sur une panne.

Après accord par brouillon : WorkManager envoie au seul backend MemoPousse configuré.
L’UUID et le SHA-256 rendent l’upload idempotent. Le backend écrit en streaming dans
un temporaire (upload limité à 120 s), valide le conteneur, puis finalise le fichier et la file SQLite v4.
Un worker STT séparé réserve avec lease/token, sans verrou pendant le réseau ou le
modèle local. Réponses tardives après suppression refusées ; tombstones permanents.

Moteurs : protocole multipart OpenAI-compatible LiteLLM, ou faster-whisper sur un
répertoire de modèle explicitement fourni, sans téléchargement implicite et CPU par
défaut. La CI utilise un moteur/fournisseur synthétique injecté par les tests ; pas
de faux moteur activable en configuration de production. Budgets STT indépendants de Qwen.

L’accord cloud dépend de la destination réelle, même derrière un proxy local. Une
modification de fournisseur invalide l’accord antérieur. La master key LiteLLM reste
sur le backend, jamais dans le téléphone. Android ne contacte pas LiteLLM directement.

Une transcription reçue demeure un brouillon éditable. L’approbation humaine crée
atomiquement une capture et son outbox existante avec une association stable ; un
double clic ne crée pas deux captures. Le texte approuvé devient le récit canonique,
le texte STT original et l’audio restent conservés tant que l’utilisateur ne les supprime
pas explicitement. La suppression d’un audio approuvé ne supprime pas sa capture.

## Protocole et états

Android : RECORDING → LOCAL → QUEUED → UPLOADING → REMOTE_WAIT → TRANSCRIBED →
APPROVED. RETRY_WAIT conserve l’accord et le fichier ; ACTION_REQUIRED exige une
intervention ; INTERRUPTED conserve un fichier incomplet pour suppression explicite.
DELETE_PENDING est masqué immédiatement et persiste jusqu’au tombstone distant.
Un fichier valide trouvé après interruption de finalisation est récupéré au prochain
accès à l’écran audio. L’enregistrement ne continue pas en arrière-plan.

SQLite : QUEUED → RUNNING → READY ou NO_SPEECH. Une erreur temporaire passe en
RETRY_WAIT, puis ACTION_REQUIRED après deux appels au maximum par cycle. Une relance
explicite est espacée de 60 s, avec un plafond absolu de quatre tentatives par UUID.
Le budget par jour (100 par défaut) survit à la suppression des audios. Une seule
réservation STT globale est active ; les leases expirés sont récupérés. Le sous-processus
supervisé borne aussi le décodage, le chargement local et l’inférence ; il est terminé
au timeout et sur mort du parent Linux. Aucun verrou SQLite durant ces opérations.

Room/WorkManager utilisent travail unique, réseau disponible, backoff exponentiel,
rattrapage de 15 min et réveil à l’ouverture. Les dates sont indicatives, pas une
promesse d’exécution à la minute. Une réponse perdue entraîne une consultation de
l’UUID avant retransmission. Le fichier, hash, texte STT initial et correction restent
séparés. L’export JSON des découvertes n’inclut ni audio ni secrets.

## Limites, provenance et entretien

AAC/M4A mono ou WAV PCM, 120 s et 8 Mio ; Android arrête à 119,5 s pour tenir compte
du padding AAC. FFprobe valide le conteneur et FFmpeg décode dans un processus borné,
sans protocole réseau ni références de pistes externes. Le silence numérique marqué
est écarté avant fournisseur ; ce seuil ne garantit pas la détection de tous les
silences acoustiques. Un texte vide devient NO_SPEECH, jamais une découverte.

L’empreinte du fournisseur inclut moteur, URL, modèle, options et hash du secret.
L’API retourne le modèle demandé exact ; elle ne peut certifier ce qu’un proxy exécute
réellement. L’administrateur doit déclarer `kind=cloud` même derrière un proxy local.
Un changement requiert nouvel accord ; un résultat d’une ancienne destination déjà
explicitement autorisée peut être récupéré, sans écraser une correction humaine.
Changer le backend Android ne transfère aucun brouillon lié à une autre origine.

Quota backend : 256 Mio référencés, 100 travaux en attente par défaut, deux uploads
concurrents par processus HTTP. Les suppressions sont irréversibles pour l’audio et
sa transcription côté MemoPousse, mais ne garantissent pas la purge des caches/logs
d’un fournisseur. Les tombstones restent. Le worker nettoie au démarrage les seuls
fichiers générés orphelins âgés de plus de 24 h ; il ne touche pas aux fichiers référencés.
Un crash entre renommage/fsync et commit peut laisser un orphelin, jamais une capture
canonique fabriquée. Les traces d’exécution sont des codes, dates et compteurs sans texte.

## Migration et restauration

Room 2→3 ajoute uniquement `audio_drafts`, sans inscrire les anciennes notes dans un
traitement. SQLite 3→4 ajoute cinq tables STT ; captures, révisions, IA et tombstones
antérieurs restent intacts. Pour sauvegarder, arrêter API/workers, copier la base et
le répertoire audio ensemble, avec permissions privées ; restaurer ce même ensemble.
Ne pas restaurer une ancienne base sans ses tombstones pour reprendre un client actif.
La clé Keystore Android ne se reconstruit pas depuis une simple copie de préférences.
