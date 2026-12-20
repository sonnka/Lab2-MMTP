package ua.nure.mmtpr.lab2.web;

import ua.nure.mmtpr.lab2.algo.Benchmark;
import ua.nure.mmtpr.lab2.algo.GreedySolver;
import ua.nure.mmtpr.lab2.algo.SimplexSolver;
import ua.nure.mmtpr.lab2.db.ExperimentDao;
import ua.nure.mmtpr.lab2.db.ScenarioDao;
import ua.nure.mmtpr.lab2.experiment.ExperimentRow;
import ua.nure.mmtpr.lab2.experiment.ExperimentRunner;
import ua.nure.mmtpr.lab2.experiment.UtilityEvaluator;
import ua.nure.mmtpr.lab2.model.Fmt;
import ua.nure.mmtpr.lab2.model.GreedyStep;
import ua.nure.mmtpr.lab2.model.Problem;
import ua.nure.mmtpr.lab2.model.Solution;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class LabService {
    private final ScenarioDao scenarios;
    private final ExperimentDao experiments;

    public LabService(ScenarioDao scenarios, ExperimentDao experiments) {
        this.scenarios = scenarios;
        this.experiments = experiments;
    }

    public Map<String, Object> greedy(int scenarioId) throws SQLException {
        ScenarioDao.ScenarioData data = scenarios.get(scenarioId);
        Problem p = requireValid(data);
        GreedySolver solver = new GreedySolver();
        Solution s = solver.solve(p, true);
        double[][] c = p.costMatrix();
        double[] b = p.capacityArray();
        double[] a = p.demandArray();
        int runs = (int) Math.max(20, Math.min(10_000, 2_000_000L / Math.max(1, p.variableCount())));
        double sec = Benchmark.averageSeconds(() -> solver.solve(c, b, a, false).objective(), runs, runs);

        int[][] stepNo = new int[p.resourceCount()][p.workCount()];
        for (GreedyStep st : s.steps()) {
            stepNo[st.row()][st.col()] = st.number();
        }
        int id = experiments.save(new ExperimentDao.Run(scenarioId, null, ExperimentDao.GREEDY, ExperimentDao.SOURCE_JAVA,
                p.variableCount(), p.constraintCount(), s.objective(), sec, runs, s.feasible(), s.iterations(),
                s.x(), stepNo, data.resourceIds(), data.workIds()));

        Map<String, Object> out = solutionJson(p, s);
        out.put("experimentId", id);
        out.put("timeSec", sec);
        out.put("runs", runs);
        List<Map<String, Object>> steps = new ArrayList<>();
        for (GreedyStep st : s.steps()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("number", st.number());
            m.put("row", st.row());
            m.put("col", st.col());
            m.put("cost", st.cost());
            m.put("amount", st.amount());
            m.put("capacityLeftBefore", st.capacityLeftBefore());
            m.put("demandLeftBefore", st.demandLeftBefore());
            m.put("objective", st.objective());
            m.put("explanation", st.explain(p));
            steps.add(m);
        }
        out.put("steps", steps);
        return out;
    }

    public Map<String, Object> objective(int scenarioId, double[][] x) throws SQLException {
        Problem p = scenarios.get(scenarioId).toProblem();
        if (x.length != p.resourceCount() || (x.length > 0 && x[0].length != p.workCount())) {
            throw new IllegalArgumentException("Розмір плану не відповідає задачі");
        }
        double z = p.objective(x);
        List<String> violations = p.checkPlan(x);
        Solution view = new Solution(GreedySolver.METHOD, x, z, violations.isEmpty(), "", 0, null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("objective", z);
        out.put("feasible", violations.isEmpty());
        out.put("violations", violations);
        out.put("nonZero", view.nonZeroVariables());
        out.put("expansion", view.objectiveExpansion(p));
        return out;
    }

    public Map<String, Object> simplex(int scenarioId) throws SQLException {
        ScenarioDao.ScenarioData data = scenarios.get(scenarioId);
        Problem p = requireValid(data);
        double[][] c = p.costMatrix();
        double[] b = p.capacityArray();
        double[] a = p.demandArray();
        Solution s = new SimplexSolver().solve(c, b, a);
        long work = (long) p.variableCount() * p.constraintCount();
        int runs = (int) Math.max(5, Math.min(5_000, 5_000_000L / Math.max(1, work)));
        double sec = Benchmark.averageSeconds(() -> new SimplexSolver().solve(c, b, a).objective(), runs, runs);

        GreedySolver gs = new GreedySolver();
        Solution g = gs.solve(c, b, a, false);
        int gRuns = (int) Math.max(20, Math.min(10_000, 2_000_000L / Math.max(1, p.variableCount())));
        double gSec = Benchmark.averageSeconds(() -> gs.solve(c, b, a, false).objective(), gRuns, gRuns);

        Map<String, Object> out = solutionJson(p, s);
        if (s.feasible()) {
            int id = experiments.save(new ExperimentDao.Run(scenarioId, null, ExperimentDao.SIMPLEX,
                    ExperimentDao.SOURCE_JAVA, p.variableCount(), p.constraintCount(), s.objective(), sec, runs, true,
                    s.iterations(), s.x(), null, data.resourceIds(), data.workIds()));
            out.put("experimentId", id);
        }
        out.put("timeSec", sec);
        out.put("runs", runs);
        out.put("iterations", s.iterations());
        Map<String, Object> greedy = new LinkedHashMap<>();
        greedy.put("objective", g.objective());
        greedy.put("nonZero", g.nonZeroVariables());
        greedy.put("expansion", g.objectiveExpansion(p));
        greedy.put("timeSec", gSec);
        greedy.put("delta", g.objective() - s.objective());
        greedy.put("deltaPercent", s.objective() == 0 ? 0 : 100 * (g.objective() - s.objective()) / s.objective());
        greedy.put("speedup", sec / gSec);
        out.put("greedy", greedy);
        return out;
    }

    public Map<String, Object> runSeries(int runs, int warmup, String simplexSource, double wObjective)
            throws SQLException {
        if (!ExperimentDao.SOURCE_LAB1.equals(simplexSource) && !ExperimentDao.SOURCE_JAVA.equals(simplexSource)) {
            throw new IllegalArgumentException("Невідоме джерело даних симплекс-методу");
        }
        List<ScenarioDao.ScenarioSummary> members = new ArrayList<>();
        for (ScenarioDao.ScenarioSummary sm : scenarios.list()) {
            if (sm.seriesOrder() != null) {
                members.add(sm);
            }
        }
        members.sort((x, y) -> Integer.compare(x.seriesOrder(), y.seriesOrder()));
        if (members.isEmpty()) {
            throw new IllegalArgumentException("У БД немає сценаріїв серії експериментів");
        }
        int seriesId = experiments.createSeries(runs, warmup, simplexSource, wObjective);
        ExperimentRunner runner = new ExperimentRunner(warmup, runs);
        GreedySolver gs = new GreedySolver();
        for (ScenarioDao.ScenarioSummary sm : members) {
            ScenarioDao.ScenarioData data = scenarios.get(sm.id());
            Problem p = requireValid(data);
            Solution g = gs.solve(p, true);
            int[][] stepNo = new int[p.resourceCount()][p.workCount()];
            for (GreedyStep st : g.steps()) {
                stepNo[st.row()][st.col()] = st.number();
            }
            ExperimentRow gr = runner.runGreedy(List.of(p), 1).get(0);
            experiments.save(new ExperimentDao.Run(sm.id(), seriesId, ExperimentDao.GREEDY, ExperimentDao.SOURCE_JAVA,
                    p.variableCount(), p.constraintCount(), gr.objective(), gr.seconds(), runs, g.feasible(),
                    g.iterations(), g.x(), stepNo, data.resourceIds(), data.workIds()));
            if (ExperimentDao.SOURCE_JAVA.equals(simplexSource)) {
                Solution s = new SimplexSolver().solve(p);
                ExperimentRow sr = runner.runSimplex(List.of(p), 1).get(0);
                experiments.save(new ExperimentDao.Run(sm.id(), seriesId, ExperimentDao.SIMPLEX,
                        ExperimentDao.SOURCE_JAVA, p.variableCount(), p.constraintCount(), sr.objective(), sr.seconds(),
                        runs, s.feasible(), s.iterations(), s.x(), null, data.resourceIds(), data.workIds()));
            }
        }
        return evaluateSeries(seriesId, wObjective);
    }

    public Map<String, Object> evaluateSeries(int seriesId, Double wObjective) throws SQLException {
        ExperimentDao.SeriesInfo info = experiments.series(seriesId);
        double w1 = wObjective == null ? info.wObjective() : wObjective;
        if (wObjective != null && Math.abs(wObjective - info.wObjective()) > 1e-12) {
            experiments.updateSeriesWeight(seriesId, wObjective);
        }
        List<ExperimentRow> rows = experiments.seriesRows(seriesId);
        UtilityEvaluator.Evaluation e = new UtilityEvaluator().evaluate(rows, true, w1, 1 - w1);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("seriesId", seriesId);
        out.put("runs", info.runs());
        out.put("warmup", info.warmup());
        out.put("simplexSource", info.simplexSource());
        out.put("createdAt", info.createdAt());
        out.put("wObjective", w1);
        out.put("wTime", 1 - w1);
        out.put("zMax", e.zMax());
        out.put("tMax", e.tMax());
        out.put("gainMax", e.gainMax());
        out.put("savingMax", e.savingMax());
        List<Map<String, Object>> list = new ArrayList<>();
        for (UtilityEvaluator.Scored sc : e.rows()) {
            ExperimentRow r = sc.row();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("number", r.number());
            m.put("method", r.method());
            m.put("problem", r.problem());
            m.put("variables", r.variables());
            m.put("constraints", r.constraints());
            m.put("objective", r.objective());
            m.put("seconds", r.seconds());
            m.put("source", r.source());
            m.put("gain", sc.gain());
            m.put("saving", sc.saving());
            m.put("gainNorm", sc.gainNorm());
            m.put("savingNorm", sc.savingNorm());
            m.put("utility", sc.utility());
            list.add(m);
        }
        out.put("rows", list);
        out.put("meanUtility", e.meanUtilityByMethod());
        out.put("summary", summaryText(e));
        return out;
    }

    static String summaryText(UtilityEvaluator.Evaluation e) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "Опрацювання: Z_max = %s ⇒ виграш = Z_max − Z; t_max = %s с ⇒ економія = "
                        + "t_max − t. Нормування: ділення на максимум стовпця (g_max = %s; s_max = %s с). "
                        + "Ваги: w1 = %.2f, w2 = %.2f.%n",
                Fmt.num(e.zMax()), Fmt.seconds(e.tMax()), Fmt.num(e.gainMax()), Fmt.seconds(e.savingMax()),
                e.wObjective(), e.wTime()));
        for (Map.Entry<String, Double> m : e.meanUtilityByMethod().entrySet()) {
            sb.append(String.format(Locale.US, "Середня корисність — %s: %.4f.%n", m.getKey(), m.getValue()));
        }
        int k = e.rows().size() / 2;
        int optimum = 0;
        StringBuilder diff = new StringBuilder();
        for (int i = 0; i < k; i++) {
            ExperimentRow s = e.rows().get(i).row();
            ExperimentRow g = e.rows().get(i + k).row();
            if (Math.abs(s.objective() - g.objective()) < 1e-9) {
                optimum++;
            } else {
                diff.append(String.format(Locale.US, " %s: Z = %s замість Z* = %s (+%.2f %%).", g.problem(),
                        Fmt.num(g.objective()), Fmt.num(s.objective()),
                        100 * (g.objective() - s.objective()) / s.objective()));
            }
        }
        sb.append(String.format("Жадібний алгоритм отримав оптимальне рішення у %d з %d експериментів.", optimum, k))
                .append(diff).append('\n');
        Map<String, Double> mean = e.meanUtilityByMethod();
        Double us = mean.get(SimplexSolver.METHOD);
        Double ug = mean.get(GreedySolver.METHOD);
        if (us != null && ug != null) {
            sb.append(ug > us
                    ? "За обраних ваг жадібний алгоритм має більшу корисність: виграш у часі переважає втрату точності."
                    : "За обраних ваг симплекс-метод має більшу корисність: точність результату переважає виграш у часі.");
        }
        return sb.toString();
    }

    private static Problem requireValid(ScenarioDao.ScenarioData data) {
        Problem p = data.toProblem();
        List<String> errors = p.validate();
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", errors));
        }
        return p;
    }

    private static Map<String, Object> solutionJson(Problem p, Solution s) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("method", s.method());
        out.put("x", s.x());
        out.put("objective", s.objective());
        out.put("feasible", s.feasible());
        out.put("status", s.status());
        out.put("iterations", s.iterations());
        out.put("nonZero", s.nonZeroVariables());
        out.put("expansion", s.feasible() ? s.objectiveExpansion(p) : "");
        out.put("violations", s.feasible() ? p.checkPlan(s.x()) : List.of());
        return out;
    }
}
