package ua.nure.mmtpr.lab2.experiment;

public record ExperimentRow(int number, String method, String problem, int variables, int constraints,
                            double objective, double seconds, String source) {
}
