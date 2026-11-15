# Sécurité

Ne pas publier de notes personnelles, de jetons ou d'informations d'infrastructure
dans un ticket. Contacter le propriétaire via un canal privé convenu ; aucun canal
de signalement automatique n'est configuré à ce stade.

MemoPousse est une préversion non auditée. Voir [le modèle de sécurité](docs/SECURITY.md).
Un déploiement backend est mono-utilisateur et exige un secret explicite. Ne pas
exposer directement Uvicorn à Internet. Ne jamais transmettre de capture à un
fournisseur IA sans choix explicite de l'utilisateur.
