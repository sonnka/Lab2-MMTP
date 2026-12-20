package ua.nure.mmtpr.lab2.algo;

import java.util.function.DoubleSupplier;

public final class Benchmark {
    private static volatile double sink;

    private Benchmark() {
    }

    public static double averageSeconds(DoubleSupplier task, int warmup, int runs) {
        double acc = 0;
        for (int k = 0; k < warmup; k++) {
            acc += task.getAsDouble();
        }
        long start = System.nanoTime();
        for (int k = 0; k < runs; k++) {
            acc += task.getAsDouble();
        }
        long elapsed = System.nanoTime() - start;
        sink = acc;
        return elapsed / 1e9 / runs;
    }
}
