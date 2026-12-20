package ua.nure.mmtpr.lab2.db;

import ua.nure.mmtpr.lab2.algo.GreedySolver;
import ua.nure.mmtpr.lab2.algo.SimplexSolver;
import ua.nure.mmtpr.lab2.experiment.ExperimentRow;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ExperimentDao {
    public static final String GREEDY = "GREEDY";
    public static final String SIMPLEX = "SIMPLEX";
    public static final String SOURCE_LAB1 = "LAB1";
    public static final String SOURCE_JAVA = "JAVA";

    private final Database db;

    public ExperimentDao(Database db) {
        this.db = db;
    }

    public record Run(int scenarioId, Integer seriesId, String method, String source, int variables, int constraints,
                      double objective, double timeSec, Integer runs, boolean feasible, Integer iterations,
                      double[][] x, int[][] stepNo, int[] resourceIds, int[] workIds) {
    }

    public record SeriesInfo(int id, int runs, int warmup, String simplexSource, double wObjective, String createdAt) {
    }

    public int save(Run r) throws SQLException {
        try (Connection c = db.connect()) {
            c.setAutoCommit(false);
            try {
                int id;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO EXPERIMENTS (SCENARIO_ID, SERIES_ID, METHOD, SOURCE, VAR_COUNT, CONSTR_COUNT, "
                                + "OBJECTIVE, TIME_SEC, RUNS, FEASIBLE, ITERATIONS) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, r.scenarioId());
                    setNullable(ps, 2, r.seriesId());
                    ps.setString(3, r.method());
                    ps.setString(4, r.source());
                    ps.setInt(5, r.variables());
                    ps.setInt(6, r.constraints());
                    ps.setDouble(7, r.objective());
                    ps.setDouble(8, r.timeSec());
                    setNullable(ps, 9, r.runs());
                    ps.setBoolean(10, r.feasible());
                    setNullable(ps, 11, r.iterations());
                    ps.executeUpdate();
                    id = ScenarioDao.generatedId(ps);
                }
                if (r.x() != null) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO SOLUTION_VALUES (EXPERIMENT_ID, RESOURCE_ID, WORK_ID, X_VALUE, STEP_NO) "
                                    + "VALUES (?, ?, ?, ?, ?)")) {
                        for (int i = 0; i < r.x().length; i++) {
                            for (int j = 0; j < r.x()[i].length; j++) {
                                ps.setInt(1, id);
                                ps.setInt(2, r.resourceIds()[i]);
                                ps.setInt(3, r.workIds()[j]);
                                ps.setDouble(4, Math.max(0, r.x()[i][j]));
                                setNullable(ps, 5, r.stepNo() == null ? null : r.stepNo()[i][j]);
                                ps.addBatch();
                            }
                        }
                        ps.executeBatch();
                    }
                }
                c.commit();
                return id;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public int createSeries(int runs, int warmup, String simplexSource, double wObjective) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO EXPERIMENT_SERIES (RUNS, WARMUP, SIMPLEX_SOURCE, W_OBJECTIVE) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, runs);
            ps.setInt(2, warmup);
            ps.setString(3, simplexSource);
            ps.setDouble(4, wObjective);
            ps.executeUpdate();
            return ScenarioDao.generatedId(ps);
        }
    }

    public void updateSeriesWeight(int seriesId, double wObjective) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "UPDATE EXPERIMENT_SERIES SET W_OBJECTIVE = ? WHERE ID = ?")) {
            ps.setDouble(1, wObjective);
            ps.setInt(2, seriesId);
            if (ps.executeUpdate() == 0) {
                throw new NotFoundException("Серію " + seriesId + " не знайдено");
            }
        }
    }

    public SeriesInfo series(int id) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "SELECT ID, RUNS, WARMUP, SIMPLEX_SOURCE, W_OBJECTIVE, CREATED_AT FROM EXPERIMENT_SERIES WHERE ID = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new NotFoundException("Серію " + id + " не знайдено");
                }
                return new SeriesInfo(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getString(4), rs.getDouble(5),
                        rs.getTimestamp(6).toString());
            }
        }
    }

    public List<SeriesInfo> listSeries() throws SQLException {
        List<SeriesInfo> out = new ArrayList<>();
        try (Connection c = db.connect(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT ID, RUNS, WARMUP, SIMPLEX_SOURCE, W_OBJECTIVE, CREATED_AT FROM EXPERIMENT_SERIES ORDER BY ID DESC")) {
            while (rs.next()) {
                out.add(new SeriesInfo(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getString(4), rs.getDouble(5),
                        rs.getTimestamp(6).toString()));
            }
        }
        return out;
    }

    public List<ExperimentRow> seriesRows(int seriesId) throws SQLException {
        SeriesInfo info = series(seriesId);
        List<ExperimentRow> rows = new ArrayList<>();
        try (Connection c = db.connect()) {
            String simplexSql = SOURCE_LAB1.equals(info.simplexSource())
                    ? "SELECT E.METHOD, S.NAME, E.VAR_COUNT, E.CONSTR_COUNT, E.OBJECTIVE, E.TIME_SEC, E.SOURCE "
                    + "FROM EXPERIMENTS E JOIN SCENARIOS S ON S.ID = E.SCENARIO_ID "
                    + "WHERE E.METHOD = 'SIMPLEX' AND E.SOURCE = 'LAB1' AND S.SERIES_ORDER IS NOT NULL "
                    + "AND E.ID = (SELECT MAX(E2.ID) FROM EXPERIMENTS E2 WHERE E2.SCENARIO_ID = E.SCENARIO_ID "
                    + "AND E2.METHOD = 'SIMPLEX' AND E2.SOURCE = 'LAB1') ORDER BY S.SERIES_ORDER"
                    : "SELECT E.METHOD, S.NAME, E.VAR_COUNT, E.CONSTR_COUNT, E.OBJECTIVE, E.TIME_SEC, E.SOURCE "
                    + "FROM EXPERIMENTS E JOIN SCENARIOS S ON S.ID = E.SCENARIO_ID "
                    + "WHERE E.SERIES_ID = ? AND E.METHOD = 'SIMPLEX' ORDER BY S.SERIES_ORDER";
            addRows(c, simplexSql, SOURCE_LAB1.equals(info.simplexSource()) ? null : seriesId, rows);
            addRows(c, "SELECT E.METHOD, S.NAME, E.VAR_COUNT, E.CONSTR_COUNT, E.OBJECTIVE, E.TIME_SEC, E.SOURCE "
                    + "FROM EXPERIMENTS E JOIN SCENARIOS S ON S.ID = E.SCENARIO_ID "
                    + "WHERE E.SERIES_ID = ? AND E.METHOD = 'GREEDY' ORDER BY S.SERIES_ORDER", seriesId, rows);
        }
        return rows;
    }

    private static void addRows(Connection c, String sql, Integer param, List<ExperimentRow> rows) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            if (param != null) {
                ps.setInt(1, param);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new ExperimentRow(rows.size() + 1, methodName(rs.getString(1)), rs.getString(2),
                            rs.getInt(3), rs.getInt(4), rs.getDouble(5), rs.getDouble(6), sourceName(rs.getString(7))));
                }
            }
        }
    }

    public List<Map<String, Object>> recent(int limit) throws SQLException {
        List<Map<String, Object>> out = new ArrayList<>();
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "SELECT E.ID, S.NAME, E.METHOD, E.SOURCE, E.OBJECTIVE, E.TIME_SEC, E.SERIES_ID, E.CREATED_AT "
                        + "FROM EXPERIMENTS E JOIN SCENARIOS S ON S.ID = E.SCENARIO_ID ORDER BY E.ID DESC "
                        + "FETCH FIRST " + Math.max(1, Math.min(limit, 500)) + " ROWS ONLY")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getInt(1));
                    m.put("scenario", rs.getString(2));
                    m.put("method", methodName(rs.getString(3)));
                    m.put("source", sourceName(rs.getString(4)));
                    m.put("objective", rs.getDouble(5));
                    m.put("timeSec", rs.getDouble(6));
                    int sid = rs.getInt(7);
                    m.put("seriesId", rs.wasNull() ? null : sid);
                    m.put("createdAt", rs.getTimestamp(8).toString());
                    out.add(m);
                }
            }
        }
        return out;
    }

    public static String methodName(String code) {
        return GREEDY.equals(code) ? GreedySolver.METHOD : SimplexSolver.METHOD;
    }

    public static String sourceName(String code) {
        return SOURCE_LAB1.equals(code) ? "ЛР № 1 (MS Excel Solver)" : "Java, ця програма";
    }

    private static void setNullable(PreparedStatement ps, int idx, Integer v) throws SQLException {
        if (v == null) {
            ps.setNull(idx, Types.INTEGER);
        } else {
            ps.setInt(idx, v);
        }
    }
}
