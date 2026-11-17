package domain.service;

import domain.models.TelemetryPing;
import domain.models.Vehicle;
import domain.models.VehicleType;
import domain.repository.AccessRole;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FleetOperations {
    Vehicle registerCustomVehicle(
            String licensePlate,
            VehicleType type,
            double maxSpeedKmh,
            double payloadCapacityKg,
            double batteryCapacityKwh);

    Vehicle cloneVehicleFromTemplate(UUID templateId, String newLicensePlate);

    boolean removeVehicle(UUID vehicleId);

    List<Vehicle> listVehicles();

    Optional<Vehicle> findByLicensePlate(String licensePlate);

    boolean submitTelemetry(TelemetryPing ping);

    AccessRole currentRole();

    void switchRole(AccessRole role);

    FleetConfigManager configuration();
}

