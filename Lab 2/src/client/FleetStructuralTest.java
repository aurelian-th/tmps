package client;

import domain.models.TelemetryPing;
import domain.models.Vehicle;
import domain.models.VehicleType;
import domain.repository.AccessRole;
import domain.repository.InMemoryVehicleRepository;
import domain.repository.OperatorSession;
import domain.repository.ProtectedVehicleRepositoryProxy;
import domain.repository.VehicleRepository;
import domain.service.AlertDispatcherPort;
import domain.service.FleetConfigManager;
import domain.service.FleetOperations;
import domain.service.FleetOperationsFacade;
import domain.service.FleetTrackingService;
import domain.service.GeoTagAlertDecorator;
import domain.service.SpeedLimitRule;
import domain.service.UrgentTagAlertDecorator;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class FleetStructuralTest {
    public static void main(String[] args) {
        testDecoratorAddsResponsibilities();
        testDecoratorsStackInAnyOrder();
        testProxyBlocksUnauthorizedWrites();
        testProxyAllowsAuthorizedCalls();
        testFacadeDelegatesVehicleLifecycle();
        testFacadeDelegatesTelemetryAndAlerts();
        System.out.println("All 6 structural pattern unit tests passed.");
    }

    private static void testDecoratorAddsResponsibilities() {
        var captured = new ArrayList<String>();
        AlertDispatcherPort sink = (ping, msg) -> captured.add(msg);
        AlertDispatcherPort decorated = new UrgentTagAlertDecorator(new GeoTagAlertDecorator(sink));

        var ping = new TelemetryPing(UUID.randomUUID(), 47.0290, 28.8390, 99.0, Instant.now());
        decorated.dispatchAlert(ping, "Speed limit exceeded");

        if (captured.size() != 1) {
            throw new AssertionError("Expected exactly one dispatched alert");
        }
        var delivered = captured.getFirst();
        if (!delivered.startsWith("[URGENT] ") || !delivered.contains("coords: 47.0290, 28.8390")) {
            throw new AssertionError("Decorated alert missing urgent tag or coordinates: " + delivered);
        }
        System.out.println("PASS: testDecoratorAddsResponsibilities");
    }

    private static void testDecoratorsStackInAnyOrder() {
        var firstOrderSink = new ArrayList<String>();
        var secondOrderSink = new ArrayList<String>();

        AlertDispatcherPort orderOne = new UrgentTagAlertDecorator(
                new GeoTagAlertDecorator((ping, msg) -> firstOrderSink.add(msg)));
        AlertDispatcherPort orderTwo = new GeoTagAlertDecorator(
                new UrgentTagAlertDecorator((ping, msg) -> secondOrderSink.add(msg)));

        var ping = new TelemetryPing(UUID.randomUUID(), 47.0290, 28.8390, 105.0, Instant.now());
        orderOne.dispatchAlert(ping, "Overspeed");
        orderTwo.dispatchAlert(ping, "Overspeed");

        var msgOne = firstOrderSink.getFirst();
        var msgTwo = secondOrderSink.getFirst();
        if (!msgOne.equals(msgTwo)) {
            throw new AssertionError("Stacked decorators produced inconsistent output: %s vs %s".formatted(msgOne, msgTwo));
        }
        System.out.println("PASS: testDecoratorsStackInAnyOrder");
    }

    private static void testProxyBlocksUnauthorizedWrites() {
        var realRepo = new InMemoryVehicleRepository();
        var existing = Vehicle.builder().licensePlate("MD-001").type(VehicleType.SCOOTER).maxSpeedKmh(25.0).build();
        realRepo.registerVehicle(existing);

        var session = new OperatorSession(AccessRole.VIEWER);
        VehicleRepository proxy = new ProtectedVehicleRepositoryProxy(realRepo, session);

        if (proxy.findAll().size() != 1 || proxy.findById(existing.id()).isEmpty()) {
            throw new AssertionError("Proxy should allow read operations for VIEWER");
        }

        var blockedRegister = false;
        try {
            proxy.registerVehicle(Vehicle.builder().licensePlate("MD-002").build());
        } catch (SecurityException expected) {
            blockedRegister = true;
        }
        if (!blockedRegister) {
            throw new AssertionError("Proxy failed to block unauthorized registerVehicle");
        }

        var blockedRemove = false;
        try {
            proxy.removeById(existing.id());
        } catch (SecurityException expected) {
            blockedRemove = true;
        }
        if (!blockedRemove || realRepo.findAll().size() != 1) {
            throw new AssertionError("Proxy failed to block unauthorized removeById");
        }
        System.out.println("PASS: testProxyBlocksUnauthorizedWrites");
    }

    private static void testProxyAllowsAuthorizedCalls() {
        var realRepo = new InMemoryVehicleRepository();
        var session = new OperatorSession(AccessRole.ADMIN);
        VehicleRepository proxy = new ProtectedVehicleRepositoryProxy(realRepo, session);

        var car = Vehicle.builder().licensePlate("MD-ADM-1").type(VehicleType.PASSENGER_CAR).maxSpeedKmh(130.0).build();
        proxy.registerVehicle(car);

        if (!proxy.findById(car.id()).map(Vehicle::licensePlate).orElse("").equals("MD-ADM-1")) {
            throw new AssertionError("Proxy failed to return registered vehicle via findById");
        }
        if (proxy.findAll().size() != 1 || realRepo.findByLicensePlate("MD-ADM-1").isEmpty()) {
            throw new AssertionError("Proxy did not forward registerVehicle/findAll to target repository");
        }
        if (!proxy.removeById(car.id()) || !realRepo.findAll().isEmpty()) {
            throw new AssertionError("Proxy did not forward removeById to target repository");
        }
        System.out.println("PASS: testProxyAllowsAuthorizedCalls");
    }

    private static void testFacadeDelegatesVehicleLifecycle() {
        var callOrder = new ArrayList<String>();
        var backing = new InMemoryVehicleRepository();
        VehicleRepository spyRepo = new VehicleRepository() {
            @Override
            public void registerVehicle(Vehicle vehicle) {
                callOrder.add("register:" + vehicle.licensePlate());
                backing.registerVehicle(vehicle);
            }

            @Override
            public Optional<Vehicle> findById(UUID id) {
                callOrder.add("findById");
                return backing.findById(id);
            }

            @Override
            public Optional<Vehicle> findByLicensePlate(String licensePlate) {
                callOrder.add("findByPlate:" + licensePlate);
                return backing.findByLicensePlate(licensePlate);
            }

            @Override
            public List<Vehicle> findAll() {
                return backing.findAll();
            }

            @Override
            public boolean removeById(UUID id) {
                callOrder.add("removeById");
                return backing.removeById(id);
            }
        };

        var service = new FleetTrackingService(spyRepo, (p, m) -> {}, List.of(new SpeedLimitRule(3.0)));
        FleetOperations facade = new FleetOperationsFacade(
                spyRepo,
                service,
                new OperatorSession(AccessRole.ADMIN),
                FleetConfigManager.getInstance());

        var van = facade.registerCustomVehicle("MD-FAC-1", VehicleType.CARGO_VAN, 90.0, 1500.0, 0.0);
        facade.cloneVehicleFromTemplate(van.id(), "MD-FAC-2");
        facade.removeVehicle(van.id());

        var expected = List.of("register:MD-FAC-1", "findById", "register:MD-FAC-2", "removeById");
        if (!callOrder.equals(expected)) {
            throw new AssertionError("Facade subsystem call order mismatch: " + callOrder);
        }
        System.out.println("PASS: testFacadeDelegatesVehicleLifecycle");
    }

    private static void testFacadeDelegatesTelemetryAndAlerts() {
        var alerts = new ArrayList<String>();
        var repo = new InMemoryVehicleRepository();
        var session = new OperatorSession(AccessRole.ADMIN);
        var proxy = new ProtectedVehicleRepositoryProxy(repo, session);
        AlertDispatcherPort decorated = new UrgentTagAlertDecorator(
                new GeoTagAlertDecorator((ping, msg) -> alerts.add(msg)));
        var service = new FleetTrackingService(proxy, decorated, List.of(new SpeedLimitRule(3.0)));
        FleetOperations facade = new FleetOperationsFacade(proxy, service, session, FleetConfigManager.getInstance());

        var scooter = facade.registerCustomVehicle("MD-SC-77", VehicleType.SCOOTER, 25.0, 15.0, 2.8);
        var ok = facade.submitTelemetry(new TelemetryPing(scooter.id(), 47.0, 28.8, 24.0, Instant.now()));
        var violation = facade.submitTelemetry(new TelemetryPing(scooter.id(), 47.0290, 28.8390, 40.0, Instant.now()));

        if (!ok || violation || alerts.size() != 1) {
            throw new AssertionError("Facade failed to delegate telemetry evaluation to alert chain");
        }
        if (!alerts.getFirst().startsWith("[URGENT] ")) {
            throw new AssertionError("Alert was not processed through decorated dispatcher");
        }
        System.out.println("PASS: testFacadeDelegatesTelemetryAndAlerts");
    }
}

