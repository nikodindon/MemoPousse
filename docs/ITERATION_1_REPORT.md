# Rapport de première itération — MemoPousse

15 novembre 2026. **Livraison locale partielle, pas de publication GitHub vérifiée.**

Complément après diagnostic : Git local a été restauré dans
`/home/niko/projects/memopousse/artifacts/MemoPousse-checkout`, avec un `.git`
normal et inscriptible, les trois commits d'origine et tous les fichiers préservés.
`origin` cible https://github.com/nikodindon/MemoPousse.git. Un commit documentaire
supplémentaire consigne la réparation. Le bundle original n'a pas été modifié.

La cause du défaut Git est prouvée par un montage tmpfs en lecture seule sur le
`.git` initial. La cause de l'échec réseau dans cette session est également observée :
création de socket TCP interdite et résolution DNS impossible. Le connecteur confirme
l'identité nikodindon ; la connexion du compte n'a pas été supprimée. La politique
de session interdit les demandes d'élévation sandbox. Publication, visibilité privée
et CI restent non vérifiées. Voir PROGRESS pour les commandes et erreurs exactes.
Les points ci-dessous conservent le rapport de l'itération initiale.

1. **Repository** : cible https://github.com/nikodindon/MemoPousse. Création privée
   tentée, non aboutie. Le shell ne joint pas l'API et le connecteur retourne 404.
   Aucun dépôt n'a été rendu public ni écrasé.
2. **Branche/commits** : main dans le bundle local. d93ed03 (backend), 773e0e2
   (Android/CI), puis commit de documentation. `.git` étant en lecture seule, les
   métadonnées temporaires et la procédure de restauration sont dans PROGRESS.
3. **Architecture** : Android Kotlin/Compose, ViewModel/Flow, Room privée ; backend
   FastAPI/Pydantic avec SQLite. Android sera canonique pour les révisions hors ligne.
   Un déploiement backend par utilisateur ; aucun système distribué anticipé.
4. **Fichiers principaux** : android/app/src/main/java/com/nikodindon/memopousse/
   contient MainActivity, MemoPousseApplication, data/CaptureDatabase.kt,
   data/CaptureRepository.kt, ui/CaptureViewModel.kt et ui/MemoPousseApp.kt.
   Backend : backend/app/main.py, config.py, models.py, storage.py et tests/test_api.py.
   Configuration : docker-compose.yml, backend/Dockerfile, .github/workflows/ci.yml,
   AGENTS.md et docs/PROGRESS.md.
5. **Fonctionnalités réalisées dans le code** : saisie locale, liste, recherche,
   détail, suppression confirmée, export JSON, états UI et FR/EN. API authentifiée
   de création/lecture/correction/suppression/export avec source originale immutable.
6. **Réellement vérifié utilisable** : API via client ASGI en mémoire et stockage
   SQLite persistant, sans modèle IA, GPU ou réseau. Interface Android non exécutée :
   les parcours décrits ne doivent pas être assimilés à une validation sur téléphone.
7. **Backend** : 13 tests passent ; Ruff et compilation Python réussis. Uvicorn
   démarre/termine proprement, mais curl HTTP échoue dans le contexte réseau restreint.
8. **Android** : 3 tests JUnit des règles de capture passent via compilateur Kotlin
   direct. Tests ViewModel et Room préparés mais non exécutés. XML/ressources vérifiés.
9. **Compilation** : Gradle tenté avec et sans cache ; restriction réseau interne
   empêche le démarrage. Aucun APK produit, Compose/Room non compilés. SDK/Java présents.
10. **ADB** : binaire détecté et deux tentatives de détection exécutées. Ouverture
    du socket ADB refusée ; présence de téléphone indéterminable. Aucune installation.
11. **CI** : workflows Python, JVM/lint/APK et Docker écrits. Non déclenchés et aucun
    résultat distant observé, car le push n'a pas abouti. Compose config valide ;
    build/exécution Docker non testés, accès au daemon refusé.
12. **Problèmes connus** : Git local protégé ; restrictions GitHub/Maven/sockets ;
    Room actuel absent du cache ; schéma à générer ; aucune synchronisation/import.
    Le pip check global signale un conflit préexistant pygount/rich hors projet.
13. **Risques** : compilation Android encore susceptible de révéler des erreurs ;
    pas de tests d'accessibilité/UI ; API mono-utilisateur et non auditée ; stockage
    non chiffré par l'application ; migrations, limites HTTP en amont et tombstones
    nécessaires avant déploiement distant/sync. Détails dans SECURITY et ARCHITECTURE.
14. **Prochaine étape recommandée** : examiner cette base, reprendre dans un checkout
    avec les accès requis, vérifier GitHub privé, obtenir la première compilation
    complète et exécuter Room/parcours sur appareil avant la synchronisation.

## Critères d'acceptation

| Critère | État |
|---|---|
| Repository privé créé / fichiers poussés | Non atteint |
| Backend avec endpoints opérationnels | Validé en ASGI, HTTP TCP non validé |
| Démarrage documenté et tests backend essentiels | Oui |
| Projet Android et interface réelle dans le code | Oui, exécution non validée |
| Capture persistante sur téléphone | Implémentée, validation matérielle en attente |
| Compilation APK | Bloquée |
| ADB détecté / tests physiques si appareil présent | Outil détecté ; détection appareil bloquée |
| Architecture, AGENTS et PROGRESS | Oui |
| CI configurée / succès observé | Configurée ; aucun succès observé |
| Absence de secrets committés | Fichiers versionnés inspectés, tests synthétiques uniquement |

Arrêt à cette première itération pour examen du propriétaire. Aucun sprint majeur
suivant, déploiement personnel ou changement réseau n'a été entrepris.
