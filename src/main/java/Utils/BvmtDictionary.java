package Utils;

import java.util.*;

/**
 * Dictionnaire statique complet — 75 titres cotés à la BVMT.
 * Source : Bulletin Officiel BVMT 09/07/2026 + composition_tunindex.pdf
 *
 * nomIlboursa = nom exact utilisé par ilboursa.com pour le matching des cours
 */
public class BvmtDictionary {

    public static class TitreBVMT {
        public final String isin;
        public final String mnemo;
        public final String nomBvmt;
        public final String nomIlboursa;
        public final String compartiment;
        public final String groupe;
        public final String mode;
        public final String secteurBvmt;
        public final long   nombreTitres;
        public final String flottant;
        public final String nominal;

        public TitreBVMT(String isin, String mnemo, String nomBvmt, String nomIlboursa,
                         String compartiment, String groupe, String mode,
                         String secteurBvmt, long nombreTitres,
                         String flottant, String nominal) {
            this.isin         = isin;
            this.mnemo        = mnemo;
            this.nomBvmt      = nomBvmt;
            this.nomIlboursa  = nomIlboursa;
            this.compartiment = compartiment;
            this.groupe       = groupe;
            this.mode         = mode;
            this.secteurBvmt  = secteurBvmt;
            this.nombreTitres = nombreTitres;
            this.flottant     = flottant;
            this.nominal      = nominal;
        }

        @Override
        public String toString() {
            return mnemo + " — " + nomBvmt + " [" + isin + "]";
        }
    }

    private static final List<TitreBVMT>        LIST          = new ArrayList<>();
    private static final Map<String, TitreBVMT> BY_ISIN       = new HashMap<>();
    private static final Map<String, TitreBVMT> BY_MNEMO      = new HashMap<>();
    private static final Map<String, TitreBVMT> BY_NOM        = new HashMap<>();
    private static final Map<String, TitreBVMT> BY_NOM_ILB    = new HashMap<>();

