package Utils;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Dictionnaire statique ISIN BVMT avec correspondance NORMALISÉE.
 * Source : actions-ordinaires-cotees_20260629.xlsx (BVMT officiel)
 *
 * PROBLÈME RÉSOLU : les noms diffèrent entre sources
 *   ilboursa.com    → "ALKIMIA"
 *   african-markets → "AL KIMIA"
 *   BDD locale      → "Al Kimia"
 *
 * SOLUTION : normalize() retire espaces/tirets/accents/parenthèses
 * et compare en MAJUSCULES → "ALKIMIA" == "ALKIMIA" == "ALKIMIA"
 *
 * Usage :
 *   String isin = IsinDictionary.getIsinFuzzy("AL KIMIA");  // → trouve "ALKIMIA"
 */
public class IsinDictionary {

    // Regex pré-compilée pour la normalisation (performance)
    private static final Pattern PARENTHESES = Pattern.compile("\\([^)]*\\)");
    private static final Pattern NON_ALPHANUM = Pattern.compile("[^A-Z0-9]");

    // Clés DÉJÀ NORMALISÉES (sans espaces/tirets/accents, majuscules)
    private static final Map<String, String> MAP = Map.ofEntries(
            Map.entry("ACCUMULATEURTUNISIENASSAD", "TN0007140015"),  // Accumulateur Tunisien ASSAD
            Map.entry("ADVANCEDETECHNOMOGIESAETECH", "TN0007500010"),  // Advanced e-Technomogies / Ae TECH
            Map.entry("ADWYA", "TN0007250012"),  // ADWYA
            Map.entry("AETECH", "TN0007500010"),  // Ae TECH
            Map.entry("AIRLIQUIDE", "TN0002300358"),  // AIR LIQUIDE
            Map.entry("ALKIMIA", "TN0003800703"),  // AL KIMIA
            Map.entry("AMENBANK", "TN0003400058"),  // AMEN BANK
            Map.entry("AMS", "TN0001500859"),  // AMS
            Map.entry("ARABTUNISIANBANK", "TN0003600350"),  // Arab Tunisian Bank
            Map.entry("ARABTUNISIANLEASE", "TN0004700100"),  // Arab Tunisian Lease
            Map.entry("ARTESRENAULT", "TN0007300015"),  // ARTES RENAULT
            Map.entry("ASSAD", "TN0007140015"),  // ASSAD
            Map.entry("ASSURANCESMAGHREBIA", "TN0007830011"),  // ASSURANCES MAGHREBIA
            Map.entry("ASSURANCESMAGHREBIAVIE", "TNDKJ8O68X14"),  // ASSURANCES MAGHREBIA VIE
            Map.entry("ASSURANCESMAGHREBIAVIESA", "TNDKJ8O68X14"),  // ASSURANCES MAGHREBIA VIE SA
            Map.entry("ASSURANCESSALIM", "TN0006550016"),  // Assurances SALIM
            Map.entry("ASTREE", "TN0003000452"),  // ASTREE
            Map.entry("ASTREEASSURANCES", "TN0003000452"),  // ASTREE Assurances
            Map.entry("ATB", "TN0003600350"),  // ATB
            Map.entry("ATL", "TN0004700100"),  // ATL
            Map.entry("ATTIJARIBANK", "TN0001600154"),  // ATTIJARI BANK
            Map.entry("ATTIJARILEASING", "TN0006610018"),  // ATTIJARI LEASING
            Map.entry("AUTOMOBILERESEAUTUNISIENETSERVICESARTES", "TN0007300015"),  // Automobile Réseau Tunisien et Services ARTES
            Map.entry("BANQUEDELHABITAT", "TN0001900604"),  // Banque de l'Habitat
            Map.entry("BANQUEDETUNISIE", "TN0002200053"),  // Banque de Tunisie
            Map.entry("BANQUEINTERNATIONALEARABEDETUNISIE", "TN0001800457"),  // Banque Internationale Arabe de Tunisie
            Map.entry("BANQUENATIONALEAGRICOLE", "TN0003100609"),  // Banque Nationale Agricole
            Map.entry("BESTLEASE", "TN0007580012"),  // BEST LEASE
            Map.entry("BH", "TN0001900604"),  // BH
            Map.entry("BIAT", "TN0001800457"),  // BIAT
            Map.entry("BNA", "TN0003100609"),  // BNA
            Map.entry("BNAASSURANCES", "TN0007680010"),  // BNA ASSURANCES
            Map.entry("BT", "TN0002200053"),  // BT
            Map.entry("CARTHAGECEMENT", "TN0007400013"),  // Carthage Cement
            Map.entry("CELLCOM", "TN0007590011"),  // CELLCOM
            Map.entry("CEREALIS", "TN0007640014"),  // CEREALIS (AA)
            Map.entry("CEREALISSA", "TN0007640014"),  // CEREALIS SA
            Map.entry("CIL", "TN0004200853"),  // CIL
            Map.entry("CITYCARS", "TN0007550015"),  // CITY CARS
            Map.entry("COMPAGNIEINTERNATIONALEDELEASING", "TN0004200853"),  // Compagnie Internationale de Leasing
            Map.entry("DELICEHOLDING", "TN0007670011"),  // DELICE HOLDING
            Map.entry("DH", "TN0007670011"),  // DH (AA)
            Map.entry("ELBENEINDUSTRIE", "TN0003300902"),  // ELBENE INDUSTRIE
            Map.entry("ELBENEINDUSTRIESA", "TN0003300902"),  // ELBENE INDUSTRIE SA
            Map.entry("ELECTROSTAR", "TN0006650014"),  // ELECTROSTAR
            Map.entry("ENNAKLAUTOMOBILES", "TN0007410012"),  // ENNAKL Automobiles
            Map.entry("ESSOUKNA", "TN0007210016"),  // ESSOUKNA
            Map.entry("EUROCYCLES", "TN0007570013"),  // EURO-CYCLES
            Map.entry("EUROCYCLESSA", "TN0007570013"),  // EURO-CYCLES S.A
            Map.entry("GENERALEINDUSTRIELLEDEFILTRATION", "TN0007130016"),  // Générale Industrielle de Filtration
            Map.entry("GIFFILTRATION", "TN0007130016"),  // GIF FILTRATION
            Map.entry("HANNIBALLEASE", "TN0007310139"),  // HANNIBAL LEASE (AA)
            Map.entry("HEXABYTE", "TN0007490014"),  // HEXABYTE
            Map.entry("ICF", "TN0003200755"),  // ICF
            Map.entry("LANDOR", "TN0007510019"),  // LAND'OR
            Map.entry("LESATELIERSMECANIQUESDUSAHEL", "TN0001500859"),  // Les Ateliers Mécaniques du Sahel
            Map.entry("LESCIMENTSDEBIZERTE", "TN0007350010"),  // Les Ciments de Bizerte
            Map.entry("LESINDUSTRIESCHIMIQUESDUFLUOR", "TN0003200755"),  // Les Industries Chimiques du Fluor
            Map.entry("MAGASINGENERAL", "TN0006440010"),  // MAGASIN GENERAL
            Map.entry("MAGHREBINTERNATIONALPUBLICITE", "TN0007660012"),  // MAGHREB INTERNATIONAL PUBLICITE
            Map.entry("MANUFACTUREDEPANNEAUXBOISDUSUD", "TN0007620016"),  // MANUFACTURE DE PANNEAUX BOIS DU SUD
            Map.entry("MIP", "TN0007660012"),  // MIP
            Map.entry("MODERNLEASING", "TN0006720049"),  // Modern Leasing
            Map.entry("MONOPRIX", "TN0001000108"),  // MONOPRIX
            Map.entry("MPBS", "TN0007620016"),  // MPBS
            Map.entry("NBL", "TN0007540016"),  // NBL
            Map.entry("NEWBODYLINE", "TN0007540016"),  // NEW BODY LINE
            Map.entry("OFFICEPLAST", "TN0007700016"),  // OfficePlast (AA)
            Map.entry("OFFICEPLASTSA", "TN0007700016"),  // OfficePlast SA
            Map.entry("ONETECHHOLDING", "TN0007530017"),  // ONE TECH HOLDING
            Map.entry("OTH", "TN0007530017"),  // OTH
            Map.entry("PLACEMENTDETUNISIE", "TN0002500650"),  // PLACEMENT DE TUNISIE
            Map.entry("POULINAGROUPHOLDINGSA", "TN0005700018"),  // POULINA GROUP HOLDING SA
            Map.entry("SAH", "TN0007610017"),  // SAH
            Map.entry("SALIM", "TN0006550016"),  // SALIM
            Map.entry("SAM", "TN0007740012"),  // SAM
            Map.entry("SANIMED", "TN0007730013"),  // SANIMED (AA)
            Map.entry("SERVICOM", "TN0007340011"),  // SERVICOM
            Map.entry("SFBT", "TN0001100254"),  // SFBT
            Map.entry("SIAME", "TN0006590012"),  // SIAME
            Map.entry("SIMPAR", "TN0004000055"),  // SIMPAR
            Map.entry("SIPHAT", "TN0006670012"),  // SIPHAT
            Map.entry("SITEX", "TN0004300307"),  // SITEX
            Map.entry("SITS", "TN0007180011"),  // SITS
            Map.entry("SMARTTUNISIE", "TNQPQXRODTH8"),  // SMART TUNISIE (AA)
            Map.entry("SOCIETEATELIERDUMEUBLEINTERIEURS", "TN0007740012"),  // Société Atelier du Meuble Intérieurs
            Map.entry("SOCIETEDARTICLESHYGIENIQUES", "TN0007610017"),  // SOCIETE D'ARTICLES HYGIENIQUES
            Map.entry("SOCIETENOUVELLEMAISONDELAVILLEDETUNIS", "TN0001000108"),  // Société  Nouvelle Maison de la Ville de Tunis
            Map.entry("SOCIETETUNISIENNEDAUTOMOBILES", "TNNGTFLC2986"),  // SOCIETE TUNISIENNE D'AUTOMOBILES
            Map.entry("SOMOCER", "TN0006780019"),  // SOMOCER
            Map.entry("SOPAT", "TN0007290018"),  // SOPAT
            Map.entry("SOTEMAIL", "TN0007600018"),  // SOTEMAIL
            Map.entry("SOTETEL", "TN0006530018"),  // SOTETEL
            Map.entry("SOTIPAPIER", "TN0007630015"),  // SOTIPAPIER
            Map.entry("SOTRAPIL", "TN0006660013"),  // SOTRAPIL
            Map.entry("SOTUMAG", "TN0006580013"),  // SOTUMAG
            Map.entry("SOTUVER", "TN0006560015"),  // SOTUVER
            Map.entry("SPDITSICAF", "TN0001400704"),  // SPDIT-SICAF
            Map.entry("STAR", "TN0006060016"),  // STAR
            Map.entry("STB", "TN0002600955"),  // S.T.B
            Map.entry("STEDEFABRICATIONDESBOISSONSDETUNISIE", "TN0001100254"),  // Sté de Fabrication des Boissons de Tunisie
            Map.entry("STEDEPRODUCTIONAGRICOLETEBOULBA", "TN0007290018"),  // Sté de Production Agricole Teboulba
            Map.entry("STEDEPROMOTIONETDEDEVELOPPEMENTINDUSTRIELETTOURISTIQUE", "TN0001400704"),  // Sté de Promotion et de Développement Industriel et Touristique
            Map.entry("STEDESINDUSTRIESPHARMACEUTIQUESDETUNISIE", "TN0006670012"),  // Sté des industries Pharmaceutiques de Tunisie
            Map.entry("STEDETRANSPORTPARPIPELINES", "TN0006660013"),  // Sté de Transport par Pipelines
            Map.entry("STEIMMOBILEREETDEPARTICIPATIONS", "TN0004000055"),  // Sté Immobilère et de Participations
            Map.entry("STEIMMOBILIERETUNISOSEOUDIENNE", "TN0007180011"),  // Sté Immobilière Tuniso Seoudienne
            Map.entry("STEINDUSTRIELLEDAPPAREILLAGEETDEMATERIELSELECTRIQUES", "TN0006590012"),  // Sté Industrielle d'Appareillage et de Matériels Eléctriques
            Map.entry("STEINDUSTRIELLEDESTEXTILES", "TN0004300307"),  // Sté Industrielle des Textiles
            Map.entry("STEMODERNEDECERAMIQUE", "TN0006780019"),  // Sté Moderne de Céramique
            Map.entry("STEQ", "TN0006640015"),  // STEQ
            Map.entry("STETUNISIENNEDASSURANCESETDEREASSURANCES", "TN0006060016"),  // Sté Tunisienne d'Assurances et de Réassurances
            Map.entry("STETUNISIENNEDEBANQUE", "TN0002600955"),  // Sté Tunisienne de Banque
            Map.entry("STETUNISIENNEDELAIRTUNISAIR", "TN0001200401"),  // Sté Tunisienne de l'Air TUNISAIR
            Map.entry("STETUNISIENNEDENTREPRISESDETELECOMMUNICATIONS", "TN0006530018"),  // Sté Tunisienne d'Entreprises de Télécommunications (SOTETEL)
            Map.entry("STETUNISIENNEDEQUIPEMENT", "TN0006640015"),  // Sté Tunisienne d'Equipement
            Map.entry("STETUNISIENNEDESINDUSTRIESDEPNEUMATIQUES", "TN0005030010"),  // Sté Tunisienne des Industries de Pneumatiques
            Map.entry("STETUNISIENNEDESMARCHESDEGROS", "TN0006580013"),  // Sté Tunisienne des Marchés de Gros
            Map.entry("STETUNISIENNEDESUCRE", "TN0006170013"),  // Sté Tunisienne de Sucre
            Map.entry("STETUNISIENNEDEVERRERIE", "TN0006560015"),  // Sté Tunisienne de Verrerie
            Map.entry("STIP", "TN0005030010"),  // STIP
            Map.entry("STS", "TN0006170013"),  // STS
            Map.entry("TAWASOLGROUPHOLDING", "TN0007650013"),  // Tawasol Group Holding
            Map.entry("TELNET", "TN0007440019"),  // TELNET
            Map.entry("TELNETHOLDINGSA", "TN0007440019"),  // TELNET HOLDING SA
            Map.entry("TGH", "TN0007650013"),  // TGH
            Map.entry("TPR", "TN0007270010"),  // TPR
            Map.entry("TUNINVESTSICAR", "TN0004100202"),  // TUN INVEST - SICAR
            Map.entry("TUNISAIR", "TN0001200401"),  // TUNIS AIR
            Map.entry("TUNISIECLEARING", "TN0009010018"),  // TUNISIE CLEARING (AA)
            Map.entry("TUNISIELEASING", "TN0002100907"),  // TUNISIE LEASING
            Map.entry("TUNISIEPROFILESALUMINIUM", "TN0007270010"),  // Tunisie Profilés Aluminium
            Map.entry("TUNISIEVALEURS", "TN0007790017"),  // Tunisie Valeurs (AA)
            Map.entry("TUNISRE", "TN0007380017"),  // Tunis Re
            Map.entry("UADH", "TN0007690019"),  // UADH (AA)
            Map.entry("UBCI", "TN0002400505"),  // UBCI
            Map.entry("UIB", "TN0003900107"),  // UIB
            Map.entry("UNIMED", "TN0007720014"),  // UNIMED (AA)
            Map.entry("UNIONBANCAIREPOURLECOMMERCEETLINDUSTRIE", "TN0002400505"),  // Union Bancaire pour le Commerce et l'Industrie
            Map.entry("UNIONINTERNATIONALEDEBANQUES", "TN0003900107"),  // Union Internationale de Banques
            Map.entry("WIB", "TN0007200017"),  // WIB (AA)
            Map.entry("WIFACKINTERNATIONALBANK", "TN0007200017")  // Wifack International Bank
    );

