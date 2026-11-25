package domain.service;

import domain.models.Vehicle;

public final class StandardSpeedStrategy implements SpeedPolicyStrategy {
    @Override
    public String name() {
        return "Standard dry-road policy";
    }

    @Override
    public double maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh) {
        return vehicle.maxSpeedKmh() + baseToleranceKmh;
    }
}