    static {
        add("TN0003400058","AB","AMEN BANK","AMEN BANK","A","11","Continu","BANQUES",34920000L,"30%","5,000");
        add("TN0007500010","AETEC","AETECH","AETECH","B","99","Fixing","TECHNOLOGIE",0L,"","1,000");
        add("TN0002300358","AL","AIR LIQUIDE TSIE","AIR LIQUIDE TUNISIE","B","99","Fixing","CHIMIE",0L,"","25,000");
        add("TN0003800703","ALKIM","ALKIMIA","SOCIETE CHIMIQUE ALKIMIA","B","99","Fixing","CHIMIE",0L,"","10,000");
        add("TNDKJ8O68X14","AMV","ASSU MAGHREBIA VIE","MAGHREBIA VIE","B","11","Continu","ASSURANCE",25000000L,"20%","1,000");
        add("TN0007300015","ARTES","ARTES","ARTES","A","11","Continu","DISTRIBUTION",38250000L,"10%","1,000");
        add("TN0007140015","ASSAD","ASSAD","ASSAD","B","99","Fixing","AUTOMOBILES ET EQUIPEMENTIERS",0L,"","1,000");
        add("TN0007830011","ASSMA","ASSUR MAGHREBIA","ASSURANCES MAGHREBIA","A","11","Continu","ASSURANCE",4500000L,"10%","10,000");
        add("TN0003000452","AST","ASTREE","ASTREE","A","12","Fixing","ASSURANCE",6000000L,"10%","5,000");
        add("TN0003600350","ATB","ATB","ARAB TUNISIAN BANK","A","11","Continu","BANQUES",100000000L,"30%","1,000");
        add("TN0004700100","ATL","ATL","ARAB TUNISIAN LEASE","B","11","Continu","SERVICES FINANCIERS",32500000L,"30%","1,000");
        add("TN0001900604","BH","BH BANK","BH BANK","A","11","Continu","BANQUES",47600000L,"20%","5,000");
        add("TN0006550016","BHASS","BH ASSURANCE","BH ASSURANCE","B","12","Fixing","ASSURANCE",2660000L,"10%","5,000");
        add("TN0006720049","BHL","BH LEASING","BH LEASING","B","12","Fixing","SERVICES FINANCIERS",7000000L,"20%","5,000");
        add("TN0001800457","BIAT","BIAT","BIAT","A","11","Continu","BANQUES",40800000L,"30%","5,000");
        add("TN0007580012","BL","BEST LEASE","BEST LEASE","B","12","Fixing","SERVICES FINANCIERS",30000000L,"10%","1,000");
        add("TN0003100609","BNA","BNA","BANQUE NATIONALE AGRICOLE","A","11","Continu","BANQUES",64000000L,"40%","5,000");
        add("TN0007680010","BNASS","BNA ASSURANCES","BNA ASSURANCES","A","11","Continu","ASSURANCE",87391790L,"30%","1,000");
        add("TN0002200053","BT","BT","BANQUE DE TUNISIE","A","11","Continu","BANQUES",270000000L,"50%","1,000");
        add("TN0001300557","BTE","BTE (ADP)","BTE (ADP)","B","12","Fixing","BANQUES",1000000L,"100%","20,000");
        add("TN0007400013","CC","CARTHAGE CEMENT","CARTHAGE CEMENT","A","11","Continu","BATIMENT ET MATERIAUX DE CONSTRUCTION",343624940L,"30%","1,000");
        add("TN0007590011","CELL","CELLCOM","CELLCOM","B","11","Continu","DISTRIBUTION",4461532L,"30%","1,000");
        add("TN0004200853","CIL","CIL","CIL","B","11","Continu","SERVICES FINANCIERS",7000000L,"20%","5,000");
        add("TN0007550015","CITY","CITY CARS","CITY CARS","A","11","Continu","DISTRIBUTION",18000000L,"20%","1,000");
        add("TN0007670011","DH","DELICE HOLDING","DELICE HOLDING","A","11","Continu","AGRO ALIMENTAIRE ET BOISSONS",109814524L,"20%","5,000");
        add("TN0007570013","ECYCL","EURO-CYCLES","EURO-CYCLES","B","11","Continu","PRODUITS MENAGERS ET DE SOIN PERSONNEL",9801000L,"30%","1,000");
        add("TN0007310139","HL","HANNIBAL LEASE","HANNIBAL LEASE","B","12","Fixing","SERVICES FINANCIERS",11000000L,"30%","5,000");
        add("TN0003200755","ICF","ICF","ICF","B","11","Continu","CHIMIE",2100000L,"20%","10,000");
        add("TN0007510019","LNDOR","LAND OR","LAND'OR","B","11","Continu","AGRO ALIMENTAIRE ET BOISSONS",13784285L,"20%","1,000");
        add("TN0006440010","MAG","MAGASIN GENERAL","MAGASIN GENERAL","B","12","Fixing","DISTRIBUTION",15777070L,"10%","1,000");
        add("TN0006580013","MGR","SOTUMAG","SOTUMAG","B","11","Continu","DISTRIBUTION",13200000L,"10%","1,000");
        add("TN0001000108","MNP","MONOPRIX","MONOPRIX","B","12","Fixing","DISTRIBUTION",25345736L,"20%","2,000");
        add("TN0007620016","MPBS","MPBS","MPBS","B","11","Continu","BATIMENT ET MATERIAUX DE CONSTRUCTION",20668860L,"30%","1,000");
        add("TN0007410012","NAKL","ENNAKL AUTOMOBILES","ENNAKL AUTOMOBILES","A","11","Continu","DISTRIBUTION",30000000L,"10%","1,000");
        add("TN0007540016","NBL","NEW BODY LINE","NEW BODY LINE","B","11","Continu","PRODUITS MENAGERS ET DE SOIN PERSONNEL",4250400L,"40%","1,000");
        add("TN0007530017","OTH","ONE TECH HOLDING","ONE TECH","A","11","Continu","BIENS ET SERVICES INDUSTRIELS",80400000L,"30%","1,000");
        add("TN0005700018","PGH","POULINA GP HOLDING","POULINA GROUP HOLDING","A","11","Continu","AGRO ALIMENTAIRE ET BOISSONS",180003600L,"10%","1,000");
        add("TN0007700016","PLAST","OFFICEPLAST","OFFICE PLAST","B","11","Continu","PRODUITS MENAGERS ET DE SOIN PERSONNEL",14662164L,"10%","1,000");        add("TN0002500650","PLTU","PLAC. TSIE-SICAF","PLACEMENTS DE TUNISIE - SICAF","B","12","Fixing","SERVICES FINANCIERS",1000000L,"20%","10,000");
        add("TN0007610017","SAH","SAH","SAH","A","11","Continu","PRODUITS MENAGERS ET DE SOIN PERSONNEL",84015979L,"30%","1,000");
        add("TN0007740012","SAM","ATELIER MEUBLE INT","MEUBLES INTERIEURS","B","11","Continu","PRODUITS MENAGERS ET DE SOIN PERSONNEL",6085083L,"50%","1,000");
        add("TN0007350010","SCB","CIMENTS DE BIZERTE","CIMENTS DE BIZERTE","B","12","Fixing","BATIMENT ET MATERIAUX DE CONSTRUCTION",44047290L,"20%","1,000");
        add("TN0001100254","SFBT","SFBT","SFBT","A","11","Continu","AGRO ALIMENTAIRE ET BOISSONS",268125000L,"20%","1,000");
        add("TN0006590012","SIAME","SIAME","SIAME","B","11","Continu","BIENS ET SERVICES INDUSTRIELS",15444000L,"30%","1,000");
        add("TN0004000055","SIMPA","SIMPAR","SIMPAR","B","12","Fixing","BATIMENT ET MATERIAUX DE CONSTRUCTION",1100000L,"20%","5,000");
        add("TN0006670012","SIPHA","SIPHAT","SIPHAT","B","99","Fixing","INDUSTRIES PHARMACEUTIQUES",0L,"","5,000");
        add("TN0007180011","SITS","SITS","SITS","B","12","Fixing","BATIMENT ET MATERIAUX DE CONSTRUCTION",15600000L,"10%","1,000");
        add("TNQPQXRODTH8","SMART","SMART TUNISIE","SMART TUNISIE","B","11","Continu","DISTRIBUTION",10123443L,"20%","5,000");
        add("TN0007730013","SMD","SANIMED","SANIMED","B","99","Fixing","BATIMENT ET MATERIAUX DE CONSTRUCTION",0L,"","1,335");
        add("TN0007210016","SOKNA","ESSOUKNA","ESSOUKNA","B","11","Continu","BATIMENT ET MATERIAUX DE CONSTRUCTION",5050500L,"30%","1,000");
        add("TN0006780019","SOMOC","SOMOCER","SOMOCER","B","99","Fixing","BATIMENT ET MATERIAUX DE CONSTRUCTION",0L,"","1,000");
        add("TN0007600018","SOTEM","SOTEMAIL","SOTEMAIL","B","99","Fixing","BATIMENT ET MATERIAUX DE CONSTRUCTION",0L,"","1,000");
        add("TN0006530018","SOTET","SOTETEL","SOTETEL","B","11","Continu","TELECOMMUNICATIONS",4636800L,"70%","5,000");
        add("TN0006560015","SOTUV","SOTUVER","SOTUVER","A","11","Continu","BIENS ET SERVICES INDUSTRIELS",39254475L,"20%","1,000");
        add("TN0001400704","SPDIT","SPDIT - SICAF","SPDIT - SICAF","A","11","Continu","SERVICES FINANCIERS",28000000L,"10%","1,000");
        add("TNNGTFLC2986","STA","STA","STA","B","11","Continu","DISTRIBUTION",2000000L,"20%","10,000");
        add("TN0006060016","STAR","STAR","STAR","A","11","Continu","ASSURANCE",10000003L,"20%","5,000");
        add("TN0002600955","STB","STB","STB BANK","A","11","Continu","BANQUES",155375000L,"20%","5,000");
        add("TN0005030010","STIP","STIP","STIP","B","99","Fixing","AUTOMOBILES ET EQUIPEMENTIERS",0L,"","3,000");
        add("TN0007630015","STPAP","SOTIPAPIER","SOTIPAPIER","B","11","Continu","MATIERES PREMIERES",28184091L,"20%","1,090");
        add("TN0006660013","STPIL","SOTRAPIL","SOTRAPIL","B","11","Continu","PETROLE ET GAZ",4138200L,"30%","5,000");
        add("TN0001200401","TAIR","TUNISAIR","TUNISAIR","B","99","Fixing","VOYAGE ET LOISIRS",0L,"","1,000");
        add("TN0007650013","TGH","TAWASOL GP HOLDING","TAWASOL","B","99","Fixing","TELECOMMUNICATIONS",0L,"","1,000");
        add("TN0004100202","TINV","TUNINVEST-SICAR","TUNINVEST - SICAR","B","12","Fixing","SERVICES FINANCIERS",966000L,"60%","1,000");
        add("TN0001600154","TJARI","ATTIJARI BANK","ATTIJARI BANK","A","11","Continu","BANQUES",50000000L,"30%","5,000");
        add("TN0006610018","TJL","ATTIJARI LEASING","ATTIJARI LEASING","B","11","Continu","SERVICES FINANCIERS",2750000L,"10%","10,000");
        add("TN0007440019","TLNET","TELNET HOLDING","TELNET HOLDING","B","11","Continu","TECHNOLOGIE",12130800L,"50%","1,000");
        add("TN0002100907","TLS","TUNISIE LEASING F","TUNISIE LEASING & FACTORING","A","11","Continu","SERVICES FINANCIERS",10800000L,"20%","5,000");
        add("TN0007270010","TPR","TPR","TPR","A","11","Continu","MATIERES PREMIERES",50000000L,"20%","1,000");
        add("TN0007380017","TRE","TUNIS RE","TUNIS RE","B","12","Fixing","ASSURANCE",20000000L,"20%","5,000");
        add("TN0007690019","UADH","UADH","UADH","B","99","Fixing","DISTRIBUTION",0L,"","1,000");
        add("TN0002400505","UBCI","UBCI","UBCI","A","12","Fixing","BANQUES",20001529L,"20%","5,000");
        add("TN0003900107","UIB","UIB","UIB","A","11","Continu","BANQUES",32560000L,"20%","5,000");
        add("TN0007720014","UMED","UNIMED","UNIMED","A","11","Continu","SANTE",32000000L,"30%","1,000");
        add("TN0007200017","WIFAK","WIFACK INT BANK","WIFAK INT BANK","A","12","Fixing","BANQUES",30000000L,"10%","5,000");
    }

