# ADR 0009 — FSRS-6 local, projection dérivée des événements

Statut : retenu pour Sprint05A, examen via PR en brouillon.

Les autoévaluations Android sont canoniques, append-only et liées à une révision.
Nous portons le scheduler MIT py-fsrs6.3.3/e40a5a7 en Kotlin pur, sans dépendance
Android dans les équations et sans réseau/natif/Python à l'exécution. Voir
[références, licence et comparaison des implémentations](../FSRS_SCHEDULER.md).
FSRS-Kotlin examiné n'est ni une dépendance pure ni une source licenciée retenue.
Rust courant ayant un défaut FSRS-7, ne pas importer implicitement ses paramètres.

Room7 ajoute une projection par carte, FK cascade, versions/empreinte et curseur.
Historique et projection sont validés atomiquement lors de grade. Les révisions de
contenu repartent NEW, aucune note ancienne n'est attribuée au nouveau contenu.
Reconstruction par lots reprenables ; ordre sequence et temps effectif monotone,
horodatages bruts conservés. Cache invalide/incomplet jamais présenté comme prêt.

La sauvegarde v2 conserve les données sources et ne versionne pas un cache dérivé.
V1/v2 restaurées reconstruisent les échéances depuis les dates historiques, pas
l'import. Les séquences rebasées doivent conserver l'ordre par carte. L'algorithme
et la politique figés rendent la reconstruction reproductible ; une future mise à
jour peut recalculer des estimations différentes, sans modifier les événements.

Conséquences : pas de backend, IA, optimisation personnelle, sélection quotidienne,
notification ou fuzz. Les états sont des estimations statistiques, pas une mesure
directe des connaissances. Grade peut rattraper un historique très long dans sa
transaction, avec mémoire bornée mais durée proportionnelle ; le backfill IO vise à
réduire ce cas. Les anomalies d'horloge restent visibles et ne sont pas réparées.
