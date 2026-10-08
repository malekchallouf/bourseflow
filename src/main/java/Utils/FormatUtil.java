package Utils;

public class FormatUtil {

    public static String montant(double valeur) {
        return String.format(java.util.Locale.FRENCH, "%,.3f", valeur)
                .replace('\u00A0', ' ')
                .replace(',', '.');
    }

    public static String montantSigne(double valeur) {
        return String.format(java.util.Locale.FRENCH, "%+,.3f", valeur)
                .replace('\u00A0', ' ')
                .replace(',', '.');
    }

    public static String entier(long valeur) {
        return String.format(java.util.Locale.FRENCH, "%,d", valeur)
                .replace('\u00A0', ' ');
    }
}