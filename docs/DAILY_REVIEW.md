# Révisions quotidiennes — Sprint 05B

## Parcours local

Accueil → **Mes révisions** affiche le calendrier local. **Mes cartes** reste accessible
sans calendrier prêt, avec création, recherche, édition, source, provenance et historique.
**Révision libre** possède son entrée distincte ; les anciennes actions toutes les cartes
et cartes difficiles restent aussi disponibles dans la liste. Aucune connexion, IA,
notification, alarme ou optimisation personnalisée n'est nécessaire ou ajoutée.

- **Réviser maintenant** : jusqu'à30 cartes échues. Priorité RELEARNING puis LEARNING
  puis REVIEW ; à phase égale, échéance la plus ancienne, puis UUID croissant.
- **Découvrir de nouvelles cartes** : jusqu'à5 cartes NEW, création puis UUID croissant,
  indépendamment de l'origine manuelle/IA acceptée. **Limite par session, pas par jour**.
- Une session ACTIVE remplace ces deux actions par **Reprendre**. Son contenu reste
  inchangé, même s'il s'agissait d'une révision libre avec cartes futures. Aucune
  reclassification rétroactive et aucune seconde session active.
- Question masquée, révélation explicite, quatre autoévaluations, question suivante
  masquée puis résumé. Pause/Retour n'inventent pas de note. Les états de révélation
  et les événements survivent à la recréation d'Activity et à la réouverture Room.
- Une occurrence par carte dans une session. Un pas court devenu échu se reprend dans
  une autre session, jamais par ajout automatique à la session courante.

Ces choix sont la politique produit **memopousse-daily-1**, distincte des équations
FSRS-6 et de la politique d'apprentissage de05A. Les dates ne sont jamais avancées ou
étalées pour gérer une charge. Une bibliothèque avec80 cartes échues peut en proposer30 ;
les50 autres conservent exactement leur échéance. Révision libre =choix volontaire,
possible avant échéance, dont les évaluations mettent normalement à jour FSRS.

## Signification des nombres

Le snapshot cohérent provient exclusivement de Room :

- À revoir maintenant : projection actuelle READY, phase non NEW, due<=instant de référence.
- Dont en retard : parmi les précédentes, due<début du jour civil local.
- Nouvelles : phase NEW, donc aucune évaluation de la révision actuelle.
- Apprentissage/réapprentissage : états LEARNING/RELEARNING, toutes échéances confondues.
- À venir : phase non NEW, due>instant de référence.

Ne pas additionner ces nombres comme des catégories disjointes : retard est inclus
dans due, et les phases peuvent être dues ou futures. Une ancienne révision évaluée
ne retire pas NEW au nouveau contenu. Propositions IA non acceptées hors du jeu.

Les quatre regroupements futurs sont aujourd'hui, demain, les jours2 à6 et plus tard
(à partir du début du jour7). Chaque ligne donne le nombre exact et la première
échéance du groupe, sans énumérer toute la bibliothèque. Aucun groupe vide affiché.
Pas de carte future dans une nouvelle sélection due, y compris à une milliseconde près.

## Room, API et transactions

Room reste **v7** : aucune nouvelle donnée durable ni migration, schéma exporté inchangé.
Les sessions/étapes existantes suffisent : leur ensemble initial fixe la sélection.
Le mode de sélection n'est pas un nouveau champ persistant ; la reprise utilise les
étapes stockées et un libellé générique, pas une nouvelle interprétation des échéances.

`ReviewRepository.startDueReview(at=now(),maxCards<=30)` et `startNewCards(maxCards<=5)`
sont distinctes de `start(difficultOnly)` historique. Elles renvoient l'identifiant de
la session créée/reprise, ou null si aucune carte n'est sélectionnable. Aucun enregistrement
vide créé ; ce résultat normal n'est pas un échec. Les limites sont validées.

Dans la même transaction : session ACTIVE éventuelle, vérification canonique de toutes
les projections visibles, sélection jointe bornée, session et étapes. L'identité/révision
sont les seuls champs des candidats ; les réponses ne sont lues qu'au quiz. Aucun appel
à candidates(false) ni filtrage en mémoire de la bibliothèque entière. Deux demandes
concurrentes trouvent la même session ACTIVE. Une réponse perdue se reprend par son UUID.
Les contraintes uniques session/carte et session/position restent actives.

