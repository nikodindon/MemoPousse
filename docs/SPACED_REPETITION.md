# Répétition espacée — décision différée

Aucun quiz ni planificateur n'est disponible à l'itération 1. Aucun algorithme
maison n'est présenté comme FSRS. Le choix d'une implémentation FSRS Kotlin maintenue,
testable et compatible Apache-2.0 reste une décision à instruire avant le sprint 05.

Rechercher l'implémentation amont et sa licence, vérifier versions, maintenance,
vecteurs de référence et reproductibilité. Documenter les équations/version retenues.
Si cette évaluation ne trouve pas de solution fiable, démarrer par un planificateur
simple explicitement nommé et testé : échec rapproché, succès avec intervalle croissant,
état/version persistés et migration prévue. Aucun prétendu clone FSRS.

L'appareil calcule les prochaines dates hors ligne ; ReviewEvent est append-only.
Un rating utilisateur/évaluation corrigée appartient à l'événement, pas au LLM.
Le LLM peut expliquer/varier les questions mais ne fixe jamais les intervalles.
Suspendre une carte exclut ses révisions. UTC pour le stockage, heure locale pour
l'affichage. Tester oubli, réussite, retards longs, changements d'heure, cartes
suspendues et reprise après interruption avant livraison de cette fonctionnalité.
