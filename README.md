# BourseFlow

Application de bureau de **gestion et de suivi du portefeuille d'actions cotées à la BVMT** (Bourse des Valeurs Mobilières de Tunis), réalisée pour la salle des marchés d'Amen Bank dans le cadre d'un stage (29/06/2026 – 13/08/2026).

BourseFlow remplace le suivi manuel sur Excel. Elle permet de :

- tenir le référentiel des titres BVMT (remplissage automatique ISIN, secteur, compartiment…) ;
- enregistrer les achats et les ventes, ou importer l'avis d'opéré de l'intermédiaire, avec calcul automatique du **CMP**, des plus-values et des provisions ;
- récupérer les cours du marché en temps réel, avec un cours manuel en secours ;
- **clôturer la journée** pour historiser le portefeuille (cours, quantités, CMP, TUNINDEX) ;
- mesurer la performance (méthode **TWR**) face au TUNINDEX dans trois tableaux de bord (Aujourd'hui, Période, Vue globale) ;
- exporter des rapports **Excel** et **PDF** ;
- suivre les dividendes (alertes) et un fil d'actualités boursières.

---

## 1. Prérequis

| Outil | Version | Rôle |
|---|---|---|
| JDK | **17** (ou plus) | Compiler et lancer l'application |
| Maven | 3.8+ (ou celui intégré à IntelliJ) | Dépendances et construction |
| MySQL / MariaDB | MariaDB 10.4+ via **XAMPP** en développement | Base de données |
| IntelliJ IDEA | recommandé | Développement |
| Accès Internet | — | Cours du marché (ilboursa.com) et actualités |
| WiX Toolset | **3.14** | Uniquement pour générer l'installateur `.exe` |

JavaFX 21 est téléchargé automatiquement par Maven : aucune installation séparée n'est nécessaire.

---

## 2. Installer la base de données

1. Démarrer **Apache** et **MySQL** dans XAMPP.
2. Ouvrir phpMyAdmin : <http://localhost/phpmyadmin>.
3. Créer une base nommée **`rabih2`** (interclassement `utf8mb4_general_ci`).
4. Onglet **Importer**, puis exécuter les scripts dans cet ordre :
   1. `database/rabih2.sql` : la structure des tables ;
   2. `database/action_insert.sql` : les titres BVMT ;
   3. `database/sources_actualites.sql` : les sources d'actualités.

### Configuration de la connexion

Les paramètres de connexion se trouvent dans `src/main/java/Utils/MyDatabase.java` :

```java
private final String URL  = "jdbc:mysql://localhost:3306/rabih2";
private final String USER = "root";
private final String PWD  = "";
```

Si la base est sur un autre serveur ou utilise un autre mot de passe, modifiez ces valeurs, puis recompilez.

---

## 3. Lancer l'application (développement)

```bash
git clone https://github.com/malekchallouf/bourseflow.git
cd bourseflow
mvn clean javafx:run
```

Dans IntelliJ : ouvrir le projet, laisser Maven charger les dépendances, puis lancer **`Tests.MainFx`**. On peut aussi passer par le panneau Maven → Plugins → javafx → `javafx:run`.

### Premier démarrage

1. Sur l'écran de connexion, cliquer sur **S'inscrire** et créer un compte.
2. Se connecter.
3. Importer le portefeuille de départ : **Import / Export → Importer les positions** (fichier CSV de suivi de la banque).
4. En fin de séance, cliquer sur **Clôture de la journée** pour commencer l'historique. Les courbes de performance n'apparaissent qu'à partir de deux journées clôturées.

---

## 4. Données de test

Le dossier `donnees_test/` contient un jeu de données complet. L'ordre d'utilisation est décrit dans `donnees_test/LISEZMOI.txt` :

1. `1_nettoyage.sql` : vide le portefeuille, les transactions et l'historique (les titres et les comptes sont conservés) ;
2. `2_portefeuille_initial_test.csv` : à importer depuis Import / Export ;
3. `3_historique_test.sql` : journées clôturées et TUNINDEX ;
4. `4_operations_du_jour_test.sql` : opérations du jour ;
5. `journaux/*.xlsx` : avis d'opéré à importer depuis la page Transactions.

> Faites une sauvegarde (Paramètres → Données et sauvegarde) avant d'utiliser le script de nettoyage.

---

## 5. Fichiers d'import attendus

| Import | Format | Colonnes ou contenu utilisés |
|---|---|---|
| Positions initiales | CSV `;` | Titre, Quantité, CMP, Montant investi, Provisions N-1. Les autres colonnes (cours, valorisation, résultats…) sont ignorées, car recalculées. |
| Journal de transactions | Excel (`.xls` ancien ou récent, `.xlsx`) | Avis d'opéré de l'intermédiaire : blocs « Opérations d'achat / de vente » avec la date de séance |
| Dividendes | PDF | Bulletin des dividendes de Tunisie Clearing |
| Composition BVMT | PDF | Document officiel de composition des indices |

Les lignes de total ou de sous-total doivent être retirées du fichier CSV avant l'import.

---

## 6. Organisation du code

```
src/main/java
├── Controller/   contrôleurs JavaFX (un par écran)
├── Components/   composants graphiques réutilisables (courbe, analyse)
├── Services/     règles métier : portefeuille, transactions, imports,
│                 clôture, performance (TWR), cours, actualités, sauvegarde
├── Export/       génération des rapports Excel (Apache POI) et PDF (PDFBox)
├── Entities/     classes de données (Action, Portefeuille, Transaction…)
├── Utils/        connexion BD, session, hachage des mots de passe,
│                 dictionnaire officiel des titres BVMT
├── Tests/        MainFx : point d'entrée JavaFX
└── Launcher.java point d'entrée de l'exécutable packagé
src/main/resources
├── *.fxml        vues
├── css/          feuilles de style
└── images/       logos et icônes
```

### Notions métier utilisées

- **CMP** (coût moyen pondéré) : recalculé à chaque achat. Une vente ne le modifie pas, et sa plus-value réalisée vaut (prix − CMP) × quantité.
- **Provision N-1** : provision au 31/12 de l'exercice précédent, saisie ou importée. La provision de l'exercice est recalculée à partir d'elle.
- **Clôture de journée** : enregistre le cours, la quantité et le CMP de chaque titre, ainsi que le TUNINDEX, dans `cours_historique` et `indice_historique`.
- **Performance TWR** : rendements journaliers corrigés des achats et des ventes, puis chaînés en base 100 et comparés au TUNINDEX.

---

## 7. Générer l'installateur Windows (.exe)

1. Installer **WiX Toolset 3.14** et vérifier la commande `candle -?`.
2. Fermer l'application, puis lancer `mvn clean package`. Cette commande produit `target/installer-input/bourseflow.jar`.
3. Depuis PowerShell, à la racine du projet :

```powershell
Remove-Item -Recurse -Force target\installer -ErrorAction SilentlyContinue
jpackage --type exe --name BourseFlow --app-version 1.0.0 --vendor "Salle des marches" `
  --input target\installer-input --main-jar bourseflow.jar --main-class Launcher `
  --dest target\installer --icon src\main\resources\icon.ico `
  --add-modules java.base,java.desktop,java.sql,java.naming,java.management,java.prefs,java.logging,java.xml,java.scripting,jdk.unsupported,jdk.crypto.ec,jdk.localedata,jdk.charsets `
  --java-options "-Dfile.encoding=UTF-8" --java-options "-Duser.language=en" --java-options "-Duser.country=US" `
  --win-menu --win-shortcut --win-dir-chooser --win-per-user-install
```

L'installateur est créé dans `target/installer/BourseFlow-1.0.0.exe`. Il embarque son propre Java : les postes n'ont rien à installer, à part l'accès à la base de données.

Pour diagnostiquer un problème au lancement, ajoutez `--win-console` : une fenêtre console affichera les erreurs.

---

## 8. Problèmes fréquents

| Symptôme | Cause | Solution |
|---|---|---|
| « Location is not set » dans le `.exe` | Casse différente entre le nom du fichier FXML et le chemin dans le code (le jar est sensible à la casse) | Écrire le nom exactement, majuscules comprises |
| `mvn clean` échoue (fichier verrouillé) | L'application tourne encore | Fermer BourseFlow et les processus Java |
| Cours vides ou badge « Hors ligne » | Pas d'accès à ilboursa.com (pare-feu, proxy) | Ouvrir l'accès, ou saisir un cours manuel |
| Courbe vide | Moins de deux journées clôturées | Clôturer la journée |
| Erreur de connexion à la base | MySQL arrêté ou mauvais paramètres | Démarrer MySQL et vérifier `MyDatabase.java` |

---

## 9. Technologies

Java 17 · JavaFX 21 · Maven · MySQL / MariaDB (JDBC) · jsoup · Apache POI · Apache PDFBox · jpackage + WiX

---

**Auteur :** Malek Challouf — stage en salle des marchés, Amen Bank (2026)
