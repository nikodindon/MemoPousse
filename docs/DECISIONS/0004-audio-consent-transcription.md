# ADR 0004 — Audio privé, transcription différée et approbation humaine

Statut : adopté pour le Sprint 03.

L’audio est une source privée distincte d’une découverte canonique. Le téléphone
conserve un fichier privé et ses métadonnées Room ; le micro est explicite et limité
au premier plan. L’upload nécessite un accord par brouillon lié au backend et à
l’empreinte du moteur réel. Un proxy local ne dispense jamais de consentement cloud.

L’API reçoit un flux borné avec UUID/hash, finalise son fichier puis la file SQLite.
Le worker séparé utilise lease/token, budgets indépendants et sous-processus borné.
Les appels LiteLLM multipart et faster-whisper partagent le contrat de transcription.
L’API de captures demeure utilisable sans STT. Aucun faux moteur en production.

La réponse devient un texte corrigible, jamais une capture automatiquement. Une
transaction Room lie une unique capture à l’audio et à l’outbox existante ; le texte
reçu reste intact. Effacer un audio ne supprime pas sa découverte approuvée.
La suppression distante pose un tombstone avant retrait : réponses tardives et upload
rejoué ne peuvent ressusciter le brouillon. Les tombstones ne sont pas purgés.

Conséquences : quota disque et sauvegarde coordonnée base/fichiers nécessaires ;
l’analyse acoustique réelle reste une qualification séparée du test protocolaire.
Pas de service permanent, écoute de fond, cloud implicite ou régénération des corrections.
