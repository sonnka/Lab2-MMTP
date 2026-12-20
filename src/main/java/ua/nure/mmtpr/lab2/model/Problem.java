package ua.nure.mmtpr.lab2.model;

import java.util.ArrayList;
import java.util.List;

public final class Problem {
    private String name;
    private String description;
    private String unit;

    private final List<String> resourceNames = new ArrayList<>();
    private final List<Double> capacities = new ArrayList<>();
    private final List<String> workNames = new ArrayList<>();
    private final List<Double> demands = new ArrayList<>();
    private final List<List<Double>> costs = new ArrayList<>();

    public Problem(String name, String description, String unit) {
        this.name = name;
        this.description = description;
        this.unit = unit;
    }

    public static Problem of(String name, String description, String unit,
                             String[] resources, double[] capacities,
                             String[] works, double[] demands, double[][] cost) {
        if (resources.length != capacities.length || works.length != demands.length
                || cost.length != resources.length) {
            throw new IllegalArgumentException("Розмірності даних не узгоджені");
        }
        Problem p = new Problem(name, description, unit);
        for (int j = 0; j < works.length; j++) {
            p.workNames.add(works[j]);
            p.demands.add(demands[j]);
        }
        for (int i = 0; i < resources.length; i++) {
            if (cost[i].length != works.length) {
                throw new IllegalArgumentException("Рядок " + (i + 1) + " матриці витрат має неправильну довжину");
            }
            p.resourceNames.add(resources[i]);
            p.capacities.add(capacities[i]);
            List<Double> row = new ArrayList<>();
            for (double c : cost[i]) {
                row.add(c);
            }
            p.costs.add(row);
        }
        return p;
    }

    public Problem copy() {
        return of(name, description, unit,
                resourceNames.toArray(String[]::new), capacityArray(),
                workNames.toArray(String[]::new), demandArray(), costMatrix());
    }

    public int resourceCount() {
        return resourceNames.size();
    }

    public int workCount() {
        return workNames.size();
    }

    public int variableCount() {
        return resourceCount() * workCount();
    }

    public int constraintCount() {
        return resourceCount() + workCount();
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getResourceName(int i) {
        return resourceNames.get(i);
    }

    public void setResourceName(int i, String value) {
        resourceNames.set(i, value);
    }

    public double getCapacity(int i) {
        return capacities.get(i);
    }

    public void setCapacity(int i, double value) {
        capacities.set(i, value);
    }

    public String getWorkName(int j) {
        return workNames.get(j);
    }

    public void setWorkName(int j, String value) {
        workNames.set(j, value);
    }

    public double getDemand(int j) {
        return demands.get(j);
    }

    public void setDemand(int j, double value) {
        demands.set(j, value);
    }

    public double getCost(int i, int j) {
        return costs.get(i).get(j);
    }

    public void setCost(int i, int j, double value) {
        costs.get(i).set(j, value);
    }

    public void addResource(String resourceName, double capacity) {
        resourceNames.add(resourceName);
        capacities.add(capacity);
        List<Double> row = new ArrayList<>();
        for (int j = 0; j < workCount(); j++) {
            row.add(0.0);
        }
        costs.add(row);
    }

    public void removeResource(int i) {
        resourceNames.remove(i);
        capacities.remove(i);
        costs.remove(i);
    }

    public void addWork(String workName, double demand) {
        workNames.add(workName);
        demands.add(demand);
        for (List<Double> row : costs) {
            row.add(0.0);
        }
    }

    public void removeWork(int j) {
        workNames.remove(j);
        demands.remove(j);
        for (List<Double> row : costs) {
            row.remove(j);
        }
    }

    public double[][] costMatrix() {
        double[][] c = new double[resourceCount()][workCount()];
        for (int i = 0; i < c.length; i++) {
            for (int j = 0; j < c[i].length; j++) {
                c[i][j] = getCost(i, j);
            }
        }
        return c;
    }

    public double[] capacityArray() {
        return capacities.stream().mapToDouble(Double::doubleValue).toArray();
    }

    public double[] demandArray() {
        return demands.stream().mapToDouble(Double::doubleValue).toArray();
    }

    public double totalCapacity() {
        return capacities.stream().mapToDouble(Double::doubleValue).sum();
    }

    public double totalDemand() {
        return demands.stream().mapToDouble(Double::doubleValue).sum();
    }

    public double objective(double[][] x) {
        double z = 0;
        for (int i = 0; i < resourceCount(); i++) {
            for (int j = 0; j < workCount(); j++) {
                z += getCost(i, j) * x[i][j];
            }
        }
        return z;
    }

    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (resourceCount() == 0) {
            errors.add("Не задано жодного ресурсу");
        }
        if (workCount() == 0) {
            errors.add("Не задано жодної роботи");
        }
        for (int i = 0; i < resourceCount(); i++) {
            if (getCapacity(i) < 0) {
                errors.add("Обмеження ресурсу «" + getResourceName(i) + "» від'ємне");
            }
            for (int j = 0; j < workCount(); j++) {
                if (getCost(i, j) < 0) {
                    errors.add("Витрати c" + (i + 1) + "," + (j + 1) + " від'ємні");
                }
            }
        }
        for (int j = 0; j < workCount(); j++) {
            if (getDemand(j) < 0) {
                errors.add("Потреба роботи «" + getWorkName(j) + "» від'ємна");
            }
        }
        if (totalCapacity() + 1e-9 < totalDemand()) {
            errors.add(String.format("Задача несумісна: сумарний обсяг ресурсів (%s) менший за сумарну потребу (%s)",
                    Fmt.num(totalCapacity()), Fmt.num(totalDemand())));
        }
        return errors;
    }

