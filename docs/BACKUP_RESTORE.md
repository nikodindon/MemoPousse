# Sauvegarde et restauration locale — format v1

Sprint 04B-1, Android 0.6.0, Room **5 inchangé**. Aucun changement backend.
Paramètres → **Sauvegarde et restauration**. Cette archive portable complète
l'export historique des captures, dont le contrat reste inchangé.

## Parcours et confidentialité

« Préparer une sauvegarde » prend un instantané transactionnel, puis affiche les
nombres de découvertes, cartes, sessions, étapes et évaluations, la date, la taille
et l'empreinte du fichier. « Exporter ma sauvegarde » ouvre CreateDocument :
l'utilisateur choisit le fournisseur et l'emplacement. Aucune permission de
stockage global, chemin Downloads imposé, sauvegarde automatique ou connexion
réseau ajoutée. Une destination SAF cloud peut toutefois synchroniser le document
selon son propre fonctionnement : choisir un emplacement de confiance.

**Le fichier n'est pas chiffré. SHA-256 ne prouve ni l'authenticité ni la
confidentialité.** La réussite n'est affichée qu'après copie et fermeture réussies
du flux. Une erreur peut laisser un document externe incomplet ; la base source
reste intacte. L'archive temporaire reste privée dans le cache ; elle est retirée à
l'annulation/sortie, ou après 24 heures lors d'une nouvelle préparation. Le système
peut conserver des copies de cache ; aucune garantie d'effacement sécurisé.

« Restaurer une sauvegarde » ouvre OpenDocument. L'analyse ne modifie aucune table.
Elle affiche les totaux, versions de contenu évaluées distinctes (carte + révision),
objets nouveaux/identiques, conflits et sessions arrêtées.
Un dialogue demande une confirmation explicite. Un conflit interdit l'ensemble de
la restauration : aucune fusion approximative, suppression ou modification locale.
L'annulation ne change pas Room. Une rotation conserve le plan en ViewModel ; une
mort du processus impose de sélectionner/analyser de nouveau le fichier, sans
rejouer automatiquement une confirmation.

## Données incluses et exclues

- `captures` : UUID, texte original exact, langue et date de création, uniquement
  pour les captures non supprimées.
- `review_cards` : UUID, UUID source, question/réponse, révision, dates, origine MANUAL.
- `review_sessions` : UUID, création, état, fin.
- `review_steps` : UUID, session/carte, position, révision, révélation et état.
- `review_events` : UUID, carte/session, révision évaluée, date, séquence, niveau
  1–4, question/réponse historiques. Les anciennes formulations sont conservées.

Exclus par sérialisation en liste blanche : configuration serveur, URL et états
réseau, jetons/secrets/Keystore, outbox, tombstones, chemins privés, fichiers audio,
transcriptions STT séparées, résultats IA, travaux, logs et budgets de qualification.
Une capture issue de la voix retrouve son UUID et son texte, **pas son audio ni son
association à un brouillon absent**. La sauvegarde n'est pas une copie de la base.
Les textes saisis par l'utilisateur peuvent eux-mêmes contenir des informations
sensibles : aucune liste blanche ne retire les secrets écrits dans une note.

## Contrat et canonisation

Le document UTF-8 possède exactement :

```json
{
  "format": "memopousse-backup",
  "schema_version": 1,
  "application_schema_version": 5,
  "created_at": "2026-11-19T12:00:00Z",
  "payload": {
    "captures": [], "review_cards": [], "review_sessions": [],
    "review_steps": [], "review_events": []
  },
  "integrity": {"algorithm": "SHA-256", "payload_sha256": "..."}
}
```

`created_at` est un instant ISO-8601 à précision maximale milliseconde ; les dates
métier sont des entiers en millisecondes Unix, entre 0 et la fin de l'an 9999.
Les noms de champs métier sont snake_case, tels que définis dans BackupFormat.
Tous les champs sont obligatoires. Aucun champ inconnu n'est accepté.

Canonisation v1 : clés d'objets triées lexicographiquement, chaque tableau trié par
UUID canonique minuscule, nombres entiers décimaux, booléens JSON, aucun espace
inter-token ; guillemet/backslash échappés, contrôles U+0000–001F en `\u00xx`,
autres caractères Unicode UTF-8 littéraux sans normalisation. L'empreinte est le
SHA-256 de **ce payload canonique seul**, sans l'enveloppe ni sa propre empreinte.
La mise en forme et l'ordre d'entrée peuvent varier sans invalider cette empreinte.
La date de l'enveloppe n'est pas authentifiée par le hash. L'UI distingue cette
empreinte de celle du fichier complet affichée lors de l'export.

Le parseur refuse UTF-8 invalide, clés dupliquées, surrogates isolés, nombres
fractionnaires/exponentiels, coercitions de types, troncature et tokens surnuméraires.
Les liens, UUID, états, révisions, contenus historiques, séquences uniques, positions
et ordre des évaluations d'une session sont validés avant toute insertion.
Des évaluations d'une même révision doivent conserver le même question/réponse.
Les positions peuvent avoir des trous après suppression d'une carte.

