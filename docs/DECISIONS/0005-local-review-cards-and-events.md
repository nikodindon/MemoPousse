# ADR 0005 — cartes manuelles, étapes persistantes et événements locaux

Statut : accepté pour le pilote local supervisé, après examen du propriétaire (clôture 04A).

La capture originale reste immuable. Les cartes manuelles ont leurs propres UUID,
question/réponse et révision ; plusieurs cartes peuvent référencer une source locale
sans dépendre du backend. Room 4→5 ajoute seulement les tables pédagogiques.

Une session matérialise une seule fois ses étapes ordonnées, sans planificateur.
L'identité stable d'étape devient celle de l'événement d'autoévaluation : premier
choix gagne, transaction événement/étape et reprise après interruption. La réponse
ne devient visible qu'après une révélation explicite persistée. Une modification
optimiste exclut les anciennes étapes ouvertes et conserve les événements avec
instantanés du contenu évalué ; jamais de réattribution silencieuse d'une évaluation.

Supprimer une source supprime transactionnellement cartes/étapes/événements, même
lors d'un tombstone local avant acquittement réseau. Les cascades sont limitées à
ces dépendances ; supprimer une carte n'efface pas sa source ni son audio. L'outbox,
les consentements et les contrats réseau restent ceux des sprints précédents.

Statistiques déclaratives depuis l'historique uniquement ; ni FSRS, ni prochaine
date, ni génération de cartes, ni export/synchronisation pédagogique. Les UUID,
révisions, séquences et horodatages rendent possible une évolution versionnée.
Voir [REVIEW_CARDS](../REVIEW_CARDS.md) pour limites, SQL, conservation et tests.

Sauvegarde/export dédiés des cartes et événements, avec restauration vérifiée :
priorité avant usage intensif. Aucun mécanisme de sauvegarde pédagogique n'est
fourni par cette décision ; l'export existant ne contient que les captures.
