# Contribuer

Lire `AGENTS.md` et `docs/ARCHITECTURE.md`. Proposer de petites tranches testables.
Préserver les sources, l'utilisation hors ligne et l'absence de télémétrie.

Installer `./backend[dev]` dans un environnement virtuel ; exécuter pytest et Ruff.
Android : Java 17, SDK 36, puis tests JVM, lint et assembleDebug. Les tests Room
s'exécutent sur émulateur ou téléphone autorisé. Les tests habituels n'ont besoin
ni d'un LLM, ni d'un GPU, ni d'une clé cloud.

Documenter les comportements livrés et les vérifications réellement exécutées.
Les traductions utilisent les ressources Android, avec français par défaut.
Ne committer aucune donnée personnelle ou configuration locale.

Code sous Apache-2.0. Aucun accord de publication publique du dépôt n'est implicite.
