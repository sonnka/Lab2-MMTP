package ua.nure.mmtpr.lab2.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import ua.nure.mmtpr.lab2.data.Json;
import ua.nure.mmtpr.lab2.db.DbInspector;
import ua.nure.mmtpr.lab2.db.ExperimentDao;
import ua.nure.mmtpr.lab2.db.NotFoundException;
import ua.nure.mmtpr.lab2.db.ScenarioDao;
import ua.nure.mmtpr.lab2.model.Problem;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class WebServer {
    private static final Pattern ID = Pattern.compile("/(\\d+)");

    private final ScenarioDao scenarios;
    private final ExperimentDao experiments;
    private final DbInspector inspector;
    private final LabService service;
    private HttpServer server;

    public WebServer(ScenarioDao scenarios, ExperimentDao experiments, DbInspector inspector, LabService service) {
        this.scenarios = scenarios;
        this.experiments = experiments;
        this.inspector = inspector;
        this.service = service;
    }

    public void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        try {
            if (path.startsWith("/api/")) {
                Object result = api(ex.getRequestMethod(), path.substring(4), query(ex), body(ex));
                send(ex, 200, "application/json; charset=utf-8", Json.stringify(result).getBytes(StandardCharsets.UTF_8));
            } else {
                serveStatic(ex, path);
            }
        } catch (NotFoundException e) {
            sendError(ex, 404, e.getMessage());
        } catch (IllegalArgumentException | ClassCastException e) {
            sendError(ex, 400, e.getMessage());
        } catch (SQLException e) {
            boolean integrity = e.getSQLState() != null && e.getSQLState().startsWith("23");
            sendError(ex, integrity ? 400 : 500, (integrity ? "Порушено обмеження цілісності БД: " : "Помилка БД: ")
                    + e.getMessage());
        } catch (Exception e) {
            sendError(ex, 500, e.toString());
        } finally {
            ex.close();
        }
    }

    @SuppressWarnings("unchecked")
    private Object api(String method, String path, Map<String, String> q, Map<String, Object> body) throws Exception {
        Matcher m;
        if (path.equals("/scenarios")) {
            if (method.equals("GET")) {
                return scenarios.list();
            }
            if (method.equals("POST")) {
                return Map.of("id", scenarios.create(str(body, "name"), opt(body, "description"), opt(body, "unit")));
            }
        }
        if ((m = match("/scenarios" + ID + "$", path)) != null) {
            int id = id(m);
            switch (method) {
                case "GET":
                    return scenarioJson(scenarios.get(id));
                case "PUT":
                    scenarios.update(id, str(body, "name"), opt(body, "description"), opt(body, "unit"));
                    return scenarioJson(scenarios.get(id));
                case "DELETE":
                    scenarios.delete(id);
                    return Map.of("deleted", id);
                default:
                    break;
            }
        }
        if ((m = match("/scenarios" + ID + "/resources$", path)) != null && method.equals("POST")) {
            return Map.of("id", scenarios.addResource(id(m), str(body, "name"), num(body, "capacity")));
        }
        if ((m = match("/resources" + ID + "$", path)) != null) {
            if (method.equals("PUT")) {
                scenarios.updateResource(id(m), str(body, "name"), num(body, "capacity"));
                return Map.of("updated", id(m));
            }
            if (method.equals("DELETE")) {
                scenarios.deleteResource(id(m));
                return Map.of("deleted", id(m));
            }
        }
        if ((m = match("/scenarios" + ID + "/works$", path)) != null && method.equals("POST")) {
            return Map.of("id", scenarios.addWork(id(m), str(body, "name"), num(body, "demand")));
        }
        if ((m = match("/works" + ID + "$", path)) != null) {
            if (method.equals("PUT")) {
                scenarios.updateWork(id(m), str(body, "name"), num(body, "demand"));
                return Map.of("updated", id(m));
            }
            if (method.equals("DELETE")) {
                scenarios.deleteWork(id(m));
                return Map.of("deleted", id(m));
            }
        }
        if (path.equals("/coefficients") && method.equals("PUT")) {
            scenarios.updateCoefficient((int) num(body, "resourceId"), (int) num(body, "workId"), num(body, "cost"));
            return Map.of("updated", true);
        }
        if ((m = match("/scenarios" + ID + "/greedy$", path)) != null && method.equals("POST")) {
            return service.greedy(id(m));
        }
        if ((m = match("/scenarios" + ID + "/simplex$", path)) != null && method.equals("POST")) {
            return service.simplex(id(m));
        }
        if ((m = match("/scenarios" + ID + "/objective$", path)) != null && method.equals("POST")) {
            List<Object> rows = (List<Object>) body.get("x");
            if (rows == null) {
                throw new IllegalArgumentException("Не задано план x");
            }
            double[][] x = new double[rows.size()][];
            for (int i = 0; i < x.length; i++) {
                List<Object> r = (List<Object>) rows.get(i);
                x[i] = new double[r.size()];
                for (int j = 0; j < x[i].length; j++) {
                    x[i][j] = ((Number) r.get(j)).doubleValue();
                }
            }
            return service.objective(id(m), x);
        }
        if (path.equals("/series")) {
            if (method.equals("GET")) {
                return experiments.listSeries();
            }
            if (method.equals("POST")) {
                int runs = (int) num(body, "runs");
                int warmup = (int) num(body, "warmup");
                double w = num(body, "wObjective");
                if (runs < 1 || runs > 10_000_000 || warmup < 0 || w < 0 || w > 1) {
                    throw new IllegalArgumentException("Некоректні параметри серії");
                }
                return service.runSeries(runs, warmup, str(body, "simplexSource"), w);
            }
        }
        if ((m = match("/series" + ID + "$", path)) != null && method.equals("GET")) {
            return service.evaluateSeries(id(m), q.containsKey("w") ? Double.valueOf(q.get("w")) : null);
        }
        if (path.equals("/experiments") && method.equals("GET")) {
            return experiments.recent(q.containsKey("limit") ? Integer.parseInt(q.get("limit")) : 50);
        }
        if (path.equals("/db") && method.equals("GET")) {
            return inspector.overview();
        }
        if ((m = match("/db/tables/([A-Za-z_]+)$", path)) != null && method.equals("GET")) {
            return inspector.table(m.group(1));
        }
        if (path.equals("/db/query") && method.equals("POST")) {
            return inspector.select(str(body, "sql"));
        }
        throw new NotFoundException("Невідомий запит: " + method + " " + path);
    }

    private static Map<String, Object> scenarioJson(ScenarioDao.ScenarioData d) {
        Problem p = d.toProblem();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", d.id());
        out.put("name", d.name());
        out.put("description", d.description());
        out.put("unit", d.unit());
        out.put("seriesOrder", d.seriesOrder());
        out.put("resources", d.resources());
        out.put("works", d.works());
        out.put("costs", d.costs());
        out.put("coefficientIds", d.coefficientIds());
        out.put("variables", p.variableCount());
        out.put("constraints", p.constraintCount());
        out.put("totalCapacity", p.totalCapacity());
        out.put("totalDemand", p.totalDemand());
        out.put("model", p.resourceCount() > 0 && p.workCount() > 0 ? p.modelText() : "");
        out.put("errors", p.validate());
        return out;
    }

    private void serveStatic(HttpExchange ex, String path) throws IOException {
        String file = path.equals("/") ? "/index.html" : path;
        if (file.contains("..")) {
            sendError(ex, 400, "Некоректний шлях");
            return;
        }
        try (InputStream in = WebServer.class.getResourceAsStream("/static" + file)) {
            if (in == null) {
                sendError(ex, 404, "Файл не знайдено: " + file);
                return;
            }
            send(ex, 200, contentType(file), in.readAllBytes());
        }
    }

    private static String contentType(String file) {
        if (file.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (file.endsWith(".js")) {
            return "text/javascript; charset=utf-8";
        }
        if (file.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (file.endsWith(".svg")) {
            return "image/svg+xml";
        }
        return "application/octet-stream";
    }

    private static void send(HttpExchange ex, int status, String type, byte[] data) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, data.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(data);
        }
    }

    private static void sendError(HttpExchange ex, int status, String message) throws IOException {
        byte[] data = Json.stringify(Map.of("error", message == null ? "Помилка" : message))
                .getBytes(StandardCharsets.UTF_8);
        send(ex, status, "application/json; charset=utf-8", data);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        byte[] raw = ex.getRequestBody().readAllBytes();
        if (raw.length == 0) {
            return Map.of();
        }
        Object parsed = Json.parse(new String(raw, StandardCharsets.UTF_8));
        if (!(parsed instanceof Map)) {
            throw new IllegalArgumentException("Очікувався JSON-об'єкт");
        }
        return (Map<String, Object>) parsed;
    }

    private static Map<String, String> query(HttpExchange ex) {
        Map<String, String> out = new LinkedHashMap<>();
        String q = ex.getRequestURI().getRawQuery();
        if (q != null) {
            for (String part : q.split("&")) {
                int eq = part.indexOf('=');
                if (eq > 0) {
                    out.put(URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8),
                            URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
                }
            }
        }
        return out;
    }

    private static Matcher match(String regex, String path) {
        Matcher m = Pattern.compile("^" + regex).matcher(path);
        return m.find() ? m : null;
    }

    private static int id(Matcher m) {
        return Integer.parseInt(m.group(1));
    }

    private static String str(Map<String, Object> body, String key) {
        Object v = body.get(key);
        if (v == null || v.toString().isBlank()) {
            throw new IllegalArgumentException("Поле «" + key + "» обов'язкове");
        }
        return v.toString().trim();
    }

    private static String opt(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? "" : v.toString();
    }

    private static double num(Map<String, Object> body, String key) {
        Object v = body.get(key);
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.trim().replace(',', '.'));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Поле «" + key + "» має бути числом");
            }
        }
        throw new IllegalArgumentException("Поле «" + key + "» має бути числом");
    }
}
