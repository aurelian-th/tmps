package domain.service;

import domain.models.Vehicle;
import domain.repository.VehicleRepository;
import java.util.Objects;

public final class RemoveVehicleCommand implements FleetCommand {
    private final VehicleRepository repository;
    private final Vehicle vehicle;

    public RemoveVehicleCommand(VehicleRepository repository, Vehicle vehicle) {
        this.repository = Objects.requireNonNull(repository);
        this.vehicle = Objects.requireNonNull(vehicle);
    }

    @Override
    public void execute() {
        repository.removeById(vehicle.id());
    }

    @Override
    public void undo() {
        repository.registerVehicle(vehicle);
    }

    @Override
    public String description() {
        return "Remove vehicle " + vehicle.licensePlate();
    }
}

