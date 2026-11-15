# Rapport de première itération — état actualisé au 15 novembre 2026

La première itération contient Android Kotlin/Compose/Room et un backend
FastAPI/Pydantic/SQLite indépendant, ainsi que Docker, tests, CI et documentation.
Le téléphone est la source de vérité locale et le sera pour les futures révisions.
Le serveur est mono-utilisateur par déploiement ; l'original des captures est conservé.

Le dépôt **https://github.com/nikodindon/MemoPousse existe en privé**, confirmé par
le connecteur. La création/publication initiales ont été réalisées depuis le terminal
du propriétaire. Les anciennes mentions d'impossibilité de création décrivaient
la session restreinte initiale, pas l'état actuel du dépôt.

Le checkout normal à utiliser est :
`/home/niko/projects/memopousse/artifacts/MemoPousse-checkout`, branche main,
origin = https://github.com/nikodindon/MemoPousse.git. Les commits d93ed03, 773e0e2,
30f5bba et be5f69e restent préservés. Le .git protégé de l'ancienne racine n'a pas
été remplacé. Les bundles d'origine sont conservés.

Le code permet capture, liste, recherche, détail, suppression confirmée et export
JSON local, et gestion des captures authentifiées côté API. La synchronisation,
l'audio, les quiz et la répétition espacée ne sont pas développés.

La correction Android actuelle remplace trois context.getString par les ressources
Compose, corrige les pluriels, explicite les règles de sauvegarde Android et retire
une ressource inutilisée. Aucun changement de dépendances ni suppression de Lint.
Le schéma Room généré est désormais versionné.

Résultats de cette session : 6 tests Kotlin/JUnit réussis, dont 3 ViewModel, après
recompilation directe ; 13 tests backend réussis avec uvloop, Ruff réussi ; ressources
compilées avec aapt2 ; Lint CLI hors ligne ne signale aucune issue. La chaîne
complète Gradle et les tests Room/ADB restent bloqués
par les permissions de cette session. Un APK préexistant signé de 11 262 442 octets
est constaté, mais il précède les corrections et n'est pas un nouveau build validé.

Le **[rapport de validation Android](ANDROID_VALIDATION.md)** contient les trois
erreurs corrigées, l'analyse exhaustive des 15 avertissements, les commandes/erreurs,
les limites de couverture et les actions exactes à lancer dans le terminal normal.
[PROGRESS](PROGRESS.md) donne l'état de reprise et les prochaines étapes.

La livraison demeure partiellement validée tant que le build complet corrigé,
les parcours sur appareil et la CI n'ont pas été observés. Le push des corrections
a échoué avec Could not resolve host: github.com ; le commit reste local. Cela
ne signifie pas que GitHub est déconnecté.
Aucun sprint LLM, Whisper ou FSRS n'est lancé.
