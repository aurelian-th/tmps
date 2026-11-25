package domain.service;

import domain.models.Vehicle;

public final class AdverseWeatherSpeedStrategy implements SpeedPolicyStrategy {
    @Override
    public String name() {
        return "Adverse weather policy";
    }

    @Override
    public double maxAllowedSpeed(Vehicle vehicle, double baseToleranceKmh) {
        return vehicle.maxSpeedKmh() * 0.80;
    }
}

