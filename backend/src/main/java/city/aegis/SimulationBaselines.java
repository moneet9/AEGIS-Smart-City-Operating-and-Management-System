package city.aegis;

/** Reference values match the synthetic publisher profiles. */
final class SimulationBaselines {
    private SimulationBaselines() {}
    static double value(String code) {
        return switch (code) {
            case "AQ", "MS" -> 18;
            case "WQ" -> .75;
            case "NS" -> 48;
            case "LP" -> 180;
            case "PI" -> 35;
            case "EL" -> 54;
            case "WS" -> 52;
            case "SL" -> 42;
            case "GI" -> 4.2;
            case "TR" -> 34;
            case "VP" -> 18;
            case "IN" -> 24;
            case "WM" -> 26;
            case "HE" -> 76;
            case "WF" -> .6;
            default -> 1;
        };
    }
}
