package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;
import domain.repository.VehicleRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class FleetTrackingService {
    private final VehicleRepository vehicleRepository;
    private final double baseToleranceKmh;
    private final List<TelemetryObserver> observers = new ArrayList<>();
    private SpeedPolicyStrategy speedStrategy;

    public FleetTrackingService(
            VehicleRepository vehicleRepository,
            double baseToleranceKmh,
            SpeedPolicyStrategy speedStrategy) {
        if (baseToleranceKmh < 0) {
            throw new IllegalArgumentException("Base tolerance cannot be negative");
        }
        this.vehicleRepository = Objects.requireNonNull(vehicleRepository);
        this.baseToleranceKmh = baseToleranceKmh;
        this.speedStrategy = Objects.requireNonNull(speedStrategy);
    }

    public void subscribe(TelemetryObserver observer) {
        observers.add(Objects.requireNonNull(observer));
    }

    public void unsubscribe(TelemetryObserver observer) {
        observers.remove(observer);
    }

    public void setSpeedStrategy(SpeedPolicyStrategy speedStrategy) {
        this.speedStrategy = Objects.requireNonNull(speedStrategy);
    }

    public SpeedPolicyStrategy speedStrategy() {
        return speedStrategy;
    }

    public double allowedSpeedFor(Vehicle vehicle) {
        return speedStrategy.maxAllowedSpeed(vehicle, baseToleranceKmh);
    }

    public boolean processTelemetry(TelemetryPing ping) {
        var vehicle = vehicleRepository.findById(ping.vehicleId())
                .orElseThrow(() -> new IllegalArgumentException("Unknown vehicle with ID: " + ping.vehicleId()));

        var allowedSpeed = speedStrategy.maxAllowedSpeed(vehicle, baseToleranceKmh);
        if (speedStrategy.isViolated(vehicle, ping, baseToleranceKmh)) {
            for (var observer : observers) {
                observer.onSpeedViolation(vehicle, ping, allowedSpeed, speedStrategy.name());
            }
            return false;
        }
        return true;
    }
}

