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

## Profils administratifs 03B

SQLite 4→5 ajoute `stt_configurations` : instantané public des paramètres lié à
l'empreinte du fournisseur, sans chemin privé ni secret. Captures/révisions/tombstones
et travaux existants conservés ; provenance historique absente retournée `{}`, jamais
inventée. `/api/v1/stt/config` et le statut audio ajoutent `parameters` (compatibilité
additive). Un changement de paramètres/fingerprint suspend un ancien travail avec
PROVIDER_CHANGED ; il faut un nouvel accord, pas de reprise silencieuse sur autre modèle.
Room reste v3, aucun audio binaire dans SQLite.

Exemples d'administration, **pas activation automatique ni profils acoustiquement validés** :

```dotenv
MEMOPOUSSE_STT_ENABLED=true
MEMOPOUSSE_STT_ENGINE=faster_whisper
MEMOPOUSSE_STT_KIND=self_hosted
MEMOPOUSSE_STT_PROFILE=FAST
MEMOPOUSSE_STT_MODEL=Systran/faster-whisper-small
MEMOPOUSSE_STT_MODEL_REVISION=536b0662742c02347bc0e980a01041f333bce120
MEMOPOUSSE_STT_MODEL_PATH=/models/small
MEMOPOUSSE_STT_DEVICE=cpu
MEMOPOUSSE_STT_COMPUTE_TYPE=int8
MEMOPOUSSE_STT_BEAM_SIZE=1
MEMOPOUSSE_STT_CPU_THREADS=2
MEMOPOUSSE_STT_VAD=true
MEMOPOUSSE_STT_TIMEOUT=180
```

MEDIUM : PROFILE=MEDIUM, MODEL=Systran/faster-whisper-medium,
MODEL_REVISION=08e178d48790749d25932bbc082711ddcfdfbc4f, MODEL_PATH=/models/medium,
BEAM_SIZE=5 ; autres options identiques. Bornes : beam 1–5, threads 1–8, VAD booléen,
timeout self_hosted 1–1200 s. FAST est un label administratif, aucun modèle nommé fast.
Les labels n'appliquent pas de paramètres cachés : configurer modèle/beam explicitement.
Compose transmet ces options ; monter uniquement le modèle concerné en lecture seule.
L'image standard ne télécharge pas Whisper : créer une variante installant l'extra
`[whisper]` si nécessaire. Les tests Docker restent avec faux fournisseur, non avec
ces poids. Ne pas pointer le worker vers un localhost hôte supposé depuis un conteneur.

Provenance : profil, modèle/révision déclarée, device, compute, beam, threads, VAD,
tâche transcribe, contexte précédent désactivé. La révision est déclarée par l'admin ;
le banc vérifie les poids, le runtime ne certifie pas un cache modifié par l'opérateur.
Langue auto par défaut ; `X-Audio-Language: fr` ou `ja` seulement sur choix explicite.
Android ne transmet plus sa locale UI comme langue imposée et reprend la détection
retournée. Une mauvaise détection reste à confirmer/corriger manuellement à terme.
Pas de nouvelle interface de profils Android ni changement d'un brouillon consenti.

Le moteur mesure charge/décodage/inférence/total sans logger le contenu ; ces mesures
servent au banc. Le processus neuf par travail, timeout et PDEATHSIG sont préservés.
Le cache interne d'une instance sert seulement au diagnostic chaud isolé, pas de
modèle résident en production. `tokenizer.json` est requis pour interdire le fallback
réseau même si local_files_only=True. Le préfiltre n'écarte que le PCM exactement nul,
pas une parole faible non nulle ; le VAD peut encore omettre une voix faible.
Le résultat vide reste NO_SPEECH. Voir le [bilan réel](WHISPER_SMALL_MEDIUM_BENCHMARK.md).

Reproduction opt-in : `prepare-whisper-corpus.py --help`, puis
`whisper_benchmark.py --help`, `test-whisper-recovery.py --help` et
`test-whisper-adb.py --help`. Les scripts exigent un environnement/modèles locaux,
`--authorized` et un registre de qualification hors Git ; **ne pas les rejouer sur
le registre 03B épuisé** ni créer un nouveau registre pour contourner le budget.

## Préparation 03C — 17 novembre 2026, aucune nouvelle inférence

Voir [diagnostic acoustique 03C](WHISPER_03C_ACOUSTIC_DIAGNOSIS.md).
Huit WAV historiques intacts et décodages PCM/PyAV/FFmpeg identiques ; pas de clipping.
Intelligibilité TTS non certifiée sans écoute humaine ; aucune conclusion générale sur
Whisper. Auto/fr/ja explicites avant envoi, langue détectée séparée de la correction
et capture approuvée protégée. Migration Room 3→4 additive, backend SQLite v5 inchangé.
Chronologie et métriques de segments préparées sans changer les paramètres d'inférence.
Corpus humain seulement proposé : consentement, voix japonaise et fichiers manquants.
Nouveau budget **20 proposé, non autorisé, zéro appel exécuté** ; ancien 24/24 inchangé.
Aucun Qwen/cloud ni activation du microphone. Volume média nul ne bloque pas la parole
humaine directe. PR #25 reste brouillon ; ne pas fusionner sur la seule CI ni lancer 04.

## 03C-FR-v2 — huit comparaisons sur voix naturelle, 18 novembre 2026

[Rapport français](WHISPER_03C_FRENCH_VOICE.md). Quatre clips enregistrés et écoutés
par le propriétaire dans MemoPousse, mêmes fichiers Small/Medium, CPU INT8/fr explicite.
Huit appels sur huit consommés, sans retry, 8/20 au registre 03C ; ancien 03B 24/24 intact.
TTS/japonais suspendus explicitement, aucun budget réaffecté ni voix privée publiée.
WER regroupé : Small 7,35 % contre Medium 2,45 % ; temps moyens 20,8 s / 67,4 s,
pics RSS 827 / 2217 Mio. Medium meilleur sur H1 et H4, pas de gain de sens sur H2/H3.
Négation H2 conservée dans les deux, écholocation à corriger ; H4 sans phrase entière
manquante repérée, mais sommeil/souhait altérés par Small et corrects dans Medium.
Une faible erreur de mots ne garantit pas la fidélité du sens. Pas de comparaison
auto/fr indépendante ni de généralisation au bruit, à d'autres voix ou langues.

Pipeline H2 complet vérifié : véritable upload Android, worker Small réel compté
comme troisième essai, réception Room, correction/approbation par le propriétaire,
une seule capture Room/API au même UUID et texte identique, SYNCED et outbox vide.
Transcription brute, audio et provenance préservés, approbation répétée idempotente.
Les quatre originaux et copies voix restent conservés jusqu'à accord explicite de
nettoyage. Paramètres/tunnel/API temporaires retirés après contrôle, sans effacer les
données. Acoustique et parcours favorables à un pilote français **supervisé**.
PR #25 reste brouillon, aucune fusion, aucun appel cloud/Qwen/LiteLLM ni Sprint 04.
