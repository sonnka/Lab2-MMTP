package ua.nure.mmtpr.lab2;

import ua.nure.mmtpr.lab2.db.Database;
import ua.nure.mmtpr.lab2.db.DbInspector;
import ua.nure.mmtpr.lab2.db.ExperimentDao;
import ua.nure.mmtpr.lab2.db.ScenarioDao;
import ua.nure.mmtpr.lab2.db.Seeder;
import ua.nure.mmtpr.lab2.web.LabService;
import ua.nure.mmtpr.lab2.web.WebServer;

import java.awt.Desktop;
import java.net.URI;
import java.nio.file.Path;

public final class App {
    private App() {
    }

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        Path dataDir = Path.of(System.getProperty("lab2.data", "data"));

        Database db = new Database(dataDir);
        boolean created = db.initSchema();
        ScenarioDao scenarios = new ScenarioDao(db);
        ExperimentDao experiments = new ExperimentDao(db);
        boolean seeded = new Seeder(scenarios, experiments).seedIfEmpty();

        WebServer server = new WebServer(scenarios, experiments, new DbInspector(db),
                new LabService(scenarios, experiments));
        server.start(port);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop();
            db.shutdown();
        }));

        String url = "http://localhost:" + port + "/";
        System.out.println("БД: " + dataDir.toAbsolutePath().resolve("lab2db")
                + (created ? " (створено схему)" : "") + (seeded ? " (додано початкові дані)" : ""));
        System.out.println("Застосунок запущено: " + url);
        System.out.println("Для завершення натисніть Ctrl+C.");
        if (!Boolean.getBoolean("lab2.noBrowser")) {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(URI.create(url));
                }
            } catch (Exception | Error ignored) {
            }
        }
    }
}
