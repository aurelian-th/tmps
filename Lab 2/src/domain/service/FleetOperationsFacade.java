package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;
import domain.models.VehicleType;
import domain.repository.AccessRole;
import domain.repository.OperatorSession;
import domain.repository.VehicleRepository;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class FleetOperationsFacade implements FleetOperations {
    private final VehicleRepository repository;
    private final FleetTrackingService trackingService;
    private final OperatorSession session;
    private final FleetConfigManager config;

    public FleetOperationsFacade(
            VehicleRepository repository,
            FleetTrackingService trackingService,
            OperatorSession session,
            FleetConfigManager config) {
        this.repository = Objects.requireNonNull(repository);
        this.trackingService = Objects.requireNonNull(trackingService);
        this.session = Objects.requireNonNull(session);
        this.config = Objects.requireNonNull(config);
    }

    @Override
    public Vehicle registerCustomVehicle(
            String licensePlate,
            VehicleType type,
            double maxSpeedKmh,
            double payloadCapacityKg,
            double batteryCapacityKwh) {
        var vehicle = Vehicle.builder()
                .licensePlate(licensePlate)
                .type(type)
                .maxSpeedKmh(maxSpeedKmh)
                .payloadCapacityKg(payloadCapacityKg)
                .batteryCapacityKwh(batteryCapacityKwh)
                .build();
        repository.registerVehicle(vehicle);
        return vehicle;
    }

    @Override
    public Vehicle cloneVehicleFromTemplate(UUID templateId, String newLicensePlate) {
        var template = repository.findById(templateId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown template vehicle: " + templateId));
        var clone = template.cloneWithNewPlate(UUID.randomUUID(), newLicensePlate);
        repository.registerVehicle(clone);
        return clone;
    }

    @Override
    public boolean removeVehicle(UUID vehicleId) {
        return repository.removeById(vehicleId);
    }

    @Override
    public List<Vehicle> listVehicles() {
        return repository.findAll();
    }

    @Override
    public Optional<Vehicle> findByLicensePlate(String licensePlate) {
        return repository.findByLicensePlate(licensePlate);
    }

    @Override
    public boolean submitTelemetry(TelemetryPing ping) {
        return trackingService.processTelemetry(ping);
    }

    @Override
    public AccessRole currentRole() {
        return session.currentRole();
    }

    @Override
    public void switchRole(AccessRole role) {
        session.setRole(role);
    }

    @Override
    public FleetConfigManager configuration() {
        return config;
    }
}