Éligibilité : capture vivante, carte actuelle, statut READY, révision et empreinte
FSRS actuelles, dernier événement courant identique, phase connue. Le dernier événement
est lu par l'index(cardId,cardRevision,sequence) ; les jointures ne chargent pas l'historique.
Les compteurs/groupes sont agrégés SQL. `DailyDao` observe captures/cartes/projections/
événements avec une [RawQuery à tables observées explicites](https://developer.android.com/reference/androidx/room/RawQuery)
constante SELECT1, sans lecture de texte privé pour émettre un signal d'invalidation.

Grade, projection, acquittement d'étape et fin de session conservent la transaction de05A.
Premier grade canonique et rollback inchangés. Édition effective =nouvelle révision NEW,
étapes anciennes ignorées ; suppression source/carte supprime les dépendances en cascade.
Aucun événement réattribué ou fabriqué, aucune carte ajoutée rétroactivement.

## Calendrier en reconstruction

`DailyViewModel` combine les invalidations Room et le service partagé de reconstruction.
L'initialisation ne montre aucun zéro définitif. Tant que le compteur SQL pending>0,
les nombres finaux et les nouveaux départs quotidiens sont masqués, même si le service
possède localement le statut READY. Une sélection revérifie pending en transaction :
aucun départ partiel sur la seule foi d'un compteur précédemment affiché.

États : INITIALIZING, REBUILDING, READY, RECOVERABLE_ERROR. Les fonctions indépendantes
(restauration, cartes, révision libre, reprise d'une session existante) restent accessibles.
Le bouton Réessayer relance la reconstruction sur IO ; aucun état incomplet n'est une date.
Une erreur de lecture ou d'horloge invalide retire le snapshot affiché. Aucun contenu
privé n'est journalisé dans les erreurs.

Correctif ciblé de cache découvert lors de l'audit : un curseur ne nommant plus un vrai
préfixe d'événements, ou une phase inconnue, ne doit pas être réutilisé en boucle. Le
reconstructeur repart de l'historique immuable pour cette projection. Tests dédiés,
aucune modification des formules, des21 paramètres ou des dates brutes. Les API de
lecture05A excluent aussi les phases inconnues.

## Temps, premier plan et cycle de vie

Instants et échéances stockés en UTC, inchangés. `ReviewWindow` calcule les débuts de
jours avec ZoneId/LocalDate.atStartOfDay, pas en ajoutant86400000ms. Les jours de23/25h,
minuit et les mêmes instants dans différents fuseaux sont testés. Le fuseau ne modifie
que la présentation et le sous-ensemble en retard, jamais la mémoire FSRS.

Les données sont réévaluées sur mutation Room, retour au premier plan, changement
Android d'heure/date/fuseau et franchissement de prochaine échéance/minuit. Un plafond
de30s permet aussi de remarquer une horloge changée hors notification. Le délai tient
compte de la durée des lectures SQL ; si une frontière a été franchie pendant la lecture,
un nouveau snapshot est demandé immédiatement. Aucun calcul à chaque recomposition. Pendant un backfill, les notifications sont
regroupées avec un délai minimal de500ms entre snapshots ; elles restent conflates
et le snapshot final revérifie toujours pending. Hors reconstruction, aucun délai
additionnel n'est appliqué aux grades. Le calendrier partiel reste masqué.

Les observations sont actives seulement avec l'écran STARTED, via collectAsStateWithLifecycle ;
cache UI réinitialisé sans abonnés, timers annulés. Pas de service permanent, WorkManager
pédagogique ou réveil. L'action utilise l'heure injectée du repository au clic, pas la
vieille date d'un compteur. Un recul de l'horloge conserve les dates historiques et la
politique monotone de05A ; le détail signale une dernière révision postérieure à maintenant.

## Détail et accessibilité

Une carte NEW affiche « Pas encore révisée pour ce contenu ». Sinon : phase, dernière
autoévaluation courante, échéance locale et retard éventuel. Source/provenance et ancien
historique restent consultables. Une projection absente/obsolète est signalée, sans date
fictive ; un état reçu pour une autre carte/révision n'est pas affiché.

FR/EN, Material3, valeurs alignées à droite et annonce accessible complète par compteur,
états textuels et boutons>=48dp. Clair/sombre et130% sont testés uniquement dans la fenêtre
du banc, sans modifier les réglages globaux. Inspection visuelle et navigation Tab à
consigner dans ANDROID_VALIDATION. Contrôles d'arbre d'accessibilité ne constituent pas
un audit TalkBack vocal complet ; cette limite reste explicite.

## Sauvegardes et confidentialité

V1/v2 inchangées. Pas de projection dérivée exportée. Les nouvelles sessions respectent
le contrat existant, ACTIVE importée devient STOPPED, les événements réellement acquis
restent la seule source. Après import, backfill avant calendrier complet et mêmes dates
historiques, indépendantes du jour de restauration ; réimport sans doublon/décalage.
Aucune outbox, synchronisation pédagogique, URL fournisseur ou consentement IA créé.
JSON non chiffré, audio/secrets exclus. H2/quatre voix et registres ne sont pas des fixtures.

## Validation et performances

99 tests JVM réussis, dont4 tests de calendrier/limites et les963 transitions FSRS
indépendantes conservées. La suite physique05B compte118 tests :105 actifs réussis,
13 opt-in ignorés,0échec dans la première passe (44,259s). Les19 DailySelectionTest
couvrent limites/priorités, futur exclu, concurrence/reprise, invalidation/révisions,
horloge/fuseau, restaurationv1/v2 et rebasage. Les qualifications finales après
optimisation sont consignées dans ANDROID_VALIDATION.
Banc05B distinct de05A :100/1000/10000 cartes,20%NEW,60%échues,20%futures, curseurs cohérents
et mémoires synthétiques pour le test des requêtes (pas une nouvelle qualification des
équations). Le parcours de restauration UI emploie séparément de vraies transitions FSRS.

Mesures : première visibilité des compteurs dans le composable, snapshot, sélection SQL
IDs/révisions, création atomique de session/étapes, grade et rafraîchissement visible,
reconstruction avec écran observé et réponse UI pendant le travail. Heap/PSS échantillonnés,
pas des pics. Les lectures05A counts+upcoming sont chronométrées sur le même corpus pour
information, avec sorties différentes (upcoming n'est pas une liste due). Aucun objectif
arbitraire, benchmark sur données personnelles ou modèle IA. Le banc historique05A reste intact.

FSRS est une estimation statistique : ni l'autoévaluation ni une date ne prouvent le
souvenir réel. Pas d'optimisation personnalisée, notifications, vacances ou Sprint06.

### Captures synthétiques Android15

Aucun écran personnel : [clair130%](images/daily-05b/light-130.png),
[sombre130%](images/daily-05b/dark-130.png),
[largeur280dp](images/daily-05b/narrow-ready.png),
[quiz](images/daily-05b/quiz.png), [détail](images/daily-05b/detail.png),
[reconstruction](images/daily-05b/loading.png), [erreur récupérable](images/daily-05b/error.png).
Les tailles et thèmes sont limités à la fenêtre du banc ; aucun réglage global modifié.

### Mesures Android15 du 23 novembre2026

Une passe par taille, debug sur RMX3834, horloge/fuseau injectés. Temps en ms :

| Mesure |100 cartes|1000 cartes|10000 cartes|
|---|---:|---:|---:|
|Premiers compteurs visibles|1950|1278|1293|
|Snapshot SQL cohérent|8|19|166|
|Sélection échues SQL (max30)|4|7|117|
|Session échue + étapes|24|29|220|
|Sélection NEW SQL (max5)|4|5|25|
|Session NEW + étapes|17|17|112|
|Grade transactionnel|19|13|29|
|Grade → compteur visible|319|270|428|
|Reconstruction avec tableau observé|658|2641|42825|
|Action UI pendant reconstruction|405|247|315|
|Anciennes requêtes counts+upcoming50|27|31|358|

Heap échantillonné :16,85/22,31/30,10Mio ; PSS :136,12/143,84/154,56Mio.
Ce ne sont pas des pics ni une estimation de la mémoire privée de la bibliothèque.
Les lectures/sélections restent SQL et bornées ; le premier affichage inclut le lancement
Activity, le rendu et la détection par l'arbre d'accessibilité. La latence grade inclut
le commit ; le compteur est placé dans la zone visible avant le chronométrage.

Première passe complète avant regroupement : reconstruction10000=75022ms. Après
regroupement des invalidations pendant pending>0 :42825ms. La mesure initiale grade
incluait un défilement et ne constitue donc pas une comparaison de rendu valide ;
le banc corrigé place d'abord le compteur à l'écran. Les journaux sont conservés.
Une tentative antérieure avait échoué sans métriques validées : DELETE SQL du cache
hors transaction Room ne déclenchait pas l'observation attendue ; corrigé dans le banc,
assertions conservées. Une commande intermédiaire visait le mauvais package sans
lancer de test ; elle n'est pas une passe réussie. Le premier lancement des tests Room
avait aussi révélé un retour JUnit non-Unit ; correction du banc uniquement.

Référence historique05A : reconstruction10000=38095ms, requêtes counts+upcoming≈446ms.
Les corpus/conditions et résultats ne sont pas identiques : aucun gain statistique ou
équivalence de charge n'est revendiqué. Ici, les anciennes requêtes lues sur le même
corpus prennent358ms, mais upcoming renvoie50 objets alors que le snapshot quotidien
produit des agrégats et4 groupes. La reconstruction avec écran reste coûteuse à10000.
Le banc05A et ses journaux n'ont pas été rejoués/modifiés.


## Clôture05B et préparation06A — 23 novembre2026

05B est fusionné par PR#35 en `ceaebf52c302ccf9143939971e47147084a93d07`.
Les mentions antérieures de brouillon/non-autorisation06 sont historiques.
Le Sprint06A explicitement autorisé ajoute seulement les préférences hors sauvegarde
et un lecteur du snapshot canonique pour le moteur de rappels ; il ne modifie aucune
sélection, étape, équation FSRS ou échéance. La fin d'une reconstruction ne déclenche
aucun rappel. [Contrat et validation06A](REMINDER_POLICY.md).
