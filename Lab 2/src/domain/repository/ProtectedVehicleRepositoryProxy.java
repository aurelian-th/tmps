package domain.repository;

import domain.models.Vehicle;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class ProtectedVehicleRepositoryProxy implements VehicleRepository {
    private final VehicleRepository target;
    private final OperatorSession session;

    public ProtectedVehicleRepositoryProxy(VehicleRepository target, OperatorSession session) {
        this.target = Objects.requireNonNull(target);
        this.session = Objects.requireNonNull(session);
    }

    @Override
    public void registerVehicle(Vehicle vehicle) {
        requireAdmin("register vehicle");
        target.registerVehicle(vehicle);
    }

    @Override
    public Optional<Vehicle> findById(UUID id) {
        return target.findById(id);
    }

    @Override
    public Optional<Vehicle> findByLicensePlate(String licensePlate) {
        return target.findByLicensePlate(licensePlate);
    }

    @Override
    public List<Vehicle> findAll() {
        return target.findAll();
    }

    @Override
    public boolean removeById(UUID id) {
        requireAdmin("remove vehicle");
        return target.removeById(id);
    }

    private void requireAdmin(String action) {
        if (session.currentRole() != AccessRole.ADMIN) {
            throw new SecurityException("Access denied for role %s: cannot %s".formatted(session.currentRole(), action));
        }
    }
}

