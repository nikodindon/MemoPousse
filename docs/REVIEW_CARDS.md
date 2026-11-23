# Cartes et révisions locales — Sprint 04A

Les cartes sont manuelles et indépendantes des captures. Elles ne sont ni générées,
ni corrigées par une IA et ne nécessitent aucun réseau. L'autoévaluation ne prouve
pas une mémorisation réelle. Aucun planificateur, FSRS, notification ou prochaine
date de révision n'est actif.

## Utilisation

Depuis le détail d'une découverte, choisir **Créer une carte de révision**, saisir
question et réponse puis Enregistrer. Le texte source est sélectionnable en lecture
seule. Une même découverte peut avoir plusieurs cartes ; aucune ancienne capture
ne produit de carte automatiquement.

**Réviser** est accessible depuis Accueil ; **Mes cartes** depuis Mémoire. La liste
permet recherche, ouverture, modification, suppression confirmée et consultation de
la source et de l'historique. **Progression** affiche les compteurs et permet de
démarrer une révision des cartes difficiles. Une session en cours se reprend
explicitement ; les boutons de nouvelle session sont alors remplacés par Reprendre. Une création peut aussi commencer depuis cette liste
en choisissant une découverte. La sélection affiche au plus 30 sources à la fois ;
affiner la recherche ou ouvrir le détail d'une découverte pour les autres.

La liste et l'historique chargent 50 lignes, puis **Afficher davantage**. Pour
l'historique, une ligne supplémentaire est lue mais pas affichée : le bouton
n'apparaît que si cette ligne existe, y compris aux frontières exactes de page. Les requêtes
Room filtrent les cartes et agrègent les événements ; chaque ligne ne recharge pas
les captures ou tout l'historique. La recherche porte sur question et réponse, avec
`instr` SQL paramétré, sans interpréter `%` ou `_` comme jokers. La comparaison sans
casse est celle de SQLite `lower` : les caractères Unicode sont conservés, mais ce
n'est pas une collation linguistique complète ni une recherche sans accents.

## Quiz et reprise

Une session sélectionne toutes les cartes courantes, ou celles dont la dernière
évaluation du contenu actuel est À revoir/Difficile. Ordre déterministe : date de
création puis UUID. Pas de tirage répété ni d'algorithme de répétition espacée.
Une seule session active est reprise à la fois. Créer une carte pendant une session
ne l'ajoute pas rétroactivement.

La question est présentée seule ; l'utilisateur révèle explicitement la réponse
avant de choisir À revoir, Difficile, Correct ou Facile. La carte suivante repart
réponse masquée. L'état de révélation est durable. Quitter conserve les évaluations
et étapes restantes ; reprendre ne rejoue aucune écriture. Terminer explicitement
abandonne les étapes non évaluées, sans leur inventer de résultats. Une session
complète affiche les quatre compteurs. Une session vide ne crée aucun événement.

## Room 5 et transactions

- `review_cards` : UUID propre, capture source, question (1–2 000 caractères non
  blancs), réponse (1–10 000), dates, révision positive, origine `MANUAL`.
  Cette origine prépare une extension, sans accepter de propositions IA en 04A.
- `review_sessions` : UUID, création, état ACTIVE/COMPLETE/STOPPED, date de fin.
- `review_steps` : UUID, session, position, carte, révision attendue, révélation,
  PENDING/GRADED/SKIPPED. Index uniques session/position et session/carte.
- `review_events` : UUID de l'étape, carte/session, révision du contenu évalué,
  horodatage local, séquence d'insertion locale, niveau, copie question/réponse.
  Les copies rendent les anciennes évaluations intelligibles après une édition.

Création avec UUID conservé par SavedStateHandle : une répétition identique renvoie
la même carte ; une collision de contenu est rejetée. La validation et le contrôle
source existante/non supprimée précèdent l'insertion dans une transaction.
Les blancs périphériques et l'Unicode ne sont pas réécrits.

Édition optimiste par révision attendue : une écriture tardive est refusée, le
brouillon reste disponible. Une modification effective incrémente la révision,
conserve les événements et exclut les étapes encore ouvertes de l'ancien contenu.
Une évaluation déjà enregistrée n'est jamais réécrite. Aucun événement de l'ancien
contenu n'est attribué au nouveau ; il reste affiché avec sa révision et son texte.

Révéler/évaluer vérifie la session active et l'étape courante, la source, la révision
et la révélation explicite. L'UUID de l'étape sert de clé d'idempotence : le premier
choix écrit gagne. Événement + acquittement de l'étape + fin éventuelle de session
sont atomiques. Un échec SQL annule tout. La séquence ordonne les événements même
si deux horodatages sont identiques ou si l'horloge recule. Les dates restent celles
déclarées par le téléphone, pas une horloge serveur certifiée.

## Suppressions

La confirmation de suppression d'une découverte annonce la suppression des cartes
liées et de leur historique. CaptureDao retire les cartes dans sa transaction de
suppression logique, avant toute attente réseau. Une suppression physique cascade
également par clés étrangères. L'outbox et le tombstone existants restent inchangés.
Aucun accusé tardif ne peut recréer une carte : il n'existe aucun téléchargement,
export ou synchronisation de cartes en 04A.

Supprimer une carte efface ses événements et étapes par cascade, mais conserve sa
capture et les autres cartes. Supprimer une source purge toutes ses cartes ; les
sessions restantes conservent seulement leurs métadonnées, sans texte de la source.
Les résumés dérivés changent donc après suppression explicite ; aucune note historique
n'est recalculée. Une source supprimée n'est pas accessible indirectement par une
carte ou un instantané d'événement ; un brouillon orphelin est également retiré du
SavedStateHandle après observation de sa suppression. Les pages SQLite/WAL/sauvegardes ne garantissent
pas un effacement forensique.

