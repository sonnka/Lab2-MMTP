package ua.nure.mmtpr.lab2.db;

import ua.nure.mmtpr.lab2.model.Problem;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

public final class ScenarioDao {
    private final Database db;

    public ScenarioDao(Database db) {
        this.db = db;
    }

    public record ScenarioSummary(int id, String name, String unit, int resources, int works, Integer seriesOrder) {
    }

    public record ResourceRow(int id, int orderNo, String name, double capacity) {
    }

    public record WorkRow(int id, int orderNo, String name, double demand) {
    }

    public record ScenarioData(int id, String name, String description, String unit, Integer seriesOrder,
                               List<ResourceRow> resources, List<WorkRow> works,
                               double[][] costs, int[][] coefficientIds) {
        public Problem toProblem() {
            String[] rn = resources.stream().map(ResourceRow::name).toArray(String[]::new);
            double[] b = resources.stream().mapToDouble(ResourceRow::capacity).toArray();
            String[] wn = works.stream().map(WorkRow::name).toArray(String[]::new);
            double[] a = works.stream().mapToDouble(WorkRow::demand).toArray();
            return Problem.of(name, description, unit, rn, b, wn, a, costs);
        }

        public int[] resourceIds() {
            return resources.stream().mapToInt(ResourceRow::id).toArray();
        }

        public int[] workIds() {
            return works.stream().mapToInt(WorkRow::id).toArray();
        }
    }

    public List<ScenarioSummary> list() throws SQLException {
        String sql = "SELECT S.ID, S.NAME, S.UNIT, S.SERIES_ORDER, "
                + "(SELECT COUNT(*) FROM RESOURCES R WHERE R.SCENARIO_ID = S.ID), "
                + "(SELECT COUNT(*) FROM WORKS W WHERE W.SCENARIO_ID = S.ID) "
                + "FROM SCENARIOS S ORDER BY S.ID";
        List<ScenarioSummary> out = new ArrayList<>();
        try (Connection c = db.connect(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                int order = rs.getInt(4);
                Integer seriesOrder = rs.wasNull() ? null : order;
                out.add(new ScenarioSummary(rs.getInt(1), rs.getString(2), rs.getString(3),
                        rs.getInt(5), rs.getInt(6), seriesOrder));
            }
        }
        return out;
    }

    public ScenarioData get(int id) throws SQLException {
        try (Connection c = db.connect()) {
            return get(c, id);
        }
    }

