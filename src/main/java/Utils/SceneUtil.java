package Utils;


import javafx.event.ActionEvent;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class SceneUtil {

    public static void switchScene(ActionEvent event, String fxmlPath, String title) {
        try {
            FXMLLoader loader = new FXMLLoader(
                    SceneUtil.class.getResource(fxmlPath)
            );
            Parent root = loader.load();
            Stage stage = (Stage) ((Node) event.getSource()).getScene().getWindow();

            stage.setScene(new Scene(root));
            stage.setTitle(title);
            stage.show();

            // Forcer le plein écran APRÈS l'affichage
            javafx.application.Platform.runLater(() -> {
                stage.setMaximized(false); // reset d'abord
                stage.setMaximized(true);  // puis maximiser
            });

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}