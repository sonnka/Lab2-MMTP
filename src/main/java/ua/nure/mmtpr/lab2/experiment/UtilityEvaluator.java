package ua.nure.mmtpr.lab2.experiment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class UtilityEvaluator {
    public record Scored(ExperimentRow row, double gain, double saving,
                         double gainNorm, double savingNorm, double utility) {
    }

    public record Evaluation(List<Scored> rows, double zMax, double tMax,
                             double gainMax, double savingMax,
                             double wObjective, double wTime,
                             Map<String, Double> meanUtilityByMethod) {
    }

    public Evaluation evaluate(List<ExperimentRow> rows, boolean minimize, double wObjective, double wTime) {
        if (Math.abs(wObjective + wTime - 1) > 1e-9 || wObjective < 0 || wTime < 0) {
            throw new IllegalArgumentException("Вагові коефіцієнти мають бути невід'ємними, а їх сума = 1");
        }
        double zMax = rows.stream().mapToDouble(ExperimentRow::objective).max().orElse(0);
        double tMax = rows.stream().mapToDouble(ExperimentRow::seconds).max().orElse(0);

        double[] g = new double[rows.size()];
        double[] s = new double[rows.size()];
        for (int k = 0; k < rows.size(); k++) {
            ExperimentRow r = rows.get(k);
            g[k] = minimize ? zMax - r.objective() : r.objective();
            s[k] = tMax - r.seconds();
        }
        double gMax = max(g);
        double sMax = max(s);

        List<Scored> scored = new ArrayList<>();
        Map<String, double[]> acc = new LinkedHashMap<>();
        for (int k = 0; k < rows.size(); k++) {
            double gn = gMax > 0 ? g[k] / gMax : 1.0;
            double sn = sMax > 0 ? s[k] / sMax : 1.0;
            double u = wObjective * gn + wTime * sn;
            scored.add(new Scored(rows.get(k), g[k], s[k], gn, sn, u));
            double[] a = acc.computeIfAbsent(rows.get(k).method(), key -> new double[2]);
            a[0] += u;
            a[1]++;
        }
        Map<String, Double> mean = new LinkedHashMap<>();
        acc.forEach((method, a) -> mean.put(method, a[0] / a[1]));
        return new Evaluation(scored, zMax, tMax, gMax, sMax, wObjective, wTime, mean);
    }

    private static double max(double[] a) {
        double m = Double.NEGATIVE_INFINITY;
        for (double v : a) {
            m = Math.max(m, v);
        }
        return a.length == 0 ? 0 : m;
    }
}
