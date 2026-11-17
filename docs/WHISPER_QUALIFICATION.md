# Qualification Whisper — état Sprint 03B

17 novembre 2026 : **inférence locale réelle démontrée, qualification acoustique
incomplète et défavorable à une validation quotidienne générale**.

Small et Medium multilingues Systran effectivement chargés en CPU INT8 dans un
venv isolé. Corpus vocal TTS local français/japonais fixé avant essai, sans voix
privée ni cloud. Budget 24/24 consommé, erreurs comprises. MEDIUM produit huit
résultats (quatre fidèles au sens), FAST seulement trois résultats valides (un fidèle).
Il manque cinq résultats FAST : aucune comparaison globale équilibrée revendiquée.

Les deux réussissent l'unique japonais synthétique, mais échouent sur une négation
française et altèrent plusieurs mots/sens. MEDIUM ne démontre aucun gain sur les
trois cas communs ; plus lent et jusqu'à 3335 Mio RSS. Silence/bruit synthétique
sans parole sur MEDIUM : texte vide. Ambiance réelle, faible voix et notes naturelles
longues restent non qualifiées. WER/CER et revue sémantique détaillés dans le
[rapport reproductible](WHISPER_SMALL_MEDIUM_BENCHMARK.md).

API/file/worker Small réels : interruption en pleine génération, expiration réelle
du lease et reprise réussies. Deux parcours sur Android 15 avec audio TTS importé,
vrais modèles, correction, approbation atomique, sync et nettoyage ciblé réussis.
Ce n'est pas un nouvel enregistrement microphone ni une qualification de voix humaine :
le banc haut-parleur/micro est bloqué par volume média nul, sans modifier le téléphone.
La fidélité brute de ces deux transcriptions échoue malgré le succès technique.

## Installation et protections

`pip install './backend[whisper]'` installe les versions qualifiées : faster-whisper
1.2.1, CTranslate2 4.9.0, **PyAV 16.1.0**. PyAV 19 a provoqué des erreurs de décodage ;
les tentatives échouées restent comptées. FFmpeg/FFprobe sont nécessaires.
Le runtime requiert un répertoire local complet (model.bin, config.json, tokenizer.json),
`local_files_only=True`, aucun téléchargement implicite. Ne jamais committer les poids.
Le label de profil ne télécharge ni ne sélectionne un modèle automatiquement.
Voir [configuration](AUDIO_PIPELINE.md#profils-administratifs-03b).

Le budget initial est épuisé. Ne pas relancer les bancs réels sans nouveau budget,
ni Qwen/ERNIE/cloud. Les tests standard utilisent des doubles sans modèle installé.
Une transcription reste un brouillon jusqu'à approbation, source toujours conservée.
PR ouverte tant que les défauts/limites majeurs ne sont pas qualifiés. Aucun modèle
STT LiteLLM n'a été identifié, les alias chat/cloud ne sont pas des moteurs Whisper.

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
