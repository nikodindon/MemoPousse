# ADR 0001 — capture locale et backend indépendant

Statut : accepté pour l'itération 1.

Le besoin prioritaire est une capture qui ne se perd pas quand le réseau ou l'IA
échoue. Android utilise Room et reste canonique pour les données locales et futures
révisions. Le backend mono-utilisateur reçoit seulement des demandes explicites.
Aucun moteur de planification dupliqué côté Python. Pas de synchronisation à la volée
sans outbox transactionnelle ni de compte/multi-appareils prématuré.

Conséquences : deux stockages distincts pour l'instant, pas d'affichage de faux statut
sync. L'API de création accepte un UUID et est idempotente. La future sync doit
ajouter les tombstones et la gestion des révisions locales avant modifications.

Le serveur utilise SQLite standard plutôt qu'un ORM pour une seule table ; FastAPI
et Pydantic forment la frontière. L'initialisation crée le schéma, les évolutions
exigeront des migrations. Pas de promesse de FSRS avant évaluation amont.

Android utilise une navigation par état Compose pour quatre vues simples, sans
Navigation supplémentaire. Ajouter un graphe de navigation quand les liens profonds
ou séances persistantes le justifieront. Le DI reste explicite et testable.

Validation du 15 novembre 2026 : décision inchangée. Build Gradle et test Room
sur Android 15 réussis. Les tests sur téléphone utilisent une base temporaire
uniquement nommée ; le script ADB lance directement l’instrumentation et conserve
le package cible et ses données, sans nettoyage Gradle par désinstallation.

Les parcours UI après déverrouillage confirment la capture locale, la persistance
après arrêt du processus et l’export fidèle. Aucun ajustement architectural requis ;
les essais sur téléphone restent limités aux données synthétiques explicitement créées.