    public List<String> checkPlan(double[][] x) {
        List<String> violations = new ArrayList<>();
        final double eps = 1e-9;
        for (int i = 0; i < resourceCount(); i++) {
            double used = 0;
            for (int j = 0; j < workCount(); j++) {
                if (x[i][j] < -eps) {
                    violations.add("x" + (i + 1) + (j + 1) + " < 0");
                }
                used += x[i][j];
            }
            if (used > getCapacity(i) + eps) {
                violations.add(String.format("Ресурс «%s»: використано %s > %s",
                        getResourceName(i), Fmt.num(used), Fmt.num(getCapacity(i))));
            }
        }
        for (int j = 0; j < workCount(); j++) {
            double received = 0;
            for (int i = 0; i < resourceCount(); i++) {
                received += x[i][j];
            }
            if (received + eps < getDemand(j)) {
                violations.add(String.format("Робота «%s»: отримано %s < %s",
                        getWorkName(j), Fmt.num(received), Fmt.num(getDemand(j))));
            }
        }
        return violations;
    }

    public String modelText() {
        StringBuilder sb = new StringBuilder();
        sb.append("min Z = ");
        boolean first = true;
        for (int i = 0; i < resourceCount(); i++) {
            for (int j = 0; j < workCount(); j++) {
                if (!first) {
                    sb.append(" + ");
                }
                sb.append(Fmt.num(getCost(i, j))).append("·").append(Fmt.var(i, j));
                first = false;
            }
        }
        sb.append("\n\nОбмеження за ресурсами:\n");
        for (int i = 0; i < resourceCount(); i++) {
            sb.append("  ");
            for (int j = 0; j < workCount(); j++) {
                if (j > 0) {
                    sb.append(" + ");
                }
                sb.append(Fmt.var(i, j));
            }
            sb.append(" ≤ ").append(Fmt.num(getCapacity(i)))
                    .append("    (").append(getResourceName(i)).append(")\n");
        }
        sb.append("Обмеження за роботами:\n");
        for (int j = 0; j < workCount(); j++) {
            sb.append("  ");
            for (int i = 0; i < resourceCount(); i++) {
                if (i > 0) {
                    sb.append(" + ");
                }
                sb.append(Fmt.var(i, j));
            }
            sb.append(" ≥ ").append(Fmt.num(getDemand(j)))
                    .append("    (").append(getWorkName(j)).append(")\n");
        }
        sb.append("  x_ij ≥ 0,  i = 1..").append(resourceCount()).append(",  j = 1..").append(workCount());
        return sb.toString();
    }

    @Override
    public String toString() {
        return name;
    }
}
