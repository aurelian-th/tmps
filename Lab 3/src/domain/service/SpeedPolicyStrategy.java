package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;

public interface SpeedPolicyStrategy {
    String name();

    double maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh);

    default boolean isViolated(Vehicle vehicle, TelemetryPing ping, double baseToleranceKmh) {
        return ping.speedKmh() > maxAllowedSpeed(vehicle, baseToleranceKmh);
    }
}

