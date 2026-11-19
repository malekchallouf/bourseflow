package Export;

import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.transform.Transform;

import java.awt.image.BufferedImage;

/** Utilitaires communs aux exports. */
public final class ExportUtil {

    private ExportUtil() {}

    /**
     * Capture un nœud JavaFX (par exemple la courbe) en image, à l'échelle
     * donnée (2 = deux fois la résolution écran, net à l'impression).
     * Conversion faite à la main : aucune dépendance à javafx-swing.
     * À appeler sur le thread JavaFX. Renvoie null si le nœud n'est pas affiché.
     */
    public static BufferedImage capturer(Node noeud, double echelle) {
        if (noeud == null || noeud.getScene() == null || !noeud.isVisible()
                || noeud.getBoundsInLocal().getWidth() <= 0 || noeud.getBoundsInLocal().getHeight() <= 0) {
            return null;
        }
        SnapshotParameters params = new SnapshotParameters();
        params.setFill(Color.WHITE);
        params.setTransform(Transform.scale(echelle, echelle));
        WritableImage img = noeud.snapshot(params, null);

        int w = (int) img.getWidth(), h = (int) img.getHeight();
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        PixelReader pr = img.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                bi.setRGB(x, y, pr.getArgb(x, y));
            }
        }
        return bi;
    }
}
