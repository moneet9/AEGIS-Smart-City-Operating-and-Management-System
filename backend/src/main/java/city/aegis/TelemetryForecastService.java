package city.aegis;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

/** Numeric forecast baseline. Text generation is deliberately kept out of the forecasting math. */
@Service
public class TelemetryForecastService {
    private static final int HISTORY_LIMIT = 500;
    private static final int MINIMUM_POINTS = 8;
    private final CityRepository repository;

    public TelemetryForecastService(CityRepository repository) {
        this.repository = repository;
    }

    public Forecast forecast(String assetId, int horizon) {
        if (horizon < 1 || horizon > 48) throw new IllegalArgumentException("horizon must be between 1 and 48");
        List<CityRepository.TelemetryPoint> history = repository.telemetryHistory(assetId, HISTORY_LIMIT);
        if (history.size() < MINIMUM_POINTS) {
            throw new InsufficientHistoryException("At least " + MINIMUM_POINTS + " structured readings are required; found " + history.size());
        }

        String unit = history.getLast().unit();
        history = history.stream().filter(p -> unit.equals(p.unit())).toList();
        if (history.size() < MINIMUM_POINTS) throw new InsufficientHistoryException("Not enough readings with the latest unit");

        Instant origin = history.getFirst().observedAt();
        double[] x = new double[history.size()];
        double[] y = new double[history.size()];
        double meanX = 0;
        double meanY = 0;
        for (int i = 0; i < history.size(); i++) {
            x[i] = Duration.between(origin, history.get(i).observedAt()).toMillis() / 3_600_000.0;
            y[i] = history.get(i).value();
            meanX += x[i];
            meanY += y[i];
        }
        meanX /= x.length;
        meanY /= y.length;
        double covariance = 0;
        double varianceX = 0;
        for (int i = 0; i < x.length; i++) {
            covariance += (x[i] - meanX) * (y[i] - meanY);
            varianceX += (x[i] - meanX) * (x[i] - meanX);
        }
        double slope = varianceX == 0 ? 0 : covariance / varianceX;
        double intercept = meanY - slope * meanX;
        double squaredError = 0;
        for (int i = 0; i < x.length; i++) {
            double residual = y[i] - (intercept + slope * x[i]);
            squaredError += residual * residual;
        }
        double residualStdDev = Math.sqrt(squaredError / Math.max(1, x.length - 2));
        double stepMillis = medianIntervalMillis(history);
        Instant lastTime = history.getLast().observedAt();
        List<ForecastPoint> points = new ArrayList<>(horizon);
        for (int i = 1; i <= horizon; i++) {
            Instant timestamp = lastTime.plusMillis(stepMillis * i);
            double futureX = Duration.between(origin, timestamp).toMillis() / 3_600_000.0;
            double value = intercept + slope * futureX;
            double leverage = Math.sqrt(1 + 1.0 / x.length + Math.pow(futureX - meanX, 2) / Math.max(1e-12, varianceX));
            double margin = 1.96 * residualStdDev * leverage;
            points.add(new ForecastPoint(timestamp, round(value), round(value - margin), round(value + margin)));
        }
        return new Forecast(assetId, unit, "linear trend regression", history.size(), Duration.ofMillis(stepMillis),
            round(slope), points, "95% prediction interval estimated from historical residuals; forecast is a statistical baseline, not a guarantee.");
    }

    private static long medianIntervalMillis(List<CityRepository.TelemetryPoint> points) {
        List<Long> intervals = new ArrayList<>();
        for (int i = 1; i < points.size(); i++) {
            long interval = Duration.between(points.get(i - 1).observedAt(), points.get(i).observedAt()).toMillis();
            if (interval > 0) intervals.add(interval);
        }
        if (intervals.isEmpty()) return 60_000;
        intervals.sort(Comparator.naturalOrder());
        return intervals.get(intervals.size() / 2);
    }

    private static double round(double value) { return Math.round(value * 100.0) / 100.0; }

    public record Forecast(String assetId, String unit, String method, int historyPoints,
                           Duration forecastStep, double trendPerHour, List<ForecastPoint> points,
                           String caveat) {}
    public record ForecastPoint(Instant time, double value, double lower95, double upper95) {}

    public static class InsufficientHistoryException extends RuntimeException {
        public InsufficientHistoryException(String message) { super(message); }
    }
}
