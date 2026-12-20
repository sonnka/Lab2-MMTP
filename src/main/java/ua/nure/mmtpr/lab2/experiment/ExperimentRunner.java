package ua.nure.mmtpr.lab2.experiment;

import ua.nure.mmtpr.lab2.algo.Benchmark;
import ua.nure.mmtpr.lab2.algo.GreedySolver;
import ua.nure.mmtpr.lab2.algo.SimplexSolver;
import ua.nure.mmtpr.lab2.model.Problem;
import ua.nure.mmtpr.lab2.model.Solution;

import java.util.ArrayList;
import java.util.List;

public final class ExperimentRunner {
    public static final String SOURCE_LAB1 = "ЛР № 1 (MS Excel Solver, Simplex LP)";
    public static final String SOURCE_JAVA = "Java, ця програма";

    public static List<ExperimentRow> lab1SimplexReference() {
        return List.of(
                new ExperimentRow(1, SimplexSolver.METHOD, "Варіант 1 (3×3)", 9, 6, 6, 0.00015, SOURCE_LAB1),
                new ExperimentRow(2, SimplexSolver.METHOD, "Варіант 2 (4×4)", 16, 8, 17, 0.00028, SOURCE_LAB1),
                new ExperimentRow(3, SimplexSolver.METHOD, "Варіант 3 (5×5)", 25, 10, 35, 0.00045, SOURCE_LAB1));
    }

    private final int warmup;
    private final int runs;

    public ExperimentRunner(int warmup, int runs) {
        this.warmup = warmup;
        this.runs = runs;
    }

    public List<ExperimentRow> runGreedy(List<Problem> problems, int firstNumber) {
        GreedySolver solver = new GreedySolver();
        List<ExperimentRow> rows = new ArrayList<>();
        int no = firstNumber;
        for (Problem p : problems) {
            double[][] c = p.costMatrix();
            double[] b = p.capacityArray();
            double[] a = p.demandArray();
            Solution s = solver.solve(c, b, a, false);
            double sec = Benchmark.averageSeconds(() -> solver.solve(c, b, a, false).objective(), warmup, runs);
            rows.add(new ExperimentRow(no++, GreedySolver.METHOD, p.getName(), p.variableCount(),
                    p.constraintCount(), s.objective(), sec, SOURCE_JAVA));
        }
        return rows;
    }

    public List<ExperimentRow> runSimplex(List<Problem> problems, int firstNumber) {
        List<ExperimentRow> rows = new ArrayList<>();
        int no = firstNumber;
        for (Problem p : problems) {
            double[][] c = p.costMatrix();
            double[] b = p.capacityArray();
            double[] a = p.demandArray();
            Solution s = new SimplexSolver().solve(c, b, a);
            int r = Math.max(5, (int) Math.min(runs, 2_000_000L / Math.max(1, (long) p.variableCount() * p.constraintCount())));
            int w = Math.max(2, Math.min(warmup, r));
            double sec = Benchmark.averageSeconds(() -> new SimplexSolver().solve(c, b, a).objective(), w, r);
            rows.add(new ExperimentRow(no++, SimplexSolver.METHOD, p.getName(), p.variableCount(),
                    p.constraintCount(), s.objective(), sec, SOURCE_JAVA));
        }
        return rows;
    }
}
