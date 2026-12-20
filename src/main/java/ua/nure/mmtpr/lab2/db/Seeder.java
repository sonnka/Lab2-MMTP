package ua.nure.mmtpr.lab2.db;

import ua.nure.mmtpr.lab2.data.Presets;
import ua.nure.mmtpr.lab2.experiment.ExperimentRow;
import ua.nure.mmtpr.lab2.experiment.ExperimentRunner;
import ua.nure.mmtpr.lab2.model.Problem;

import java.sql.SQLException;
import java.util.List;

public final class Seeder {
    private static final int[][][] LAB1_PLANS = {
            {{0, 1}, {1, 0}, {2, 2}},
            {{0, 0}, {1, 1}, {2, 2}, {3, 3}},
            {{0, 2}, {1, 3}, {2, 1}, {3, 4}, {4, 0}}};

    private final ScenarioDao scenarios;
    private final ExperimentDao experiments;

    public Seeder(ScenarioDao scenarios, ExperimentDao experiments) {
        this.scenarios = scenarios;
        this.experiments = experiments;
    }

    public boolean seedIfEmpty() throws SQLException {
        if (!scenarios.list().isEmpty()) {
            return false;
        }
        List<Problem> variants = Presets.lab1Variants();
        List<ExperimentRow> lab1 = ExperimentRunner.lab1SimplexReference();
        for (int k = 0; k < variants.size(); k++) {
            Problem p = variants.get(k);
            int id = scenarios.insert(p, k + 1);
            ScenarioDao.ScenarioData data = scenarios.get(id);
            double[][] x = new double[p.resourceCount()][p.workCount()];
            for (int[] cell : LAB1_PLANS[k]) {
                x[cell[0]][cell[1]] = 1;
            }
            ExperimentRow ref = lab1.get(k);
            experiments.save(new ExperimentDao.Run(id, null, ExperimentDao.SIMPLEX, ExperimentDao.SOURCE_LAB1,
                    p.variableCount(), p.constraintCount(), ref.objective(), ref.seconds(), null, true, null,
                    x, null, data.resourceIds(), data.workIds()));
        }
        scenarios.insert(Presets.transportExample(), null);
        return true;
    }
}