## Fusion, transaction et vérification

La prévisualisation et l'application vérifient les collisions indépendamment.
L'application utilise `withTransaction` : captures → cartes → sessions → étapes →
événements. Clés étrangères actives, INSERT avec refus de collision ; aucun REPLACE,
aucune désactivation de contraintes. Toute erreur SQL ou vérification finale annule
l'ensemble. Le contenu inséré est relu et comparé à chaque objet attendu.

- UUID existant et contenu métier identique : conservé ; divergent : conflit global.
- Capture existante : texte, date et langue comparés ; état réseau, outbox et
  consentements laissés intacts. Une ligne masquée par suppression bloque l'import.
- Nouvelle capture : insertion directe **LOCAL_ONLY**, sans outbox ni planification
  réseau, même si un serveur est configuré. Une action ultérieure explicite d'envoi
  des découvertes existantes reste possible via les paramètres de synchronisation.
- Événements : UUID et instantanés immuables. Les nouveaux événements reçoivent des
  séquences globales locales après le maximum existant, dans l'ordre de l'archive.
  La comparaison d'identité ignore cette seule renumérotation : réimport idempotent.
  L'ordre par carte doit rester compatible ; l'ajout d'événements manquants n'est
  permis que si l'historique local est un préfixe de celui de l'archive. Un retour
  d'anciens événements derrière des événements plus récents est refusé.
- Nouvelle session ACTIVE : restaurée **STOPPED**, fin inconnue conservée à 0.
  Les étapes révélées/non évaluées restent telles quelles ; aucune note inventée.
  Une session ACTIVE identique déjà présente reste inchangée. Pas de reprise
  automatique d'une session d'un autre appareil.

Si une ancienne suppression n'est plus connue localement, une restauration volontaire
peut réintroduire ce contenu. L'archive excluant les tombstones réseau ne permet pas
de promettre une protection contre une suppression dont toute trace a disparu.
Les règles ordinaires de suppression des cartes et captures restent applicables.

## Limites et performances

Maximum 16 Mio de JSON, 10 000 captures, 10 000 cartes, 50 000 sessions, 50 000 étapes
et 50 000 événements ; toutes les limites s'appliquent simultanément. Une archive
peut dépasser 16 Mio avant ces plafonds si ses textes sont longs : refus complet,
sans export tronqué annoncé comme réussi. Profondeur JSON 8, 16 clés/objet,
2,5 millions de valeurs ; textes selon les limites capture/carte existantes.

La lecture Room est bornée et transactionnelle, terminée avant les écritures SAF.
Un agrégat SQL borne les octets de texte avant de matérialiser le snapshot et les
objets locaux concernés par les collisions. Plus de 16 Mio de texte concerné dans
la base cible provoque aussi un refus de capacité, même pour une petite archive.
Le contrôle final porte toujours sur la taille réelle du JSON, métadonnées comprises.
La sérialisation s'effectue sur IO ; pas de verrou Room pendant le sélecteur ou la
copie externe. Le parseur décode UTF-8 en flux mais conserve un arbre borné puis les
objets typés : **ce n'est pas un import à mémoire constante**. Le payload validé en
mémoire est celui confirmé, sans dépendre d'un document externe modifié ensuite.
Une restauration importante retient un verrou d'écriture transactionnel ; attendre
sa fin, sans lancer d'autres opérations. Aucune découpe partielle silencieuse.

Banc synthétique sur RMX3834 Android 15 (CPU/téléphone, pas de modèle IA) :

| Cartes | Évaluations | Octets | Export ms | Analyse ms | Import ms | PSS final Kio |
|---:|---:|---:|---:|---:|---:|---:|
| 0 | 0 | 460 | 42 | 10 | 50 | 88 436 |
| 10 | 0 | 2 699 | 28 | 23 | 50 | 90 108 |
| 1 000 | 0 | 228 239 | 853 | 598 | 649 | 133 447 |
| 10 000 | 0 | 2 298 239 | 6 590 | 4 250 | 3 868 | 119 606 |
| 1 | 20 000 | 11 649 574 | 31 195 | 19 336 | 15 146 | 113 365 |

PSS et mémoire Java sont des **échantillons en fin de cas, pas des pics** ; le GC
et les cas précédents influencent ces chiffres. Chaque cas vérifie l'égalité du
payload restauré. Textes courts synthétiques ; ces mesures ne garantissent pas les
mêmes délais pour de longues notes ou tous les appareils.

## Récupération sur un autre téléphone

1. Exporter et conserver le fichier dans un emplacement de confiance ; le protéger
   au niveau du support choisi puisqu'il n'est pas chiffré.
2. Installer une version supportant le format v1 ; ne pas effacer l'ancien téléphone
   avant d'avoir vérifié la restauration.
3. Ouvrir Paramètres → Sauvegarde et restauration, sélectionner le document.
4. Examiner le résumé, avertissements et conflits ; confirmer seulement ensuite.
5. Vérifier cartes, historiques, statistiques, puis démarrer une nouvelle révision.
6. Configurer un serveur séparément si souhaité. Aucun secret ou réseau n'est restauré.

