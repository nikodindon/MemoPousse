# Qualification Whisper — Sprint 03

16 novembre 2026 : **transcription acoustique réelle non qualifiée**.

Le proxy LiteLLM personnel a été interrogé sans génération : quatre alias chat/cloud,
aucun modèle STT opérationnel identifié. La route audio existe et rejette un multipart
incomplet en 422 ; cela ne prouve pas qu’elle puisse transcrire un fichier.
Aucun cloud, téléchargement de modèle ou nouvel appel Qwen effectué.

L’adaptateur faster-whisper est facultatif (`pip install './backend[whisper]'`) et
requiert un répertoire local contenant `model.bin`, monté en lecture seule pour le
worker. `MEMOPOUSSE_STT_ENGINE=faster_whisper`, `MODEL` est l’identifiant administré,
`MODEL_PATH` le chemin existant ; CPU/int8 par défaut, CUDA uniquement par choix explicite.
`local_files_only=True` interdit le téléchargement implicite. La dépendance et le modèle
n’ont pas été installés/chargés pour simuler une qualification.

La CI utilise un faux fournisseur explicitement réservé aux tests. WAV de tonalité,
silence numérique, transport multipart, persistance, reprise et approbation humaine
sont testés. Aucun de ces tests ne mesure taux d’erreur de mots, accents, bruit,
français/japonais ou hallucinations sur silence réel.

Étape suivante : configurer un modèle STT réel autohébergé ou autoriser explicitement
une route cloud identifiée, puis fixer petit budget et corpus vocal synthétique.
Mesurer fidélité, silence, noms propres, langues, latence et erreurs, avec revue humaine.
Une transcription reste toujours un brouillon jusqu’à approbation, même après qualification.

Le 17 novembre : microphone, réécoute et persistance des enregistrements réels
inspectés sur Android 15, sans aucun envoi de ces clips. Un test chat ERNIE via
LiteLLM a été explicitement autorisé et réussi ; il ne qualifie ni le décodage vocal
par ce modèle ni `/audio/transcriptions`. La limite acoustique ci-dessus reste entière.
