package domain.service;

import domain.models.Vehicle;
import domain.repository.VehicleRepository;
import java.util.Objects;

public final class RegisterVehicleCommand implements FleetCommand {
    private final VehicleRepository repository;
    private final Vehicle vehicle;

    public RegisterVehicleCommand(VehicleRepository repository, Vehicle vehicle) {
        this.repository = Objects.requireNonNull(repository);
        this.vehicle = Objects.requireNonNull(vehicle);
    }

    @Override
    public void execute() {
        repository.registerVehicle(vehicle);
    }

    @Override
    public void undo() {
        repository.removeById(vehicle.id());
    }

    @Override
    public String description() {
        return "Register vehicle " + vehicle.licensePlate();
    }
}

