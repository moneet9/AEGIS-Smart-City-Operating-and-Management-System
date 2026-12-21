package city.aegis;
import city.aegis.shared.Department;

/** Reference values match the synthetic publisher profiles. */
final class SimulationBaselines {
    private SimulationBaselines() {}
    static double value(String code) {
        return Department.fromCode(code).baseline;
    }
}
