# Feuille de route

| Sprint | But | État |
|---|---|---|
| 00 | Fondations, GitHub privé, builds, CI | Validé : dépôt publié, chaîne Gradle, backend et container verts |
| 01A | Capture Room, historique, recherche, export hors ligne | Validé sur Android 15, commit 3583b9a |
| 01B | Créations/suppressions vers serveur, outbox et résilience | Livré via PR #16/#17 ; 25 JVM, 19 Room/sécurité, 34 backend et E2E réseau physique réussis ; CI push/PR du head final verte |
| 02 | Extraction/classification structurée, adaptateurs LLM | Implémenté : worker durable, consentements, consultation/correction Android ; 162 backend et 46 JVM, tests synthétiques physiques. Qualification Qwen détaillée en 02B/02C |
| 02B | Qualification Qwen local/Tailscale | Compatibilité et pilote démontrés ; 18 appels, correctifs langue/doublon ; prompt final 4 cas isolés + 1 combiné, passe homogène restant à faire |
| 02C | Qualification homogène prompt 3 et généralisation ciblée | 6/6 historiques + 6/6 inédits, assertions/revue Codex ; PR #23 fusionnée après examen humain ; qualification favorable pour pilote supervisé, fiabilité générale/factuelle non garantie |
| 03 | Audio local, transcription configurable et reprises | Pipeline technique validé ; E2E synthétique et Docker réussis, micro/réécoute inspectés sur Android 15 le 17 novembre ; acoustique réelle non qualifiée faute de modèle STT |
| 03B | Qualification acoustique Small/Medium | Clos avec résultats TTS partiels documentés ; suivi français accepté en 03C, aucune validation générale ou japonaise |
| 03C-FR | Qualification voix naturelle française | Clos pour pilote supervisé après examen du propriétaire ; huit essais, correction humaine H2, capture unique et sync vérifiées ; publication via PR #25 |
| 04A | Cartes manuelles, quiz et historique locaux | Implémenté et testé sur Android 15 ; Room v5, revue favorable du propriétaire, clôture via PR #26 sous contrôle des six checks |
| 04B-1 | Sauvegarde/restauration locale des découvertes et de la pédagogie | Implémentée, tests et validation dans BACKUP_RESTORE ; PR en brouillon pour examen, sans fusion automatique |
| 04B | Propositions de cartes IA avec acceptation humaine | Reporté, aucun appel autorisé |
| 05 | Planification locale fiable, FSRS évalué | À faire |
| 06 | Rappels pédagogiques, silence/vacances/report | À faire |
| 07 | Exploration facultative, relations, ressources vérifiées | À faire |
| 08 | Matrice appareils, sécurité et préversion privée | À faire |

01B reste un protocole unidirectionnel : pas d’import automatique, fusion ou reprise
des corrections backend. [Synchronisation](SYNCHRONIZATION.md). Vérifier le rapport
réel de validation avant de considérer le sprint terminé ; ne pas confondre CI et
tests instrumentés sur le téléphone. Aucun déploiement personnel ni modification
Tailscale. Les sprints audio/quiz/FSRS restent soumis à une nouvelle autorisation.
La lecture des résultats IA du Sprint 02 ne change pas l’autorité des captures.

[Résultats Qwen et limites de couverture](QWEN_LIVE_QUALIFICATION.md). Aucune activation automatique de l’IA sur les notes privées.

[Qualification finale 02C](QWEN_FINAL_QUALIFICATION.md) : budget Qwen de 12 consommé, aucun appel supplémentaire ; les essais Whisper distincts sont décrits en 03B.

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

## État 04B-2 — 20 novembre 2026

04B-1 clos après fusion #27 : sauvegarde/restauration pédagogique locale supervisée,
JSON non chiffré, audio/secrets exclus. 04B-2 : propositions IA et provenance en cours
d'examen, tests déterministes, qualification physique encore en attente de l'autorisation
ADB. Qualification réelle Qwen distincte : dix essais proposés, aucun budget accordé.
Priorités avant clôture : migrations/provenance/backup v2 sur appareil puis bilan du
faux fournisseur. Aucun FSRS/Sprint05 commencé. La qualification pédagogique réelle
et les décisions de fusion restent soumises à examen du propriétaire.