    private static void add(String isin, String mnemo, String nomBvmt, String nomIlboursa,
                            String compartiment, String groupe, String mode,
                            String secteurBvmt, long nombreTitres,
                            String flottant, String nominal) {
        TitreBVMT t = new TitreBVMT(isin, mnemo, nomBvmt, nomIlboursa,
                compartiment, groupe, mode, secteurBvmt, nombreTitres, flottant, nominal);
        LIST.add(t);
        BY_ISIN.put(isin.toUpperCase(), t);
        BY_MNEMO.put(mnemo.toUpperCase(), t);
        BY_NOM.put(nomBvmt.toUpperCase(), t);
        if (nomIlboursa != null && !nomIlboursa.isBlank())
            BY_NOM_ILB.put(nomIlboursa.toUpperCase(), t);
    }

    // ── API ───────────────────────────────────────────────────────────────

    public static List<TitreBVMT> getAllTitres() {
        return Collections.unmodifiableList(LIST);
    }

    public static TitreBVMT getByIsin(String isin) {
        return isin == null ? null : BY_ISIN.get(isin.trim().toUpperCase());
    }

    public static TitreBVMT getByMnemo(String mnemo) {
        return mnemo == null ? null : BY_MNEMO.get(mnemo.trim().toUpperCase());
    }

