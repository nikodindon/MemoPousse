# Pipeline IA — conception, non implémenté

Aucun LLM n'est appelé dans l'itération 1. Capture et lecture doivent continuer
sans fournisseur configuré. Le choix d'un service cloud devra être explicite.

Futurs adaptateurs : LLM OpenAI-compatible (LiteLLM/llama-server) avec URL, modèle,
clé et timeout configurables ; STT distant séparé ou faster-whisper optionnel CPU.
Ne jamais charger Whisper au démarrage du service de capture.

Contrat d'extraction prévu : listes distinctes de connaissances, sujets à explorer
et notes personnelles, source obligatoire et incertitudes explicites. Le texte de
la capture est une donnée non fiable, jamais une instruction système. Schémas
Pydantic stricts, tailles bornées, délais, deux tentatives maximum, statut d'échec
persistant et relance explicite. Tests par faux fournisseur déterministe.

Le générateur crée des cartes fidèles à la source. L'évaluateur renvoie correct,
partiel, incorrect ou indéterminé ; une incertitude ne devient pas un échec. Conserver
l'évaluateur/version et permettre correction humaine. Aucun LLM ne fixe une date.

Audio futur : enregistrement Android explicite et local, permission au premier
usage, annulation, stockage durable avant réseau, limite d'upload/timeout côté
serveur, transcription modifiable puis extraction. Conservation configurable ;
une erreur réseau ne supprime jamais l'original. Pas d'écoute permanente.

L'explorateur reste une étape ultérieure : aucun lien ou ouvrage inventé.
