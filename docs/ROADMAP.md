# Feuille de route

| Sprint | But | État |
|---|---|---|
| 00 | Fondations, GitHub privé, builds, CI | Code écrit, validation/push partiellement bloqués |
| 01 | Capture Room, historique, hors ligne, outbox et sync | Capture écrite ; sync à faire |
| 02 | Extraction/classification structurée, adaptateurs LLM | À faire |
| 03 | Audio local, transcription configurable et reprises | À faire |
| 04 | Cartes/quiz, évaluation corrigible, historique | À faire |
| 05 | Planification locale fiable, FSRS évalué | À faire |
| 06 | Rappels WorkManager, silence/vacances/report | À faire |
| 07 | Exploration facultative, relations, ressources vérifiées | À faire |
| 08 | Tests physiques, résilience, sécurité, préversion privée | À faire |

Avant d'ouvrir un grand sprint, examiner l'itération 1 avec le propriétaire.
Priorité de reprise : checkout inscriptible et accès GitHub, première compilation
réelle avec Room/KSP, tests ViewModel et Room sur appareil, corrections éventuelles,
CI observée, puis seulement tranche de synchronisation HTTPS idempotente.

Import local et édition avec conservation de l'original précéderont toute suppression
synchronisée. Le protocole devra traiter tombstones et conflits sans écrasement.
