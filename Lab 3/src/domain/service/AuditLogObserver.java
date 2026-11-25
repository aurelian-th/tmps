package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;
import java.util.ArrayList;
import java.util.List;

public final class AuditLogObserver implements TelemetryObserver {
    private final List<String> logs = new ArrayList<>();

    @Override
    public void onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName) {
        var entry = "%s | %s | %s | speed: %.1f km/h | limit: %.1f km/h | policy: %s".formatted(
                ping.timestamp(),
                vehicle.type(),
                vehicle.licensePlate(),
                ping.speedKmh(),
                allowedSpeedKmh,
                policyName);
        logs.add(entry);
    }

    public List<String> entries() {
        return List.copyOf(logs);
    }
}

