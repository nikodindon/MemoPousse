# ADR 0002 — synchronisation unidirectionnelle et suppression durable

Acceptée pour Sprint 01B. Android crée les UUID et conserve les originaux. Pas de
lecture/import automatique ni de fusion des corrections distantes.

Room v2 ajoute une outbox (une opération courante par capture), la destination,
l’état et la suppression logique. Capture et CREATE sont dans la même transaction.
Une suppression remplace CREATE par DELETE avec un nouvel identifiant d’opération :
un accusé tardif du CREATE ne peut acquitter le DELETE. Le texte est conservé dans
la ligne masquée jusqu’à confirmation du tombstone, sans duplication dans l’outbox.
Même une création apparemment jamais envoyée produit un tombstone si elle était
inscrite pour synchronisation : cela couvre les réponses perdues et les courses.

Chaque opération garde son origine HTTPS normalisée. Changer de serveur ne redirige
pas ces données ; les travaux attendent leur destination d’origine. Les captures
antérieures restent LOCAL_ONLY jusqu’à inscription explicite par l’utilisateur.
Désactiver bloque les nouveaux appels ; un appel déjà engagé peut se terminer.

SQLite serveur v2 conserve des tombstones sans texte ni jeton. BEGIN IMMEDIATE
sérialise création, modification et suppression. POST sync/tombstones exige une
révision connue ; une version distante modifiée produit 409, jamais un écrasement.
Une création tardive tombstonée reçoit 410. Les tombstones ne sont pas purgés.

WorkManager 2.10.5 : contrainte réseau, file unique, backoff exponentiel et rattrapage
périodique (15 min minimum, horaire non garanti). Un mutex sérialise les workers.
Les échéances de retry restent en Room ; AUTH_REQUIRED, CONFLICT et ERROR attendent
une action. L’état SYNCED exige une réponse validée (UUID, source, langue, révision).

Jeton chiffré AES-GCM par Android Keystore avec origine en données authentifiées.
TLS système, aucune redirection, corps de réponse borné, délais explicites. Exception
HTTP uniquement en debug vers 127.0.0.1 pour ADB reverse. Pas de changement Tailscale.

La revue de concurrence ajoute deux barrières testées : un échec n’est appliqué
que si l’epoch de configuration est encore actif, et une relance manuelle renouvelle
l’identité locale de l’opération. Le UUID de capture et la révision sur le fil
restent stables. Les réponses d’anciens jetons ou d’anciennes tentatives ne peuvent
rebloquer une file réparée ; aucun ancien acquittement ne supprime un travail neuf.


Clôture UX 01B : aucun changement du protocole ni des migrations. Le retour du
test `/ready` reste distinct d’un acquittement d’envoi ; un test seul ne promet
aucune reprise automatique. Le consentement aux anciennes notes reste décoché
par défaut, avec cible accessible incluant le libellé. Voir ANDROID_VALIDATION.
