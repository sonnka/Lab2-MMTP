package ua.nure.mmtpr.lab2.algo;

import ua.nure.mmtpr.lab2.model.GreedyStep;
import ua.nure.mmtpr.lab2.model.Problem;
import ua.nure.mmtpr.lab2.model.Solution;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class GreedySolver {
    public static final String METHOD = "Жадібний алгоритм";
    private static final double EPS = 1e-9;

    public Solution solve(Problem p) {
        return solve(p, false);
    }

    public Solution solve(Problem p, boolean recordSteps) {
        return solve(p.costMatrix(), p.capacityArray(), p.demandArray(), recordSteps);
    }

    public Solution solve(double[][] c, double[] capacity, double[] demand, boolean recordSteps) {
        final int n = capacity.length;
        final int m = demand.length;
        double[] capLeft = capacity.clone();
        double[] demLeft = demand.clone();
        double[][] x = new double[n][m];
        boolean[][] decided = recordSteps ? new boolean[n][m] : null;
        double[] used = recordSteps ? new double[n] : null;
        double[] received = recordSteps ? new double[m] : null;
        List<GreedyStep> steps = recordSteps ? new ArrayList<>(n * m) : null;

        int[] order = sortedCells(c, n, m);
        double z = 0;
        int step = 0;
        for (int cell : order) {
            int i = cell / m;
            int j = cell % m;
            double amount = Math.max(0.0, Math.min(capLeft[i], demLeft[j]));
            double capBefore = capLeft[i];
            double demBefore = demLeft[j];
            x[i][j] = amount;
            capLeft[i] -= amount;
            demLeft[j] -= amount;
            z += c[i][j] * amount;
            step++;
            if (recordSteps) {
                decided[i][j] = true;
                used[i] += amount;
                received[j] += amount;
                steps.add(new GreedyStep(step, i, j, c[i][j], amount, capBefore, demBefore,
                        deepCopy(x), deepCopy(decided), used.clone(), received.clone(), z));
            }
        }

        boolean feasible = true;
        for (double d : demLeft) {
            if (d > EPS) {
                feasible = false;
                break;
            }
        }
        String status = feasible
                ? "Допустимий план (оптимальність не гарантується)"
                : "Потребу робіт не задоволено повністю — задача несумісна";
        return new Solution(METHOD, x, z, feasible, status, step, steps);
    }

    static int[] sortedCells(double[][] c, int n, int m) {
        Integer[] idx = new Integer[n * m];
        for (int k = 0; k < idx.length; k++) {
            idx[k] = k;
        }
        Arrays.sort(idx, (a, b) -> {
            int cmp = Double.compare(c[a / m][a % m], c[b / m][b % m]);
            return cmp != 0 ? cmp : Integer.compare(a, b);
        });
        int[] result = new int[idx.length];
        for (int k = 0; k < idx.length; k++) {
            result[k] = idx[k];
        }
        return result;
    }

    private static double[][] deepCopy(double[][] a) {
        double[][] r = new double[a.length][];
        for (int i = 0; i < a.length; i++) {
            r[i] = a[i].clone();
        }
        return r;
    }

    private static boolean[][] deepCopy(boolean[][] a) {
        boolean[][] r = new boolean[a.length][];
        for (int i = 0; i < a.length; i++) {
            r[i] = a[i].clone();
        }
        return r;
    }
}