    /**
     * Normalise un nom de titre pour comparaison insensible aux
     * variations de casse, espaces, tirets, accents et parenthèses.
     *
     * Exemples :
     *   "AL KIMIA"        → "ALKIMIA"
     *   "Al-Kimia"        → "ALKIMIA"
     *   "DELICE HOLDING"  → "DELICEHOLDING"
     *   "Société Générale" → "SOCIETEGENERALE"
     */
    public static String normalize(String s) {
        if (s == null || s.isBlank()) return "";
        s = s.toUpperCase();
        // Retirer contenu entre parenthèses, ex: "(AA)"
        s = PARENTHESES.matcher(s).replaceAll("");
        // Normaliser les accents français courants
        s = s.replace("É","E").replace("È","E").replace("Ê","E").replace("Ë","E")
                .replace("À","A").replace("Â","A")
                .replace("Ô","O").replace("Ö","O")
                .replace("Î","I").replace("Ï","I")
                .replace("Û","U").replace("Ù","U")
                .replace("Ç","C");
        // Retirer tout sauf lettres et chiffres (espaces, tirets, points...)
        s = NON_ALPHANUM.matcher(s).replaceAll("");
        return s.trim();
    }

    /**
     * Retourne l'ISIN pour un nom de titre, en normalisant avant
     * la recherche. Fonctionne quelle que soit la source du nom
     * (ilboursa, african-markets, BDD locale, fichier BVMT).
     *
     * @param nom  nom du titre, dans n'importe quel format
     * @return     code ISIN ou null si non trouvé
     */
    public static String getIsin(String nom) {
        String key = normalize(nom);
        if (key.isEmpty()) return null;
        return MAP.get(key);
    }

