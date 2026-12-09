# Configuration des cours et fabrication Mac

Le fournisseur de cours intégré nécessite la configuration publique de son client OAuth.
Le projet amont exclut `oauth/impl/config.json` de Git et contrôle son empreinte dans
`name.abuchen.portfolio/pom.xml`. Une compilation de développement peut réussir sans
ce fichier, mais la connexion au fournisseur échouera alors.

Avant de compiler une livraison, préparer cette ressource depuis une application
officielle Mac installée :

```sh
python3 private-equity-product/prepare-oauth.py \
  --from-app /Applications/PortfolioPerformance.app

# JDK 21 et Maven ; depuis la racine du dépôt
mvn -f portfolio-app/pom.xml -Pprivate-equity clean verify

python3 private-equity-product/package-macos.py /chemin/nouvelle-livraison \
  --branding fork-branding
```

L'option `--branding` ne s'utilise que si la branche du logo a été fusionnée.
Le script lit uniquement la ressource de configuration du programme officiel :
aucun portefeuille, compte Google, mot de passe ou jeton de session n'est lu.
L'empreinte SHA-256 doit correspondre exactement à celle attendue par notre base amont.
Une incompatibilité impose de revoir la version officielle source ou la mise à jour
amont, sans désactiver ce contrôle. Le fichier préparé reste ignoré par Git.

L'archive produite est autonome : elle contient la configuration et ne dépend plus
de l'installation officielle. Chaque utilisateur se connecte ensuite avec son propre
compte Portfolio Performance. La connexion et les droits d'accès aux cours restent
gérés par le fournisseur ; aucun accès n'est accordé par la simple configuration.

La fabrication de l'archive refuse un produit dont la configuration est absente ou
incompatible, avant de créer le dossier de livraison. Elle vérifie le contenu du
programme compilé, et non seulement la présence du fichier source.

Tests du contrôle de fabrication :

```sh
python3 -m unittest discover -s private-equity-product -p 'test_*.py' -v
```

Pour une future fabrication sur une autre machine ou dans GitHub Actions, prévoir
la même étape à partir d'une distribution officielle compatible, puis conserver
la vérification d'empreinte. Ne jamais fournir un fichier de session utilisateur.

### Écran de démarrage optionnel

Le manifeste du répertoire passé à `--branding` peut contenir `"splash": "splash.bmp"`.
Le fichier doit être un BMP RGB 24 bits. Le packaging le copie dans l'application
et configure `osgi.splashPath=platform:/base/branding`, sans modifier le bundle UI.
Ce chemin reste valable après déplacement de l'application. Sans cette entrée,
l'écran de démarrage du produit reste inchangé.

Référence : [configuration des produits Eclipse](https://help.eclipse.org/latest/topic/org.eclipse.platform.doc.isv/guide/product_configproduct.htm).

### Contrôle PDF dans l'application assemblée

Le contrôle suivant lance le runtime OSGi du produit, sans interface ni portefeuille,
vérifie que le fournisseur Log4j est actif et lit un PDF de test. Il utilise une
configuration et un espace de travail temporaires ; l'application reste inchangée.

```sh
python3 private-equity-product/check-packaged-pdf.py \
  /chemin/PortfolioPerformancePE.app/Contents/Eclipse --java-home "$JAVA_HOME"
```

Ajouter `--live-msci` pour vérifier aussi les compositions publiques des
ETF Amundi PEA Emerging et WPEA (accès réseau nécessaire). Le contrôle local est limité
à 45 secondes et le contrôle avec sources à 300 secondes.

Pour vérifier les répartitions obligataires dans le produit assemblé, ajouter
`--live-bonds` au même contrôle. Il utilise uniquement trois exemples publics
codés en dur (VAGF, M&G et Bund), vérifie les douze résultats et le chargement du
handler. Il n'accepte aucun chemin de portefeuille et n'en lit aucun. Les contrôles
avec sources réseau sont limités à 300 secondes.

L'option `--commitments` vérifie hors réseau les calculs d'engagements sur des
données synthétiques et le chargement des classes du menu/widget dans le produit
assemblé. Elle ne lit aucun portefeuille personnel.

### Carte DBi et correctif OAT/IPCH du 25 novembre 2026

Sur la branche `fix/dbi-factor-map-hedged-share`, la part I EUR couverte et la part R EUR couverte utilisent le même proxy notionnel DBMF lorsqu’il est activé. Chaque part conserve sa propre valorisation. La couverture de change reste exclue du proxy.

Depuis la racine du clone, sur un Mac Apple Silicon :

```sh
python3 tools/fork/rebuild-macos.py \
  --release-file tools/fork/build-dbi-oat-2026-11-25.json \
  --output ../PortfolioFork-DBi-OAT
```

### Fork 0.90.0-r1 pour Mac Apple Silicon

Depuis un clone Git complet de la branche `release/0.90.0-r1` :

```sh
python3 tools/fork/rebuild-macos.py \
  --release-file tools/fork/build-0.90.0-r1.json \
  --output ../PortfolioFork-0.90.0-r1
```

La première compilation télécharge l’environnement Mac archivé et les dépendances actualisées de la version officielle 0.90.0. Le script contrôle l’ascendance du tag officiel et du correctif DBi/OAT, la propreté des sources suivies, les tests du fork et la signature de l’application. La livraison contient l’application autonome et son archive ZIP.

### Fork 0.91.0-r1 pour Mac Apple Silicon

La version combine le tag officiel `0.91.0` et la colonne « Résultat fiscal XAPA ». Pour reproduire le ZIP depuis un clone complet du fork, utiliser le tag de livraison :

```sh
git checkout fork-0.91.0-r1
python3 tools/fork/rebuild-macos.py \
  --release-file tools/fork/build-0.91.0-r1.json \
  --output ../PortfolioFork-0.91.0-r1
```

La release GitHub fournit le ZIP, son empreinte SHA-256 et le rapport de reconstruction. Le contrôle de signature utilise la signature locale ad hoc du fork.

### Fork 0.91.0-r2 pour Mac Apple Silicon

La version s’affiche sur l’écran de démarrage et dans la fenêtre d’accueil. Dans Performance → Calcul, les colonnes optionnelles « Résultat Comptable » et « Résultat Imposable » partagent les mêmes règles. Pour les FCPI fiscaux, la première retient uniquement les pertes latentes et la seconde neutralise les gains et pertes latents.

```sh
git checkout fork-0.91.0-r2
python3 tools/fork/rebuild-macos.py \
  --release-file tools/fork/build-0.91.0-r2.json \
  --output ../PortfolioFork-0.91.0-r2
```

Le workflow `.github/workflows/fork-macos.yml` crée aussi un DMG en un seul fichier, le monte et vérifie l’application avant publication.

### Fork 0.91.0-r3 pour Mac Apple Silicon

Dans **Performance → Positions**, la ligne **Somme** additionne les gains et pertes des positions retenues par les filtres. Un clic droit dans le tableau permet de choisir son emplacement dans **Présentation**, y compris en vue sans taxonomie.

```sh
git checkout fork-0.91.0-r3
python3 tools/fork/rebuild-macos.py \
  --release-file tools/fork/build-0.91.0-r3.json \
  --output ../PortfolioFork-0.91.0-r3
```