    static ScenarioData get(Connection c, int id) throws SQLException {
        String name;
        String description;
        String unit;
        Integer seriesOrder;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT NAME, DESCRIPTION, UNIT, SERIES_ORDER FROM SCENARIOS WHERE ID = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new NotFoundException("Сценарій " + id + " не знайдено");
                }
                name = rs.getString(1);
                description = rs.getString(2);
                unit = rs.getString(3);
                int so = rs.getInt(4);
                seriesOrder = rs.wasNull() ? null : so;
            }
        }
        List<ResourceRow> resources = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT ID, ORDER_NO, NAME, CAPACITY FROM RESOURCES WHERE SCENARIO_ID = ? ORDER BY ORDER_NO, ID")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    resources.add(new ResourceRow(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getDouble(4)));
                }
            }
        }
        List<WorkRow> works = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT ID, ORDER_NO, NAME, DEMAND FROM WORKS WHERE SCENARIO_ID = ? ORDER BY ORDER_NO, ID")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    works.add(new WorkRow(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getDouble(4)));
                }
            }
        }
        int n = resources.size();
        int m = works.size();
        double[][] costs = new double[n][m];
        int[][] ids = new int[n][m];
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT MC.ID, MC.RESOURCE_ID, MC.WORK_ID, MC.COST FROM MATRIX_COEFFICIENTS MC "
                        + "JOIN RESOURCES R ON R.ID = MC.RESOURCE_ID WHERE R.SCENARIO_ID = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int i = indexOf(resources.stream().mapToInt(ResourceRow::id).toArray(), rs.getInt(2));
                    int j = indexOf(works.stream().mapToInt(WorkRow::id).toArray(), rs.getInt(3));
                    if (i >= 0 && j >= 0) {
                        ids[i][j] = rs.getInt(1);
                        costs[i][j] = rs.getDouble(4);
                    }
                }
            }
        }
        return new ScenarioData(id, name, description, unit, seriesOrder, resources, works, costs, ids);
    }

    public int insert(Problem p, Integer seriesOrder) throws SQLException {
        try (Connection c = db.connect()) {
            c.setAutoCommit(false);
            try {
                int id = insertScenario(c, p.getName(), p.getDescription(), p.getUnit(), seriesOrder);
                int[] rIds = new int[p.resourceCount()];
                int[] wIds = new int[p.workCount()];
                for (int i = 0; i < rIds.length; i++) {
                    rIds[i] = insertResource(c, id, i + 1, p.getResourceName(i), p.getCapacity(i));
                }
                for (int j = 0; j < wIds.length; j++) {
                    wIds[j] = insertWork(c, id, j + 1, p.getWorkName(j), p.getDemand(j));
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO MATRIX_COEFFICIENTS (RESOURCE_ID, WORK_ID, COST) VALUES (?, ?, ?)")) {
                    for (int i = 0; i < rIds.length; i++) {
                        for (int j = 0; j < wIds.length; j++) {
                            ps.setInt(1, rIds[i]);
                            ps.setInt(2, wIds[j]);
                            ps.setDouble(3, p.getCost(i, j));
                            ps.addBatch();
                        }
                    }
                    ps.executeBatch();
                }
                c.commit();
                return id;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public int create(String name, String description, String unit) throws SQLException {
        try (Connection c = db.connect()) {
            return insertScenario(c, name, description, unit, null);
        }
    }

    public void update(int id, String name, String description, String unit) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "UPDATE SCENARIOS SET NAME = ?, DESCRIPTION = ?, UNIT = ? WHERE ID = ?")) {
            ps.setString(1, name);
            ps.setString(2, description);
            ps.setString(3, unit);
            ps.setInt(4, id);
            requireOne(ps.executeUpdate(), "Сценарій " + id);
        }
    }

    public void delete(int id) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement("DELETE FROM SCENARIOS WHERE ID = ?")) {
            ps.setInt(1, id);
            requireOne(ps.executeUpdate(), "Сценарій " + id);
        }
    }

    public int addResource(int scenarioId, String name, double capacity) throws SQLException {
        try (Connection c = db.connect()) {
            c.setAutoCommit(false);
            try {
                get(c, scenarioId);
                int id = insertResource(c, scenarioId, nextOrder(c, "RESOURCES", scenarioId), name, capacity);
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO MATRIX_COEFFICIENTS (RESOURCE_ID, WORK_ID, COST) "
                                + "SELECT ?, W.ID, 0 FROM WORKS W WHERE W.SCENARIO_ID = ?")) {
                    ps.setInt(1, id);
                    ps.setInt(2, scenarioId);
                    ps.executeUpdate();
                }
                c.commit();
                return id;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public void updateResource(int id, String name, double capacity) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "UPDATE RESOURCES SET NAME = ?, CAPACITY = ? WHERE ID = ?")) {
            ps.setString(1, name);
            ps.setDouble(2, capacity);
            ps.setInt(3, id);
            requireOne(ps.executeUpdate(), "Ресурс " + id);
        }
    }

    public void deleteResource(int id) throws SQLException {
        deleteRow("RESOURCES", id, "Ресурс " + id);
    }

    public int addWork(int scenarioId, String name, double demand) throws SQLException {
        try (Connection c = db.connect()) {
            c.setAutoCommit(false);
            try {
                get(c, scenarioId);
                int id = insertWork(c, scenarioId, nextOrder(c, "WORKS", scenarioId), name, demand);
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO MATRIX_COEFFICIENTS (RESOURCE_ID, WORK_ID, COST) "
                                + "SELECT R.ID, ?, 0 FROM RESOURCES R WHERE R.SCENARIO_ID = ?")) {
                    ps.setInt(1, id);
                    ps.setInt(2, scenarioId);
                    ps.executeUpdate();
                }
                c.commit();
                return id;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    public void updateWork(int id, String name, double demand) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "UPDATE WORKS SET NAME = ?, DEMAND = ? WHERE ID = ?")) {
            ps.setString(1, name);
            ps.setDouble(2, demand);
            ps.setInt(3, id);
            requireOne(ps.executeUpdate(), "Робота " + id);
        }
    }

    public void deleteWork(int id) throws SQLException {
        deleteRow("WORKS", id, "Робота " + id);
    }

    public void updateCoefficient(int resourceId, int workId, double cost) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(
                "UPDATE MATRIX_COEFFICIENTS SET COST = ? WHERE RESOURCE_ID = ? AND WORK_ID = ?")) {
            ps.setDouble(1, cost);
            ps.setInt(2, resourceId);
            ps.setInt(3, workId);
            requireOne(ps.executeUpdate(), "Коефіцієнт (" + resourceId + ", " + workId + ")");
        }
    }

    private static int insertScenario(Connection c, String name, String description, String unit, Integer seriesOrder)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO SCENARIOS (NAME, DESCRIPTION, UNIT, SERIES_ORDER) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, description);
            ps.setString(3, unit);
            if (seriesOrder == null) {
                ps.setNull(4, Types.INTEGER);
            } else {
                ps.setInt(4, seriesOrder);
            }
            ps.executeUpdate();
            return generatedId(ps);
        }
    }

    private static int insertResource(Connection c, int scenarioId, int orderNo, String name, double capacity)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO RESOURCES (SCENARIO_ID, ORDER_NO, NAME, CAPACITY) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, scenarioId);
            ps.setInt(2, orderNo);
            ps.setString(3, name);
            ps.setDouble(4, capacity);
            ps.executeUpdate();
            return generatedId(ps);
        }
    }

    private static int insertWork(Connection c, int scenarioId, int orderNo, String name, double demand)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO WORKS (SCENARIO_ID, ORDER_NO, NAME, DEMAND) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, scenarioId);
            ps.setInt(2, orderNo);
            ps.setString(3, name);
            ps.setDouble(4, demand);
            ps.executeUpdate();
            return generatedId(ps);
        }
    }

    private static int nextOrder(Connection c, String table, int scenarioId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COALESCE(MAX(ORDER_NO), 0) + 1 FROM " + table + " WHERE SCENARIO_ID = ?")) {
            ps.setInt(1, scenarioId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private void deleteRow(String table, int id, String what) throws SQLException {
        try (Connection c = db.connect()) {
            c.setAutoCommit(false);
            try {
                int scenarioId;
                try (PreparedStatement ps = c.prepareStatement("SELECT SCENARIO_ID FROM " + table + " WHERE ID = ?")) {
                    ps.setInt(1, id);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new NotFoundException(what + " не знайдено");
                        }
                        scenarioId = rs.getInt(1);
                    }
                }
                try (PreparedStatement ps = c.prepareStatement("DELETE FROM " + table + " WHERE ID = ?")) {
                    ps.setInt(1, id);
                    ps.executeUpdate();
                }
                List<Integer> rest = new ArrayList<>();
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT ID FROM " + table + " WHERE SCENARIO_ID = ? ORDER BY ORDER_NO, ID")) {
                    ps.setInt(1, scenarioId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            rest.add(rs.getInt(1));
                        }
                    }
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE " + table + " SET ORDER_NO = ? WHERE ID = ?")) {
                    for (int k = 0; k < rest.size(); k++) {
                        ps.setInt(1, k + 1);
                        ps.setInt(2, rest.get(k));
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    static int generatedId(Statement st) throws SQLException {
        try (ResultSet rs = st.getGeneratedKeys()) {
            if (!rs.next()) {
                throw new SQLException("БД не повернула згенерований ключ");
            }
            return rs.getInt(1);
        }
    }

    private static void requireOne(int updated, String what) {
        if (updated == 0) {
            throw new NotFoundException(what + " не знайдено");
        }
    }

    private static int indexOf(int[] a, int v) {
        for (int k = 0; k < a.length; k++) {
            if (a[k] == v) {
                return k;
            }
        }
        return -1;
    }
}
