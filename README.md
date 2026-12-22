# Faufil

Une bibliothèque Android libre pour vos patrons de couture en PDF. Déposez un fichier, Faufil lit son nom et le range.

`Deer&Doe - Robe Magnolia - 34-46 - A4.pdf` → rayon **Robes**, marque **Deer & Doe**, tailles **34–46**, format **A4**.
`magnolia_dress_A0.pdf` et `Livret Magnolia.pdf` rejoignent ensuite le même patron.

## Aussi pour le papier et le suivi

- Les pochettes et magazines ont leur fiche, avec leur emplacement. Un PDF importé plus tard rejoint la fiche du même patron.
- Avancement (à coudre, en cours, cousu), étiquettes libres et photo de couverture, tous filtrables ou visibles dans la liste.
- Les photos sont réduites et enregistrées sans leurs métadonnées, dont le lieu de prise de vue.

## Des modèles pour s'inspirer

Chaque fiche ouvre une recherche Pinterest ou Instagram au nom du patron. Partagez ensuite une publication vers Faufil : son lien rejoint la fiche, sans ses paramètres de pistage. Une image partagée, comme une capture d'écran, devient la photo du patron.

**Ajouter → Trouver des patrons libres** ouvre quelques sites dans le navigateur. Ceux qui donnent le PDF directement viennent en premier ; pour les autres, l'app indique ce qui est demandé (e-mail, passage en caisse, mesures).

Faufil n'affiche pas d'aperçu des liens : il faudrait un accès à Internet. Il confie l'adresse à l'app concernée ou au navigateur, et seulement quand vous touchez le bouton.

## Zéro Google, zéro réseau

- **Aucune bibliothèque embarquée** hormis la bibliothèque standard de Kotlin : ni AndroidX, ni Material, ni services Google.
- **Aucune permission** : l'app ne peut pas accéder à Internet.
- La sauvegarde automatique vers le cloud est désactivée ; la sauvegarde se fait dans un ZIP que vous gardez.

Restent les outils de compilation (SDK Android et son plugin Gradle), développés par Google : ils sont incontournables pour toute app Android et n'ajoutent pas de bibliothèque à l'APK.

## Comment ça range

1. Le nom du fichier est découpé (`_`, `-`, `MotsCollés`), sans tenir compte des accents ni des majuscules.
2. On en extrait format, tailles, marque, rayon et public. Une marque inconnue est devinée dans « Marque - Robe Nom ». En français le premier mot décide (« robe chemise » → robe), en anglais le dernier (« shirt dress » → robe).
3. Ce qui manque est cherché dans le nom du ZIP ou du dossier.
4. Le format papier absent du nom est déduit des dimensions des pages.
5. Ce qui reste donne le nom du patron ; un fichier rejoint un patron existant s'il n'y a pas d'ambiguïté.
6. Sinon il va dans « À trier », en tête de liste, où « Ranger » demande simplement le rayon. Vos corrections comptent : une marque saisie est reconnue ensuite, et un patron renommé continue d'attirer ses fichiers.

Pour ajouter un mot ou une marque, tout est dans [`Vocabulary.kt`](app/src/main/java/org/faufil/classify/Vocabulary.kt), avec un exemple à ajouter dans [`ClassifierTest.kt`](app/src/test/java/org/faufil/ClassifierTest.kt).

## Code

| Dossier | Rôle |
|---|---|
| `classify/` | Analyse des noms, en Kotlin pur |
| `data/` | Base SQLite, import, photos, sauvegarde ZIP, vignettes, exposition dans l'app Fichiers |
| `ui/` | Cinq écrans, avec les composants du système |

## Compiler

JDK 17 ou 21 et SDK Android 36 requis.

```bash
./gradlew testDebugUnitTest assembleDebug
```

## Publier une version sur GitHub

1. Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts`, écrire les notes dans `fastlane/metadata/android/{fr-FR,en-US}/changelogs/<versionCode>.txt`, puis commiter.
2. Lancer `./publier.sh` (ou `./publier.sh --pre` pour une préversion). Le script teste, compile et signe l'APK, attend votre accord, puis envoie le tag et crée la version avec [GitHub CLI](https://cli.github.com).

La clé de signature reste hors du dépôt : `~/faufil-cle/faufil.jks` par défaut, ou le chemin donné par `FAUFIL_CLE`.

## Publier sur F-Droid

1. Garder l'identifiant `io.github.cagret.faufil` : il ne peut plus changer après la première publication.
2. Pousser le dépôt en public et créer le tag `v0.1.0`.
3. Compléter [`fdroid/io.github.cagret.faufil.yml`](fdroid/io.github.cagret.faufil.yml) et le proposer à [fdroiddata](https://gitlab.com/fdroid/fdroiddata).

F-Droid compile et signe l'app lui-même. Les textes et captures sont lus dans `fastlane/`.

## Origine et licence

L'idée s'inspire de [Cavity](https://github.com/ninjinskii/Cavity), gestionnaire de cave à vin libre ; le code de Faufil est original. Licence [GPL-3.0-or-later](LICENSE).

Les titres utilisent [Bricolage Grotesque](https://github.com/ateliertriay/bricolage), réduite aux lettres latines, sous [licence OFL 1.1](licenses/BricolageGrotesque-OFL.txt).

Les marques citées dans le vocabulaire appartiennent à leurs propriétaires et ne servent qu'à reconnaître les fichiers.
