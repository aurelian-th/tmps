package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;

public interface TelemetryObserver {
    void onSpeedViolation(Vehicle vehicle, TelemetryPing ping, double allowedSpeedKmh, String policyName);
}

