# Exigences produit

## Itération 1

- Saisie française/anglaise jusqu'à 20 000 unités UTF-16 côté Android, texte non blanc.
- Sauvegarde locale indépendante du backend, préservation exacte des espaces et Unicode.
- Liste par date décroissante, recherche, détail, suppression explicitement confirmée.
- Export JSON via document choisi par l'utilisateur, aucun accès global au stockage.
- Brouillon conservé sur navigation/rotation et échec d'écriture. SavedStateHandle
  restaure un brouillon après recréation système, sans garantir un brouillon jamais
  enregistré après arrêt forcé. Une note enregistrée doit survivre à cet arrêt.
- API autonome avec validation, source immutable, idempotence et authentification.

## Validation attendue sur appareil

Saisir une note, vérifier le détail, forcer seulement l'arrêt de MemoPousse, relancer,
retrouver le contenu. Refaire sans connectivité (l'application n'a pas la permission
Internet). Vérifier recherche, rotation pendant la saisie, grand texte, clavier,
mode sombre, taille de police et export JSON. Ne pas changer les réglages globaux
via ADB. Voir PROGRESS pour les vérifications effectivement faites.

## Hors périmètre actuel

Configuration serveur dans Android, synchronisation, import, édition locale, audio,
extraction, quiz, répétition espacée, exploration et notifications. Aucun bouton
inactif ne laisse croire que ces fonctions sont disponibles.
