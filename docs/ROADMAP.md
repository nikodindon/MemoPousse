# Feuille de route

| Sprint | But | État |
|---|---|---|
| 00 | Fondations, GitHub privé, builds, CI | Dépôt privé publié, corrections Lint écrites, build complet à valider |
| 01 | Capture Room, historique, hors ligne, outbox et sync | Capture écrite ; sync à faire |
| 02 | Extraction/classification structurée, adaptateurs LLM | À faire |
| 03 | Audio local, transcription configurable et reprises | À faire |
| 04 | Cartes/quiz, évaluation corrigible, historique | À faire |
| 05 | Planification locale fiable, FSRS évalué | À faire |
| 06 | Rappels WorkManager, silence/vacances/report | À faire |
| 07 | Exploration facultative, relations, ressources vérifiées | À faire |
| 08 | Tests physiques, résilience, sécurité, préversion privée | À faire |

Avant d'ouvrir un grand sprint, examiner l'itération 1 avec le propriétaire.
Priorité de reprise : compilation complète des corrections Android dans le terminal
normal, tests Room et parcours UI sur appareil, CI observée, puis seulement tranche
de synchronisation HTTPS idempotente. Le dépôt privé est publié, les six tests
JVM passent et le schéma Room généré est versionné.

Import local et édition avec conservation de l'original précéderont toute suppression
synchronisée. Le protocole devra traiter tombstones et conflits sans écrasement.
