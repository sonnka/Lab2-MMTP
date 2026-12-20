package ua.nure.mmtpr.lab2.db;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class DbInspector {
    public static final List<String> TABLES = List.of("SCENARIOS", "RESOURCES", "WORKS", "MATRIX_COEFFICIENTS",
            "EXPERIMENT_SERIES", "EXPERIMENTS", "SOLUTION_VALUES");
    private static final int MAX_ROWS = 300;

    private final Database db;

    public DbInspector(Database db) {
        this.db = db;
    }

    public Map<String, Object> overview() throws SQLException {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> tables = new ArrayList<>();
        List<Map<String, Object>> fks = new ArrayList<>();
        try (Connection c = db.connect(); Statement st = c.createStatement()) {
            DatabaseMetaData md = c.getMetaData();
            for (String t : TABLES) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", t);
                try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + t)) {
                    rs.next();
                    m.put("rows", rs.getInt(1));
                }
                tables.add(m);
                try (ResultSet rs = md.getImportedKeys(null, "APP", t)) {
                    while (rs.next()) {
                        Map<String, Object> fk = new LinkedHashMap<>();
                        fk.put("name", rs.getString("FK_NAME"));
                        fk.put("from", t + "." + rs.getString("FKCOLUMN_NAME"));
                        fk.put("to", rs.getString("PKTABLE_NAME") + "." + rs.getString("PKCOLUMN_NAME"));
                        fk.put("onDelete", rs.getShort("DELETE_RULE") == DatabaseMetaData.importedKeyCascade
                                ? "CASCADE" : "NO ACTION");
                        fks.add(fk);
                    }
                }
            }
        }
        out.put("tables", tables);
        out.put("foreignKeys", fks);
        return out;
    }

    public Map<String, Object> table(String name) throws SQLException {
        String t = name.toUpperCase(Locale.ROOT);
        if (!TABLES.contains(t)) {
            throw new IllegalArgumentException("Невідома таблиця: " + name);
        }
        return select("SELECT * FROM " + t + " ORDER BY ID");
    }

    public Map<String, Object> select(String sql) throws SQLException {
        String q = sql.trim();
        while (q.endsWith(";")) {
            q = q.substring(0, q.length() - 1).trim();
        }
        String head = q.toUpperCase(Locale.ROOT);
        if (!(head.startsWith("SELECT") || head.startsWith("VALUES")) || q.contains(";")) {
            throw new IllegalArgumentException("Дозволено лише один запит SELECT");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        try (Connection c = db.connect()) {
            c.setReadOnly(true);
            try (Statement st = c.createStatement()) {
                st.setMaxRows(MAX_ROWS);
                try (ResultSet rs = st.executeQuery(q)) {
                    ResultSetMetaData md = rs.getMetaData();
                    List<String> cols = new ArrayList<>();
                    for (int k = 1; k <= md.getColumnCount(); k++) {
                        cols.add(md.getColumnLabel(k));
                    }
                    List<List<Object>> rows = new ArrayList<>();
                    while (rs.next()) {
                        List<Object> row = new ArrayList<>();
                        for (int k = 1; k <= cols.size(); k++) {
                            Object v = rs.getObject(k);
                            row.add(v instanceof Number || v instanceof Boolean || v == null ? v : v.toString());
                        }
                        rows.add(row);
                    }
                    out.put("columns", cols);
                    out.put("rows", rows);
                }
            }
        }
        return out;
    }
}
