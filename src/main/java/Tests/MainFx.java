package Tests;


import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class MainFx extends Application {

    @Override
    public void start(Stage primaryStage) throws Exception {
        Parent root = FXMLLoader.load(
                getClass().getResource("/auth/Login.fxml")
        );

        Scene scene = new Scene(root);

        // Icône de l'application
        try {
            primaryStage.getIcons().add(
                    new javafx.scene.image.Image(
                            getClass().getResourceAsStream("/images/amen_log.png")
                    )
            );
        } catch (Exception ignored) {}

        primaryStage.setTitle("Amen Bank — Salle des Marchés");
        primaryStage.setScene(scene);
        primaryStage.setResizable(true);
        primaryStage.setMaximized(true);
        primaryStage.setMinWidth(1000);
        primaryStage.setMinHeight(650);

        // Transition de démarrage fluide
        root.setOpacity(0);
        primaryStage.show();

        javafx.animation.FadeTransition ft =
                new javafx.animation.FadeTransition(
                        javafx.util.Duration.millis(600), root);
        ft.setFromValue(0);
        ft.setToValue(1);
        ft.play();
    }



    public static void main(String[] args) {
        launch(args);
    }
}