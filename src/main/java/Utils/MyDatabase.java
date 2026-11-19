package Utils;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class MyDatabase {

    // ── Change these to match your MySQL setup ──────────────
    private static final String URL      = "jdbc:mysql://localhost:3306/rabih2";
    private static final String USER     = "root";
    private static final String PASSWORD = "";
    // ────────────────────────────────────────────────────────

    private static MyDatabase instance;
    private Connection cnx;

    private MyDatabase() {
        try {
            cnx = DriverManager.getConnection(URL, USER, PASSWORD);
            System.out.println("Connexion à la base de données réussie.");
        } catch (SQLException e) {
            System.err.println("Erreur de connexion : " + e.getMessage());
        }
    }

    public static MyDatabase getInstance() {
        if (instance == null) {
            instance = new MyDatabase();
        }
        return instance;
    }

    public Connection getCnx() {
        return cnx;
    }
}