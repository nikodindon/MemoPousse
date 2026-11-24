## Sprint06B — état courant

06A est fusionné PR#36/main3476fb1, qualification physique finale réussie :9 tests
persistance,1 UI opt-in,114 instrumentés actifs et14 ignorés ; voir la PR pour les
preuves finales. Les mentions historiques d'attente ci-dessous sont conservées.
06B ajoute Room8 et le registre local, activation réelle distincte désactivée par
défaut, worker unique sans réseau et notification générique secrète. Aucune activation
du profil personnel ou notification réelle de test autorisée. Les garanties, limites
et procédures sont dans [REMINDER_DELIVERY](REMINDER_DELIVERY.md). Pas d'exactement
une fois ; consommation avant appel, reprise incertaine sans rejeu. FSRS-6/quotidien,
sauvegardesv1/v2, budgets et backend inchangés. PR06B en brouillon, aucun07/08.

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
| 04B-1 | Sauvegarde/restauration locale | Fusionnée PR#27, SAF physique validé |
| 04B-2 | Propositions IA, provenance et sauvegardev2 | Fusionnée PR#28, validation technique simulée |
| Qualification cartes | ERNIE via LiteLLM | PR#29 fusionnée,10/10, recommandation B, injection non qualifiée |
| 05A | FSRS-6, projection locale et reconstruction | Fusionné PR #30, main 05758e6 ; références numériques et Android validés |
| 05B | Parcours quotidien et échéances visibles | Fusionné PR#35, main ceaebf5 ; quotidien Android15 validé |
| 06A | Consentement, préférences et politique locale des rappels | Implémentation pour examen ; aucun envoi ni travail programmé |
| 06B | Permission et délivrance différée des rappels | Non commencé, autorisation distincte |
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
d'examen, tests déterministes, qualification physique acquise avec fournisseurs simulés. Qualification réelle Qwen distincte : dix essais proposés, aucun budget accordé.
Migrations/provenance/backup v2 et parcours avec faux fournisseur validés sur appareil. Aucun FSRS/Sprint05 commencé. La qualification pédagogique réelle
et les décisions de fusion restent soumises à examen du propriétaire.

## État actuel — Sprint 05A (21 novembre 2026)

PR#27/#28/#29 fusionnées ; les anciens comptes rendus de brouillon ci-dessus sont
historiques. Sauvegardev2/lecturev1 et provenance durables conservées. Qualification
ERNIE via LiteLLM : dix tentatives10/10 consommées, recommandation B, injection
non qualifiée ; aucune qualification Qwen déduite.

FSRS-6 local est ajouté au Sprint05A : moteur Kotlin pur py-fsrs6.3.3/e40a5a7 MIT,
Room7 additive et chaîne1→7. Historique append-only canonique par séquence/révision ;
projection reconstruisible par lots, temps effectif monotone et grade atomique.
Cartes manuelles/IA acceptées utilisent le même moteur. Modification effective =NEW,
ancienne révision exclue, suppression en cascade. Les sauvegardesv1/v2 n’exportent
pas le cache : reconstruction depuis les dates historiques, jamais la date d’import.
Un réimport identique ne décale pas les échéances. Une future version pourra recalculer
les estimations différemment.

Aucun appel IA/STT, changement backend ou service personnel. Budgets ERNIE10/10,
Whisper03B24/24 et03C8/20 intacts. H2/quatre voix/journaux préservés. Pas de fuzz,
optimisation personnelle, notification, nouvelle sélection quotidienne ou écran
d’échéances. 05B/06 exclus ; PR05A en brouillon sans fusion automatique. Les états
sont des estimations statistiques, pas des preuves de mémorisation.

[Spécification05A](FSRS_SCHEDULER.md).
