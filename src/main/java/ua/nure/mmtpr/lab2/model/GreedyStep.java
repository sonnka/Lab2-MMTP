package ua.nure.mmtpr.lab2.model;

public record GreedyStep(int number, int row, int col, double cost, double amount,
                         double capacityLeftBefore, double demandLeftBefore,
                         double[][] x, boolean[][] decided, double[] used, double[] received,
                         double objective) {
    public String explain(Problem p) {
        String v = Fmt.var(row, col);
        StringBuilder sb = new StringBuilder();
        sb.append("Крок ").append(number).append(". Серед ще не розглянутих клітинок найменша вартість у ")
                .append(v).append(": c = ").append(Fmt.num(cost)).append(" (")
                .append(p.getResourceName(row)).append(" → ").append(p.getWorkName(col)).append(").\n");
        sb.append("Залишок ресурсу «").append(p.getResourceName(row)).append("» = ")
                .append(Fmt.num(capacityLeftBefore))
                .append(", незадоволена потреба роботи «").append(p.getWorkName(col)).append("» = ")
                .append(Fmt.num(demandLeftBefore)).append(".\n");
        sb.append(v).append(" = min(").append(Fmt.num(capacityLeftBefore)).append("; ")
                .append(Fmt.num(demandLeftBefore)).append(") = ").append(Fmt.num(amount)).append(". ");
        if (amount > 1e-9) {
            sb.append("Напрямок завантажено максимально можливо.");
        } else if (capacityLeftBefore <= 1e-9 && demandLeftBefore <= 1e-9) {
            sb.append("Ресурс уже вичерпано, а потребу роботи вже задоволено — змінну зафіксовано на 0.");
        } else if (capacityLeftBefore <= 1e-9) {
            sb.append("Ресурс уже вичерпано — змінну зафіксовано на 0.");
        } else {
            sb.append("Потребу роботи вже задоволено — змінну зафіксовано на 0.");
        }
        sb.append("\nПоточне значення цільової функції Z = ").append(Fmt.num(objective)).append('.');
        return sb.toString();
    }
}
