# ADR 0006 — propositions, décision humaine et provenance portable

Statut : implémenté pour examen, 20 novembre 2026.

Contexte : les cartes manuelles et l'extraction IA existent, mais une extraction ou
une citation exacte ne garantit pas une bonne carte pédagogique. Les archives v1
n'acceptent que MANUAL et ne doivent pas changer de sens.

Décision : une knowledge personnellement vérifiée et courante peut faire l'objet
d'un consentement distinct à une demande durable cards-1. Réutiliser transport,
supervision et slot IA, avec tables/quotas de cartes séparés. Publication serveur
révisionnée/fencée ; la proposition reste distincte d'une ReviewCard. Acceptation
individuelle crée carte+provenance+decision en une transaction Room, UUID stable.
La correction humaine est persistante et ne peut être écrasée par le réseau.

Room5→6 et SQLite5→6 ajoutent les structures sans réécrire l'existant. Archivev2
porte seulement les cartes acceptées et la provenance minimale ; lecturev1 conservée.
Pas de synchronisation pédagogique ou de données opérationnelles dans une archive.

Conséquences : contrôle humain et récupération hors ligne, provenance plus détaillée,
mais contrôle HTTP/transaction Room non atomiques ensemble. Une source modifiée juste
après un contrôle distant peut laisser accepter l'instantané ; il reste traçable,
aucune correction locale n'est écrasée. Les décisions rejetées ne sont pas portables.
Qualification réelle séparée, aucun budget de génération déduit du développement.
Voir AI_CARD_PROPOSALS pour limites et protocole proposé.

Validation complémentaire du 20 novembre2026 : migrations, décision humaine et
portabilité éprouvées sur Android15 avec fournisseurs simulés, données préservées.
Cela ne modifie pas la décision ni ne qualifie Qwen réel. PR #28 reste en brouillon.