Cette archive ne récupère ni médias ni traitements STT/IA. L'autoévaluation n'est pas
une mesure scientifique de mémorisation. Aucun FSRS, calendrier, génération IA ou
synchronisation pédagogique n'est ajouté. Voir ANDROID_VALIDATION pour les preuves
et les limites des tests physiques ; tests standards sans téléphone ni fournisseur.


## Qualification physique complémentaire — PR #27

Le 19 novembre 2026, `BackupSafTest` passe sur RMX3834 Android 15 avec le fournisseur
SAF local : export fermé et relu, payload vérifié, restauration de dix objets avec
historique, zéro ajout au réimport, annulations sans mutation, recréation d'Activity,
erreurs invalides/conflits refusés, quiz après restauration et réouverture Room.
Les neuf cas Room couvrent aussi le refus SQL d'un volume de texte excessif avant
hydratation. Les vues synthétiques clair/sombre à 130 % sont inspectées ; clavier,
retour et cibles 48 dp contrôlés. Aucun réglage global modifié.

Les corrections concernent le banc (durée des grants URI et parent UUID de fixture),
pas le format ni le code de restauration. Les données préexistantes sont comparées
par empreintes privées avant/après. Voir ANDROID_VALIDATION pour les incidents,
preuves et commandes. TalkBack complet et autres fournisseurs SAF non qualifiés.
La PR reste en brouillon pour examen, même après CI verte.

## Format v2 — cartes IA acceptées (04B-2)

Nouveaux exports : schema_version2, application_schema_version6. Le payload ajoute
`review_card_provenance`, liste explicite sans configuration réseau ni secret.
Cartes MANUAL : aucune provenance ; AI_ACCEPTED/AI_EDITED : exactement une provenance
cohérente, incluant identités/révisions/empreintes/modèle/prompt/citation/date/correction.
Les demandes, propositions non acceptées et décisions de rejet ne sont pas exportées.

La canonisation et le SHA-256 couvrent ce nouveau payload. Lecture v1/application5
maintenue avec son contrat historique exact, cartes manuelles uniquement. Aucune
conversion silencieuse de v1 ; une ancienne application peut refuser v2. Les imports
restent prévisualisés, transactionnels, idempotents et refusent les collisions de
contenu/provenance. Les nouvelles captures restent LOCAL_ONLY sans outbox. Aucune
configuration réseau/consentement restauré. CaptureExport historique inchangé.

Fichier non chiffré, SHA-256 sans preuve d'authenticité, audio/secrets exclus, autres
fournisseurs SAF et TalkBack complet non qualifiés. Les mesures historiques ci-dessus
concernent v1 ; ne pas les présenter comme des mesures du nouveau v2. Tests JVM et
bancs Room v2 préparés séparément ; résultats matériels dans ANDROID_VALIDATION.

Validation v2 acquise : tests JVM fixture v1 figée et réécriture conservant son hash,
Unicode/provenance v2, orphelins/doublons/correction incohérente refusés. Tests Room
v2 (rollback acceptation, restauration/provenance, réimport, quiz et v1) compilés dans
le banc mais non exécutés avant réautorisation ADB. Ne pas assimiler la validation
SAF v1 de #27 à une validation physique v2.

## Qualification v2 sur Android15 — complément PR #28

Les réserves de validation matérielle v2 ci-dessus sont désormais levées pour le
fournisseur SAF local et les fixtures testées. Huit tests Room de propositions,
plus les neuf tests de sauvegarde et les migrations historiques, réussissent.
Archivev1 figée importée deux fois ; v2 AI_ACCEPTED et AI_EDITED/restauration de provenance,
réimport zéro ajout, divergence refusée et rollback SQL de provenance sans mutation.
Propositions rejetées/en attente exclues, LOCAL_ONLY sans outbox ni configuration.

ProposalPhoneTest : véritable CreateDocument/OpenDocument, carte IA éditée acceptée,
quiz/historique, hash canonique du contenu restauré identique et import répété.
BackupSafTest opt-in rejoué : annulations, confirmation, rotation, invalidité, conflit,
quiz et réouverture sur bases synthétiques. Données personnelles comparées par empreintes
inchangées ; aucune base personnelle vidée ou utilisée comme cible de restauration.
Voir ANDROID_VALIDATION pour preuve et incidents du banc corrigés sans affaiblir les
assertions. JSON non chiffré, audio/secrets exclus, SHA-256 sans authenticité ; autres
fournisseurs SAF et TalkBack complet non qualifiés.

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

## Compatibilité du parcours quotidien 05B

Room7 et archivesv1/v2 inchangés. Les sessions quotidiennes utilisent les tables
existantes sans nouveau champ durable : la sélection est conservée par les étapes.
Comme auparavant, ACTIVE restaurée devient STOPPED ; aucune note n'est inventée.
Les projections ne sont pas exportées : les échéances historiques se reconstruisent
depuis les évaluations, sans déplacement à la date d'import. Le parcours physique05B
vérifie un exportv2/restauration isolée/réimport avec projections complètes identiques ;
la lecturev1, provenance et rebasage restent couverts par les tests Room.