    /**
     * Recherche élargie : essaie la correspondance exacte normalisée,
     * puis une correspondance partielle (contains) dans les deux sens.
     * Utile pour les noms tronqués ou avec suffixes différents
     * (ex: "CEREALIS" vs "CEREALIS SA").
     */
    public static String getIsinFuzzy(String nom) {
        String key = normalize(nom);
        if (key.isEmpty()) return null;

        // 1. Correspondance exacte normalisée
        String direct = MAP.get(key);
        if (direct != null) return direct;

        // 2. Correspondance par PRÉFIXE — le nom recherché commence par une
        //    clé courte du dictionnaire (ex: "BHBANK" commence par "BH").
        //    Couvre les tickers courts (2-4 lettres) que la règle générale
        //    ci-dessous ignore pour éviter les faux positifs.
        String bestPrefixMatch = null;
        int bestPrefixLen = 0;
        for (Map.Entry<String, String> entry : MAP.entrySet()) {
            String dictKey = entry.getKey();
            if (dictKey.length() < 2) continue;
            if (key.startsWith(dictKey) && dictKey.length() > bestPrefixLen) {
                bestPrefixLen = dictKey.length();
                bestPrefixMatch = entry.getValue();
            }
        }
        if (bestPrefixMatch != null) return bestPrefixMatch;

        // 3. Correspondance partielle générale — la clé dictionnaire contient
        //    le nom ou le nom contient la clé dictionnaire (dans les deux sens).
        //    Seuil de 3+ caractères pour éviter les faux positifs sur les
        //    clés trop courtes (ex: ne pas matcher "AB" dans "ABC HOLDING"
        //    si "AB" n'a pas de sens propre).
        String bestMatch = null;
        int bestLen = 0;
        for (Map.Entry<String, String> entry : MAP.entrySet()) {
            String dictKey = entry.getKey();
            if (dictKey.length() < 3) continue;
            if (key.contains(dictKey) || dictKey.contains(key)) {
                int matchLen = Math.min(dictKey.length(), key.length());
                if (matchLen > bestLen) {
                    bestLen = matchLen;
                    bestMatch = entry.getValue();
                }
            }
        }
        return bestMatch;
    }

    public static Map<String, String> getAll() {
        return MAP;
    }
}