    public static TitreBVMT getByNomIlboursa(String nom) {
        return nom == null ? null : BY_NOM_ILB.get(nom.trim().toUpperCase());
    }

    public static TitreBVMT getByNomApprox(String nom) {
        if (nom == null) return null;
        String key = nom.trim().toUpperCase();
        if (BY_NOM_ILB.containsKey(key)) return BY_NOM_ILB.get(key);
        if (BY_NOM.containsKey(key))     return BY_NOM.get(key);
        if (BY_MNEMO.containsKey(key))   return BY_MNEMO.get(key);
        if (BY_ISIN.containsKey(key))    return BY_ISIN.get(key);
        for (Map.Entry<String, TitreBVMT> e : BY_NOM_ILB.entrySet())
            if (e.getKey().contains(key) || key.contains(e.getKey()))
                return e.getValue();
        for (Map.Entry<String, TitreBVMT> e : BY_NOM.entrySet())
            if (e.getKey().contains(key) || key.contains(e.getKey()))
                return e.getValue();
        return null;
    }

    public static List<TitreBVMT> getByGroupe(String groupe) {
        List<TitreBVMT> r = new ArrayList<>();
        for (TitreBVMT t : LIST) if (groupe.equals(t.groupe)) r.add(t);
        return r;
    }

    public static int size() { return LIST.size(); }
}