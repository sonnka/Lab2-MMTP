package ua.nure.mmtpr.lab2.model;

import java.util.Collections;
import java.util.List;

public record Solution(String method, double[][] x, double objective, boolean feasible,
                       String status, int iterations, List<GreedyStep> steps) {
    public Solution {
        steps = steps == null ? Collections.emptyList() : Collections.unmodifiableList(steps);
    }

    public String nonZeroVariables() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < x.length; i++) {
            for (int j = 0; j < x[i].length; j++) {
                if (Math.abs(x[i][j]) > 1e-9) {
                    if (!sb.isEmpty()) {
                        sb.append(";  ");
                    }
                    sb.append(Fmt.var(i, j)).append(" = ").append(Fmt.num(x[i][j]));
                }
            }
        }
        return sb.toString();
    }

    public String objectiveExpansion(Problem p) {
        StringBuilder sb = new StringBuilder("Z = ");
        boolean first = true;
        for (int i = 0; i < x.length; i++) {
            for (int j = 0; j < x[i].length; j++) {
                if (Math.abs(x[i][j]) > 1e-9) {
                    if (!first) {
                        sb.append(" + ");
                    }
                    sb.append(Fmt.num(p.getCost(i, j))).append("·").append(Fmt.num(x[i][j]));
                    first = false;
                }
            }
        }
        if (first) {
            sb.append("0");
        }
        sb.append(" = ").append(Fmt.num(objective));
        if (p.getUnit() != null && !p.getUnit().isBlank()) {
            sb.append(" ").append(p.getUnit());
        }
        return sb.toString();
    }
}
