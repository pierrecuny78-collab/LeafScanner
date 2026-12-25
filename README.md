# LeafScanner

Scanner universel : tout scanner, tout identifier, tout classer — 14 thèmes dès l'entrée, documents PDF, QR et codes-barres hors ligne, guides d'identification prudents.

## Version 0.4.0 — scanner universel
- 14 thèmes dès l'entrée avec compteurs : Documents, Texte et OCR, QR et codes-barres, Plantes, Champignons, Oiseaux et animaux, Pierres et minéraux, Pièces et collection, Aliments et produits, Partitions et livres, Cartes/reçus/tickets, Tableau blanc et cours, Photos anciennes, Objets et recherche visuelle. Favoris, récents, aléatoire, historique, collections, catégories personnelles créables/renommables/supprimables sans perdre de scan, corbeille restaurable, statistiques.
- Capture photo, import multiple, partage entrant image et texte ; fiche complète (image entière jamais coupée, titre, sous-catégorie, étiquettes, note, lieu facultatif, état d'identification, collection).
- Guides d'identification hors ligne par thème : questions guidées, fiches de référence, pistes prudentes, avertissements champignons/plantes/aliments. Aucune identification IA inventée, aucune photo envoyée à un service.
- QR et codes-barres réels hors ligne (ZXing, Apache-2.0) : décodage depuis une image, génération de QR (dont Wi-Fi), clé EAN/ISBN vérifiée, carnet conservé avec notes et scores saisis.
- Documents : tout le 0.3.0 conservé, plus recadrage des bords, signature dessinée, tampon date sur copie, PDF partiel par plage de pages (division), fusion en ajoutant des pages, doublons de pages, corbeille de documents, filtres Restauration douce / Tableau blanc / Partition nette.
- Texte : transcription manuelle assistée (pas d'OCR automatique sans modèle fiable), extraction liens/e-mails/téléphones/dates/montants depuis le texte transcrit.
- Lieux d'enregistrement : chaque type de scan correspond à sa catégorie et s'enregistre directement dans la collection voulue (réglage par catégorie, destination par défaut, dossier externe du téléphone choisi via le sélecteur Android avec autorisation persistante et copie automatique, déplacement en lot, historique « Enregistré : » sur chaque fiche). Chaque code reconnu part dans sa catégorie (produit → Aliments, contact/événement → Cartes/reçus, Wi-Fi/lien → QR), corrigeable sans perte, paiement jamais exécuté.
- Export/import JSON v4 aller-retour sans doublons, anciens formats 0.3.0 relus, sélecteur sans filtre de type.

## Version 0.3.0
- PDF : portrait/paysage, page de garde (titre, catégorie, notes), numéros de page, qualité légère/normale/haute, tailles A3/Legal ajoutées.
- Pages : dupliquer, filtre pour toutes, pivoter toutes, inverser l'ordre ; filtres Gris doux/Fort contraste/Jauni.
- Catégories Banque/Assurance/Véhicule/Voyages/Impôts/Contrats ; note et rangement par document.
- Carnet de codes : recherche, filtres par type, favoris, réseau Wi-Fi reconnu.
- Fluidité : miniatures échantillonnées avec cache borné, listes paginées, mode calme. Toujours pas d'OCR ni de décodage caméra QR (honnête, aucun envoi serveur).

## Version 0.2.0
- Photographier des pages ou importer des images ; document en cours conservé entre les ouvertures.
- Ordre des pages (monter/descendre), rotation, filtres document (noir et blanc, contraste, clair) appliqués dans le PDF, note par page.
- PDF A4/Letter/A5 avec marges au choix, créé en arrière-plan avec décodage échantillonné, dans Téléchargements/LeafScanner.
- Bibliothèque de documents par catégories, favoris, recherche, ouverture et partage du PDF.
- Carnet de codes (QR, codes-barres, liens, Wi-Fi) avec type reconnu, copie et ouverture des liens.
- Export/import JSON, export des notes en texte, journal de crash, thème et couleur au choix.
- Limites honnêtes : pas d'OCR ni de décodage caméra QR intégrés dans cette version ; aucun envoi vers un serveur.

Installation : par-dessus l'ancienne version, sans désinstaller.
