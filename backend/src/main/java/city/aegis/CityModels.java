package city.aegis;

import java.time.Instant;

public final class CityModels {
    private CityModels() {}

    public record Asset(
        String id,
        String name,
        String department,
        String ward,
        String type,
        String status,
        String reading,
        String updatedAt,
        int health
    ) {}

    public record Alert(
        String id,
        String title,
        String department,
        String ward,
        String severity,
        String status,
        String time,
        String asset,
        String owner
    ) {}

    public record WorkOrder(
        String id,
        String title,
        String asset,
        String ward,
        String priority,
        String status,
        String assignee,
        String due
    ) {}

    public record Approval(
        String id,
        String command,
        String asset,
        String requestedBy,
        String requestedAt,
        String reason,
        String risk,
        String status
    ) {}

    public record SensorEvent(String eventId, String assetId, double value, String unit, String status, Instant observedAt) {}

    public record CommandRequest(String command, String reason, String requestedBy) {}

    public record CommandResponse(String requestId, String status) {}
}
