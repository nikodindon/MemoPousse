# FSRS-6 — Sprint 05A

## État actuel et périmètre

Moteur et projection locaux ; aucune inférence, réseau, optimisation personnelle,
notification ou nouvelle sélection de session. Le quiz conserve une occurrence par
carte. Les échéances sont disponibles aux lecteurs locaux, pas encore présentées
comme parcours quotidien (05B). Une autoévaluation reste déclarative ; rétention,
difficulté et stabilité sont des estimations, pas des preuves de connaissances.

## Référence immuable et droits

Référence canonique : [py-fsrs v6.3.3, commit
e40a5a74799a12c9b15e01559a9b2c9f6be7a648](https://github.com/open-spaced-repetition/py-fsrs/tree/e40a5a74799a12c9b15e01559a9b2c9f6be7a648).
Port Kotlin des équations et de la politique `Scheduler.review_card`, sans fuzzing.
Licence MIT, Copyright 2022 Open Spaced Repetition ; texte complet inclus dans
`android/app/src/main/assets/third_party/py-fsrs-LICENSE.txt`, donc dans l'APK.

Références examinées séparément :

- [FSRS-Kotlin 670f2f895f316a9f78dfd19b991d9bc523c9b037](https://github.com/open-spaced-repetition/FSRS-Kotlin/tree/670f2f895f316a9f78dfd19b991d9bc523c9b037)
  est lié à Android/Compose et à des classes applicatives absentes ; fuzz activé,
  Hard initial différent (5 min), pas de licence dans l'arbre examiné. Aucun code
  copié ; ce n'est pas notre référence de calendrier ni une dépendance.
- [fsrs-rs 9fb03928d8c8fd84f5b9df2b2f6ddc631e6cae81](https://github.com/open-spaced-repetition/fsrs-rs/tree/9fb03928d8c8fd84f5b9df2b2f6ddc631e6cae81)
  expose `FSRS6_DEFAULT_PARAMETERS` identiques, mais son défaut est désormais FSRS-7.
  Le modèle numérique utilise f32 et ne définit pas notre politique minute par minute.
  Examen du code et des tests, pas de revendication d'exécution du banc Rust.
- [Description des équations](https://github.com/open-spaced-repetition/awesome-fsrs/wiki/The-Algorithm).

FSRS-7 et toute optimisation sont exclus. Aucun changement de dépendance Android,
aucun runtime Python/natif ajouté. Java/Kotlin standard compatible minSdk26.

## Configuration figée

Version `FSRS-6/py-fsrs-6.3.3`, politique `memopousse-scheduling-1` :

```text
0.212,1.2931,2.3065,8.2956,6.4133,0.8334,3.0194,0.001,
1.8722,0.1666,0.796,1.4835,0.0614,0.2629,1.6483,0.6014,
1.8729,0.5425,0.0912,0.0658,0.1542
```

21 paramètres confirmés dans les références Python et Rust FSRS-6. Rétention0,90,
intervalle maximal36500 jours, fuzz désactivé. Apprentissage1 puis10 minutes ;
réapprentissage10 minutes. Again1, Hard2, Good3, Easy4 correspondent exactement aux
quatre niveaux existants. Hard au premier pas d'apprentissage =5 min30 ; Hard au
premier pas de réapprentissage =15 min, conformément à Python. Easy quitte ces étapes.
Aucune répétition intra-session n'est ajoutée : on peut faire une session volontaire
ultérieure. Les pas courts sont une politique de calendrier, pas les équations FSRS.

Empreinte SHA-256 déterministe de la version, politique, poids, rétention, maximum et
pas ; copies défensives dans le moteur. Les projections gardent versions et empreinte.
Une future évolution invalidera le cache, sans réécrire l'historique ; elle pourra
recalculer des échéances différentes. Pas de personnalisation exposée en05A.

## Mathématiques et temps

`domain/fsrs/Fsrs.kt` est pur : entrée typée `SchedulingState`, `FsrsRating`, temps
explicite ; sortie `ReviewTransition`. Double partout. Difficulté1–10 et stabilité
>=0,001 ; bornes des paramètres issues de Python, NaN/infini refusés.

Avec decay=-w20 et factor=0,9^(1/decay)-1 :
R(t,S)=(1+factor*t/S)^decay. L'intervalle inverse la courbe pour la rétention demandée,
arrondit aux jours entiers (ties-to-even comme Python), puis borne1–36500 jours.
Les transitions initiales, difficulté amortie/retour à la moyenne, stabilité à court
terme (<1 jour), rappel et oubli suivent les fonctions de la référence épinglée.
La difficulté précédente sert au calcul de stabilité, avant mise à jour de difficulté.

Instants UTC en millisecondes depuis epoch ; aucune conversion en jour civil local.
Les jours écoulés sont floor((tempsEffectif-dernierTempsEffectif)/86400000), comme le
`.days` Python pour un delta non négatif. Fuseau/heure d'été n'interviennent pas.
L'ordre canonique est `sequence`, jamais un tri par date brute. Temps effectif =
max(timestamp brut, dernier temps effectif). Le timestamp brut reste intact dans
ReviewEvent ; le compteur `clockRegressions` signale ces anomalies. Un recul ne
fabrique pas de temps écoulé négatif ; un saut futur erroné reste une limite de
l'horloge et peut retarder le calendrier. Aucune correction silencieuse des événements.

Dates hors epoch..année9999 et dépassements d'échéance refusés : transaction annulée,
pas de NaN/date enveloppée. La probabilité est calculée à la demande et n'est pas
persistée comme une constante ; une carte NEW renvoie0, pas une probabilité calibrée.

## Projection Room7 et transactions

Migration additive6→7 : table `review_schedules` et ses index statut/phase/échéance,
empreinte ; index `(cardId,cardRevision,sequence)` sur événements, anciens index gardés.
FK carte avec CASCADE. Aucun changement d'une ancienne ligne ou du backend SQLite6.
Schéma7 exporté ; chaîne1→7 maintenue sans migration destructive.

La projection porte carte/révision, versions/empreinte, statut, phase NEW/LEARNING/
REVIEW/RELEARNING, pas, stabilité/difficulté, dernier instant effectif, échéance,
derniers UUID/séquence traités et anomalies d'horloge.

- Création manuelle et acceptation IA : NEW créé dans la même transaction que carte
  et provenance. Aucune projection pour une proposition non acceptée.
- `grade` : contrôles historiques, premier événement canonique, rattrapage FSRS,
  acquittement et fin de session dans une transaction Room unique. L'UUID d'étape
  empêche une deuxième transition. Reveal/quitter/recréation ne sont pas une note.
- Modification effective : nouvelle révision NEW, anciennes notes inchangées et
  exclues ; sauvegarde identique ne change rien. Conflits optimistes conservés.
- Suppression carte/capture (y compris tombstone) : suppression transactionnelle des
  dépendances et cascade de projection, sans changement de l'outbox.

## Reconstruction et lectures

Après ouverture, un superviseur IO observe les invalidations Room. `rebuildChunk`
traite au plus32 cartes et256 événements par carte en transaction, puis rend la main.
Les marqueurs sont durables ; un arrêt conserve les lots terminés et reprend les
projections incomplètes. Une longue carte peut continuer au lot suivant sans charger
son historique entier. Les événements des anciennes révisions ne sont pas chargés.
`grade` rattrape tous les lots requis pour sa carte avant de valider sa transaction ;
la mémoire est bornée, le temps peut croître pour une très longue carte non initialisée.

Statut de service UNINITIALIZED/REBUILDING/READY/RECOVERABLE_ERROR ; par carte absence
ou empreinte/révision incorrecte =non initialisée, REBUILDING=incomplète. Après erreur,
appel explicite de `rebuild()` ou réouverture réessaie sans modifier les événements.
Pas de calendrier valide exposé avant achèvement ; les lecteurs excluent une révision,
empreinte ou dernier événement obsolète. Les autres cartes restent consultables.

`ScheduleRepository.state`, `recall`, `counts(at)` et `upcoming(limit<=500)` préparent05B.
Comptages SQL distinguent pending, NEW, à échéance(due<=at), apprentissage et
réapprentissage. Requêtes bornées, aucun chargement de toutes les cartes pour compter.
Le tri des échéances est UTC ; la future UI choisira son fuseau d'affichage.

## Sauvegardes

Format v2 inchangé, v1 toujours lu. La projection n'est pas exportée. Restauration
transactionnelle invalide uniquement les cartes réellement ajoutées/complétées, puis
reconstruction locale depuis leurs événements, sans horloge d'import ni réseau.
Les sessions actives restaurées restent STOPPED selon le contrat existant ; aucune
note PENDING inventée. Le rebasage des séquences conserve l'ordre par carte ; UUID et
dates historiques déterminent la même projection mathématique. Second import identique
n'invalide rien et ne décale pas les dates. Une carte jamais évaluée reste NEW.
JSON non chiffré, audio/secrets exclus, SHA-256 sans garantie d'authenticité.

## Validation et mesures

Fixtures produites indépendamment par `scripts/fsrs/generate-reference.py` avec le
checkout Python au commit exact (contrôlé), sans LLM ni fonctions Kotlin :134 séquences,
963 transitions. Quatre premières notes et toutes les paires, délais0/60/600/86399/
86400/86401s/5j/36500j, quatre séries50, série mixte500 et exemple avec oubli.
Comparaison stabilité(relative1e-9), difficulté(absolue1e-10), probabilité(1e-12),
phase/pas et échéances/intervalle exacts à la milliseconde. Tests de bornes séparés.

Banc synthétique opt-in `FsrsBenchmarkTest` :100/1000/10000 cartes, deux événements
par carte (20000 au maximum), reconstruction, grade, comptes/50 échéances, restauration
et comparaison de chaque état. Mesures réelles ci-dessous (Android15 RMX3834, CPU du téléphone, application debug).
Mémoire : échantillons heap/PSS, pas une mesure de pic ; taille logique approximée,
pas une taille physique SQLite garantie. Pas d'objectif de vitesse revendiqué a priori.

Validation physique et résultats effectifs : voir ANDROID_VALIDATION et PROGRESS.

## Exemple calculé par le moteur Kotlin

Sortie réelle de `FsrsTest.demonstrationUsesActualEngineOutput`, comparée aussi aux
vecteurs Python ; stabilité en jours. Horaires UTC, simulations synthétiques.

| Date | Niveau | Difficulté | Stabilité | Intervalle | Échéance |
|---|---|---|---|---|---|
| 2026-01-01T12:00:00Z | 3 | 2.118104 | 2.306500 | 10 min | 2026-01-01T12:10:00Z |
| 2026-01-01T12:10:00Z | 3 | 2.111214 | 2.306500 | 2 j | 2026-01-03T12:10:00Z |
| 2026-01-04T12:10:00Z | 3 | 2.104331 | 13.835840 | 14 j | 2026-01-18T12:10:00Z |
| 2026-01-14T12:10:00Z | 4 | 1.000000 | 76.863842 | 77 j | 2026-04-01T12:10:00Z |
| 2026-02-13T12:10:00Z | 1 | 7.026990 | 3.443733 | 10 min | 2026-02-13T12:20:00Z |
| 2026-02-13T12:20:00Z | 3 | 7.015191 | 3.443733 | 3 j | 2026-02-16T12:20:00Z |
| 2026-02-14T12:20:00Z | 3 | 7.003404 | 5.667426 | 6 j | 2026-02-20T12:20:00Z |

Le niveau1 du13 février entraîne un réapprentissage10 min après plusieurs rappels
positifs. Les valeurs décrivent ce modèle, pas une mesure de mémoire réelle.

## Banc réel sur Android15 — 21 novembre 2026

Une passe synthétique séquentielle, même méthode pour les trois tailles ; tous les
états reconstruits/restaurés ont été comparés (pas seulement les comptes).
Durées en millisecondes, incluent les accès Room. Le grade est mesuré après création
de session et révélation ; ces deux étapes ne sont pas incluses. La restauration
est mesurée séparément de la reconstruction et de la comparaison exhaustive.

| Cartes | Événements | Reconstruction | Comptes +50 échéances | Grade | Import | Reconstruction après import |
|---|---|---|---|---|---|---|
| 100 | 200 | 439 | 23 | 27 | 446 | 312 |
| 1000 | 2000 | 2050 | 39 | 20 | 2190 | 1866 |
| 10000 | 20000 | 38095 | 446 | 110 | 17177 | 30435 |

| Cartes | Heap avant/après (octets) | PSS échantillonné (Kio) | Projection logique estimée (octets) |
|---|---|---|---|
| 100 | 7070288 / 16212560 | 101381 | 25400 |
| 1000 | 26960464 / 18834000 | 110769 | 254000 |
| 10000 | 13038160 / 34046544 | 127370 | 2540000 |

Ces échantillons ne sont pas des pics mémoire et le GC peut réduire le heap mesuré.
L'estimation de projection additionne les longueurs de champs et un forfait pour
les scalaires, sans index/pages/fragmentation SQLite ; ce n'est pas une taille disque.
Le test complet (création, export, import, reconstruction, comparaison de toutes les
cartes et grade) a duré302,574s. Les bases synthétiques ont été supprimées par leur
nom dédié dans finally ; aucune base personnelle n'est cible de restauration.

À10000 cartes, le backfill38,095s doit rester hors thread UI et reprenable ; le
comptage/requête446ms doit être asynchrone et ne pas être déclenché à chaque frame.
Pas de promesse de latence générale, ni extrapolation à d'autres appareils ou à des
historiques plus longs. Les valeurs sont une passe debug, sans objectif arbitraire.

## Qualification physique finale — 22 novembre 2026

Le téléphone autorisé/déverrouillé a permis de terminer les essais restants sans
modifier le moteur ni son banc : test AI_ACCEPTED/AI_EDITED avec historique, restauration
et rebasage réussi ; quiz physique opt-in Correct/Facile/À revoir, trois événements,
idempotence, recréation, réouverture Room et restauration v2 d'un état mathématique
complet identique réussis. Suite ordinaire97 tests :86 actifs réussis,11 opt-in ignorés,
zéro échec,41,775s ; le quiz et les comparaisons d'intégrité sont exécutés séparément.
Les migrations et dix tests de persistance FSRS repassent. Même référence privée avant
et après, aucune donnée historique ni audio altéré. Benchmark précédent conservé,
aucune nouvelle passe. Voir [preuves et détail des tests ignorés](ANDROID_VALIDATION.md).

Code testé au HEAD2627613, mise à jour documentaire seulement ; six checks du HEAD
final suivis sur [PR#30](https://github.com/nikodindon/MemoPousse/pull/30). PR en brouillon
pour décision du propriétaire, aucune fusion automatique. L'estimation FSRS reste
un modèle statistique ; les limites pédagogiques, de sauvegarde et de performance
ci-dessus sont inchangées. Aucun appel IA/STT ou Sprint05B/06.

## État actuel — après fusion 05A, intégration 05B

PR#30 fusionnée en05758e6. Les sections anciennes de validation en attente sont
historiques. 05B réutilise le moteur et les 963 transitions indépendantes sans changer
les équations, paramètres, fingerprint ou politique mathématique. Room reste7.
La priorité RELEARNING/LEARNING/REVIEW et les plafonds30/5 sont une politique produit
distincte : [révision quotidienne](DAILY_REVIEW.md). Aucun intervalle n'est avancé.
Une projection dont le curseur n'appartient plus à l'historique courant ou dont la phase
est inconnue est reconstruite, sans modifier les événements. Ce contrôle évite un
cache invalide bloquant la reconstruction ; il ne change pas les formules FSRS.

## État courant06A

05B est fusionné PR#35/mainceaebf5 : les échéances sont désormais visibles via le parcours
quotidien. La politique de rappels06A ne change ni ces échéances UTC, ni les paramètres,
ni la sélection quotidienne. Aucun rappel réel, notification ou travail programmé.
[Préférences et moteur indépendant](REMINDER_POLICY.md).
