# Android UX

Une palette végétale douce, Material 3, mode sombre système, textes français et
anglais. L'accueil présente la capture et les dix dernières découvertes. Mémoire
permet la recherche dans toutes les notes. Un détail montre le texte original
complet et sa date ; la suppression demande confirmation. Les paramètres expliquent
la confidentialité et proposent un export via Storage Access Framework.

Le bouton sauvegarder est désactivé pendant l'écriture, pour une note blanche ou
trop longue. La navigation arrière conserve le brouillon et est bloquée pendant
l'écriture. Aucun micro ou compteur de révisions factice. La session de quiz deviendra
la seconde action dominante quand elle fonctionnera réellement.

Restent à approfondir : audit complet de contraste/TalkBack, police agrandie,
petits écrans et rotation. Le clavier et les thèmes clair/sombre du formulaire
serveur ont été inspectés sur Android 15 ; les parcours SAF/capture de 01A ont
leur validation séparée dans ANDROID_VALIDATION. Les zones interactives utilisent les composants Material ; ne pas revendiquer
un audit d'accessibilité déjà réalisé. Éviter les animations lourdes ou culpabilisantes.

Sprint 01B : Paramètres inclut Serveur personnel (origine HTTPS, jeton masqué, test,
activation, accord séparé pour les anciennes notes, lancement manuel et oubli).
Le texte explicite le sens téléphone → serveur et l’absence de téléchargement.
Mémoire ajoute un seul indicateur discret par découverte. Les échecs de transfert
restent dans les paramètres sans avalanche de notifications ; le dernier test de
connexion est distinct d’un envoi confirmé. Le formulaire est désormais piloté visuellement
sur Android 15 réel, avec backend isolé : voir la clôture UX dans ANDROID_VALIDATION.
Les libellés des cases sont cliquables (cibles de 48 dp), le résultat vient dans la
zone visible et possède une région d’annonce polie. Suivant/Terminé et les marges
clavier sont contrôlés ; la barre d’onglets s’efface temporairement pendant la saisie. Aucun audit TalkBack complet revendiqué.
