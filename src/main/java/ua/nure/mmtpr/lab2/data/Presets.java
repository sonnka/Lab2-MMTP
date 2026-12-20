package ua.nure.mmtpr.lab2.data;

import ua.nure.mmtpr.lab2.model.Problem;

import java.util.List;

public final class Presets {
    private Presets() {
    }

    public static Problem variant1() {
        return Problem.of("Варіант 1 (3×3)",
                "Оптимальний розподіл 3 ІТ-фахівців між 3 проєктами розробки за критерієм мінімізації трудомісткості",
                "год",
                new String[]{"A1 (Фахівець 1)", "A2 (Фахівець 2)", "A3 (Фахівець 3)"}, ones(3),
                new String[]{"B1 (Проєкт 1)", "B2 (Проєкт 2)", "B3 (Проєкт 3)"}, ones(3),
                new double[][]{
                        {7, 3, 5},
                        {2, 9, 4},
                        {8, 6, 1}});
    }

    public static Problem variant2() {
        return Problem.of("Варіант 2 (4×4)",
                "Розподіл 4 будівельних кранів між 4 об'єктами будівництва для мінімізації терміну монтажу",
                "діб",
                new String[]{"Кран A1", "Кран A2", "Кран A3", "Кран A4"}, ones(4),
                new String[]{"Об'єкт B1", "Об'єкт B2", "Об'єкт B3", "Об'єкт B4"}, ones(4),
                new double[][]{
                        {3, 7, 5, 8},
                        {2, 4, 4, 5},
                        {4, 7, 2, 8},
                        {9, 7, 3, 8}});
    }

    public static Problem variant3() {
        return Problem.of("Варіант 3 (5×5)",
                "Розподіл 5 автотранспортних засобів за 5 міжміськими маршрутами для мінімізації витрат",
                "тис. грн",
                new String[]{"Транспорт A1", "Транспорт A2", "Транспорт A3", "Транспорт A4", "Транспорт A5"}, ones(5),
                new String[]{"Маршрут B1", "Маршрут B2", "Маршрут B3", "Маршрут B4", "Маршрут B5"}, ones(5),
                new double[][]{
                        {12, 8, 7, 15, 10},
                        {9, 14, 11, 6, 8},
                        {10, 7, 13, 9, 12},
                        {15, 11, 8, 14, 7},
                        {8, 10, 9, 11, 13}});
    }

    public static Problem transportExample() {
        return Problem.of("Приклад з методички (транспортна задача 3×2)",
                "Перевезення автомобілів від заводів до центрів розподілу; 8 ум. од. за 1 км",
                "ум. од.",
                new String[]{"Запоріжжя", "Дніпро", "Мелітополь"}, new double[]{1000, 1500, 1200},
                new String[]{"Київ", "Львів"}, new double[]{2300, 1400},
                new double[][]{
                        {4000, 7200},
                        {2800, 6400},
                        {4800, 8000}});
    }

    public static List<Problem> lab1Variants() {
        return List.of(variant1(), variant2(), variant3());
    }

    public static List<Problem> all() {
        return List.of(variant1(), variant2(), variant3(), transportExample());
    }

    private static double[] ones(int n) {
        double[] a = new double[n];
        java.util.Arrays.fill(a, 1);
        return a;
    }
}