## Statistiques et limites pédagogiques

Calcul SQL depuis les événements : total de cartes, jamais révisées, nombre de
révisions, révisions du jour local, cartes difficiles et positives. « Difficile »
signifie dernière autoévaluation 1/2 sur la révision actuelle ; « positive » signifie
3/4. Une édition retire la carte des deux indicateurs jusqu'à une nouvelle évaluation.
L'historique reste consultable et identifié comme portant sur l'ancien contenu.
La frontière du jour est actualisée au premier plan ; changement d'heure/fuseau peut
changer le compteur quotidien. Aucun score scientifique de mémoire n'est déduit.

Les UUID, dates, révisions, séquences et niveaux préparent un futur calcul FSRS.
Celui-ci devra être versionné, sans réécrire les événements ni prétendre qu'une
ancienne évaluation portait sur une nouvelle question. Sauvegarde multi-appareils,
génération de propositions, archives et planification sont reportées.

## Migration et confidentialité

Migration Room **4→5 additive** : quatre tables/index, aucune ancienne colonne
modifiée, aucun remplissage automatique. Migration complète 1→5 enregistrée dans
MemoPousseApplication. Schéma exporté `5.json` versionné. Pas de migration destructive.
Serveur : SQLite reste v5, API/protocole inchangés. URL/jeton ne sont pas déplacés.
Les tests reconstruisent les anciens schémas exportés, les peuplent et comparent
chaque colonne après ouverture par Room.

Les cartes et événements restent dans la base privée Android, sauvegarde système
désactivée. L'export JSON existant conserve ses seuls champs de captures ; il
n'exporte ni cartes ni événements. L'effacement de données de l'app ou une perte de
téléphone perdrait cet historique : le format pédagogique 04B-1 permet désormais une sauvegarde explicite, décrite dans BACKUP_RESTORE.md.
Aucun log de question/réponse, audio, texte privé ou clé. Aucun modèle IA/STT appelé.
Les quatre audios 03C et les budgets 03B 24/24, 03C 8/20 sont préservés.


**04B-1 : sauvegarde dédiée disponible** via Paramètres, sans changement du schéma
Room v5. Cartes, étapes, sessions et événements sont restaurés transactionnellement,
avec collisions refusées et UUID conservés. L'export historique des captures reste
inchangé. Voir [BACKUP_RESTORE](BACKUP_RESTORE.md) ; aucun audio ni secret inclus.

## Validation

Voir [ANDROID_VALIDATION](ANDROID_VALIDATION.md) et [PROGRESS](PROGRESS.md) pour les
exécutions observées, appareils et résultats. Les nouveaux tests Room couvrent
migrations, rollback, idempotence, modifications concurrentes, tombstones, recherche,
statistiques et réouverture. `ReviewPhoneTest` est un parcours opt-in en phases
prepare/exercise/resume, séparées par un vrai arrêt du processus. Il refuse un serveur
actif ou des cartes préexistantes, enregistre un UUID synthétique privé, compare les
empreintes des anciennes données et ne nettoie que sa fixture. Les tests ordinaires
ne nécessitent ni modèle, ni service personnel. Une CI verte ne remplace pas les
essais sur le téléphone physique.

Banc reproductible (appareil explicitement désigné, déverrouillé) :

```bash
python scripts/test-review-adb.py SERIAL --migration-from-v4
# Pour une installation déjà en Room 5, omettre --migration-from-v4.
# Une erreur conserve le registre ; après inspection, nettoyage limité à ce registre :
python scripts/test-review-adb.py SERIAL --cleanup
```

Le mode de preuve v4 est utilisable une seule fois avant migration ; ne pas réécrire
sa référence. La preuve des tables et fichiers privés est calculée sur le téléphone,
sans exporter leurs contenus. Les variantes visuelles opt-in utilisent uniquement les
cartes de la fixture et peuvent augmenter la densité de police dans la composition
de test, sans changer le réglage global Android.

## Cartes issues de propositions IA — 04B-2

Origines MANUAL, AI_ACCEPTED et AI_EDITED. Chaque carte IA a une provenance persistante,
consultable dans son détail. Accepter/modifier est une décision humaine individuelle ;
une proposition seule reste exclue des quiz. Une édition ultérieure marque AI_EDITED,
sans modifier les anciens événements. Les quiz et statistiques restent locaux.
La suppression de la source retire transactionnellement cartes et provenance.
Sauvegarde v2 pour cartes IA acceptées, lecture des anciennes v1 maintenue.
[Garanties et limites](AI_CARD_PROPOSALS.md). Aucune preuve scientifique de mémorisation,
FSRS ou vérification factuelle automatique.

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

[Référence, licence, équations, politique, tests et limites](FSRS_SCHEDULER.md).

## État actuel — parcours quotidien 05B

05A est fusionné. Le nouvel accès Accueil → Mes révisions sépare les cartes échues
et nouvelles ; les modes Toutes/Difficiles sont conservés dans Révision libre.
Une session existante est reprise ; sa sélection et sa révélation sont persistantes.
Les événements, statistiques, révisions et provenance restent canoniques.
Voir [règles, compteurs et limites](DAILY_REVIEW.md). Aucun quota quotidien global,
notification ou garantie de mémorisation n'est ajouté.
