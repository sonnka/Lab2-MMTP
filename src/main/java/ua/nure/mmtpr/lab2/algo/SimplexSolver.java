package ua.nure.mmtpr.lab2.algo;

import ua.nure.mmtpr.lab2.model.Problem;
import ua.nure.mmtpr.lab2.model.Solution;

public final class SimplexSolver {
    public static final String METHOD = "Симплекс-метод";
    private static final double EPS = 1e-9;
    private static final int DEGENERATE_LIMIT = 50;
    private static final int MAX_ITERATIONS = 1_000_000;

    private double[][] t;
    private double[] rhs;
    private int[] basis;
    private boolean[] isBasic;
    private int rows;
    private int cols;
    private int iterations;

    public Solution solve(Problem p) {
        return solve(p.costMatrix(), p.capacityArray(), p.demandArray());
    }

    public Solution solve(double[][] c, double[] capacity, double[] demand) {
        final int n = capacity.length;
        final int m = demand.length;
        final int nx = n * m;
        final int slackStart = nx;
        final int surplusStart = nx + n;
        final int artStart = nx + n + m;
        rows = n + m;
        cols = nx + n + 2 * m;
        t = new double[rows][cols];
        rhs = new double[rows];
        basis = new int[rows];
        isBasic = new boolean[cols];
        iterations = 0;

        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                t[i][i * m + j] = 1;
            }
            t[i][slackStart + i] = 1;
            rhs[i] = capacity[i];
            setBasic(i, slackStart + i);
        }
        for (int j = 0; j < m; j++) {
            int r = n + j;
            for (int i = 0; i < n; i++) {
                t[r][i * m + j] = 1;
            }
            t[r][surplusStart + j] = -1;
            t[r][artStart + j] = 1;
            rhs[r] = demand[j];
            setBasic(r, artStart + j);
        }

        double[] cost1 = new double[cols];
        for (int k = artStart; k < cols; k++) {
            cost1[k] = 1;
        }
        Outcome phase1 = optimize(cost1, cols);
        double w = value(cost1);
        if (phase1 != Outcome.OPTIMAL || w > 1e-7) {
            return new Solution(METHOD, new double[n][m], Double.NaN, false,
                    "Задача несумісна (штучні змінні не виведено з базису)", iterations, null);
        }
        for (int r = 0; r < rows; r++) {
            if (basis[r] >= artStart) {
                for (int k = 0; k < artStart; k++) {
                    if (!isBasic[k] && Math.abs(t[r][k]) > EPS) {
                        pivot(r, k);
                        break;
                    }
                }
            }
        }

        double[] cost2 = new double[cols];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                cost2[i * m + j] = c[i][j];
            }
        }
        Outcome phase2 = optimize(cost2, artStart);
        if (phase2 == Outcome.UNBOUNDED) {
            return new Solution(METHOD, new double[n][m], Double.NEGATIVE_INFINITY, false,
                    "Цільова функція необмежена", iterations, null);
        }

        double[][] x = new double[n][m];
        for (int r = 0; r < rows; r++) {
            int k = basis[r];
            if (k < nx) {
                double v = rhs[r];
                x[k / m][k % m] = Math.abs(v) < EPS ? 0 : v;
            }
        }
        double z = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                z += c[i][j] * x[i][j];
            }
        }
        return new Solution(METHOD, x, z, true, "Оптимальний план", iterations, null);
    }

    private enum Outcome { OPTIMAL, UNBOUNDED }

    private Outcome optimize(double[] cost, int allowedCols) {
        double[] cb = new double[rows];
        int degenerateRun = 0;
        while (true) {
            for (int r = 0; r < rows; r++) {
                cb[r] = cost[basis[r]];
            }
            boolean bland = degenerateRun > DEGENERATE_LIMIT;
            int enter = -1;
            double best = -EPS;
            for (int k = 0; k < allowedCols; k++) {
                if (isBasic[k]) {
                    continue;
                }
                double d = cost[k];
                for (int r = 0; r < rows; r++) {
                    if (cb[r] != 0) {
                        d -= cb[r] * t[r][k];
                    }
                }
                if (d < best) {
                    enter = k;
                    best = d;
                    if (bland) {
                        break;
                    }
                }
            }
            if (enter < 0) {
                return Outcome.OPTIMAL;
            }

            int leave = -1;
            double minRatio = Double.POSITIVE_INFINITY;
            for (int r = 0; r < rows; r++) {
                if (t[r][enter] > EPS) {
                    double ratio = rhs[r] / t[r][enter];
                    if (ratio < minRatio - EPS
                            || (Math.abs(ratio - minRatio) <= EPS && basis[r] < basis[leave])) {
                        minRatio = ratio;
                        leave = r;
                    }
                }
            }
            if (leave < 0) {
                return Outcome.UNBOUNDED;
            }
            degenerateRun = minRatio < EPS ? degenerateRun + 1 : 0;
            pivot(leave, enter);
            if (++iterations > MAX_ITERATIONS) {
                throw new IllegalStateException("Перевищено ліміт ітерацій симплекс-методу");
            }
        }
    }

    private void pivot(int pr, int pc) {
        double[] prow = t[pr];
        double pivot = prow[pc];
        for (int k = 0; k < cols; k++) {
            prow[k] /= pivot;
        }
        rhs[pr] /= pivot;
        for (int r = 0; r < rows; r++) {
            if (r == pr) {
                continue;
            }
            double f = t[r][pc];
            if (f == 0) {
                continue;
            }
            double[] row = t[r];
            for (int k = 0; k < cols; k++) {
                row[k] -= f * prow[k];
            }
            rhs[r] -= f * rhs[pr];
        }
        isBasic[basis[pr]] = false;
        setBasic(pr, pc);
    }

    private void setBasic(int r, int k) {
        basis[r] = k;
        isBasic[k] = true;
    }

    private double value(double[] cost) {
        double v = 0;
        for (int r = 0; r < rows; r++) {
            v += cost[basis[r]] * rhs[r];
        }
        return v;
    }
}
