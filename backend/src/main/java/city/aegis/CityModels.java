package city.aegis;

import java.time.Instant;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class CityModels {
    private CityModels() {}

    public record Asset(
        String id,
        @NotBlank @Size(max=120) String name,
        @NotBlank @Size(max=48) String department,
        @NotBlank @Size(max=48) String ward,
        @NotBlank @Size(max=64) String type,
        @NotBlank @Pattern(regexp="Operational|Warning|Critical|Offline") String status,
        @NotBlank @Size(max=120) String reading,
        String updatedAt,
        @Min(0) @Max(100) int health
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
        String status,
        String decidedBy,
        String decidedAt
    ) {
        public Approval(String id, String command, String asset, String requestedBy, String requestedAt,
                        String reason, String risk, String status) {
            this(id, command, asset, requestedBy, requestedAt, reason, risk, status, null, null);
        }
    }

    public record SensorEvent(String eventId, String assetId, double value, String unit, String status, Instant observedAt) {}

    public record CommandRequest(String command, String reason, String requestedBy) {}

    public record CommandResponse(String requestId, String status) {}
}
