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
| 03B | Qualification acoustique Small/Medium | Partielle : vrais modèles et deux E2E Android importés ; échecs sémantiques, FAST incomplet, voix humaine/micro à qualifier ; PR ouverte |
| 04 | Cartes/quiz, évaluation corrigible, historique | À faire |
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
