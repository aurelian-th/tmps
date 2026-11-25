package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;

public final class ConsoleAlertObserver implements TelemetryObserver {
    @Override
    public void onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName) {
        System.out.printf(
                "[alert] timestamp: %s | plate: %s | speed: %.1f km/h | limit: %.1f km/h | policy: %s%n",
                ping.timestamp(),
                vehicle.licensePlate(),
                ping.speedKmh(),
                allowedSpeedKmh,
                policyName);
    }
}

