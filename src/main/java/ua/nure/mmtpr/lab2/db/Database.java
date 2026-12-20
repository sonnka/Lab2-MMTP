package ua.nure.mmtpr.lab2.db;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class Database {
    private final String url;

    public Database(Path dataDir) throws IOException {
        Files.createDirectories(dataDir);
        System.setProperty("derby.stream.error.file", dataDir.resolve("derby.log").toString());
        this.url = "jdbc:derby:" + dataDir.resolve("lab2db").toAbsolutePath() + ";create=true";
    }

    public Connection connect() throws SQLException {
        return DriverManager.getConnection(url);
    }

    public boolean initSchema() throws SQLException, IOException {
        try (Connection c = connect()) {
            try (ResultSet rs = c.getMetaData().getTables(null, "APP", "SCENARIOS", null)) {
                if (rs.next()) {
                    return false;
                }
            }
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                for (String sql : statements(readSchema())) {
                    st.execute(sql);
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
            return true;
        }
    }

    public void shutdown() {
        try {
            DriverManager.getConnection("jdbc:derby:;shutdown=true");
        } catch (SQLException expected) {
        }
    }

    static String readSchema() throws IOException {
        try (InputStream in = Database.class.getResourceAsStream("/db/schema.sql")) {
            if (in == null) {
                throw new IOException("Не знайдено ресурс /db/schema.sql");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static List<String> statements(String script) {
        StringBuilder clean = new StringBuilder();
        for (String line : script.split("\n")) {
            int comment = line.indexOf("--");
            clean.append(comment >= 0 ? line.substring(0, comment) : line).append('\n');
        }
        List<String> out = new ArrayList<>();
        for (String part : clean.toString().split(";")) {
            if (!part.isBlank()) {
                out.add(part.trim());
            }
        }
        return out;
    }
}
