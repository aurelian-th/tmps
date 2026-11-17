package client;

import domain.models.TelemetryPing;
import domain.models.VehicleType;
import domain.repository.AccessRole;
import domain.service.FleetOperations;

import java.time.Instant;
import java.util.Scanner;

public final class FleetConsoleTui {
    private final FleetOperations fleet;

    public FleetConsoleTui(FleetOperations fleet) {
        this.fleet = fleet;
    }

    public void run(Scanner scanner) {
        var running = true;
        while (running) {
            printMenu();
            System.out.print("Select option: ");
            if (!scanner.hasNextLine()) {
                break;
            }
            var choice = scanner.nextLine().strip();
            switch (choice) {
                case "1" -> handleRegisterVehicle(scanner);
                case "2" -> handleCloneVehicle(scanner);
                case "3" -> handleListVehicles();
                case "4" -> handleTelemetryPing(scanner);
                case "5" -> handleRemoveVehicle(scanner);
                case "6" -> handleSwitchRole(scanner);
                case "7" -> handleShowConfig();
                case "0", "exit", "quit" -> running = false;
                default -> System.out.println("Invalid option. Enter a number between 0 and 7.");
            }
            System.out.println();
        }
        System.out.println("Exiting ManaCar console.");
    }

    private void printMenu() {
        System.out.println("ManaCar fleet telemetry management");
        System.out.println("Active role: " + fleet.currentRole());
        System.out.println("1. Register custom vehicle");
        System.out.println("2. Clone vehicle from template");
        System.out.println("3. List registered fleet vehicles");
        System.out.println("4. Ingest telemetry ping");
        System.out.println("5. Remove vehicle");
        System.out.println("6. Switch operator access role");
        System.out.println("7. Inspect system configuration");
        System.out.println("0. Exit");
    }

    private void handleRegisterVehicle(Scanner scanner) {
        System.out.print("Enter license plate: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var plate = scanner.nextLine().strip();
        if (plate.isBlank()) {
            System.out.println("License plate cannot be blank.");
            return;
        }
        if (fleet.findByLicensePlate(plate).isPresent()) {
            System.out.printf("Vehicle with license plate %s is already registered.%n", plate);
            return;
        }

        System.out.println("Select vehicle type:");
        System.out.println("1. Scooter");
        System.out.println("2. Passenger car");
        System.out.println("3. Cargo van");
        System.out.print("Select type: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var type = parseVehicleType(scanner.nextLine().strip());

        System.out.print("Enter max speed in km/h: ");
        var speed = parseDoubleOrDefault(scanner, 110.0);
        if (speed <= 0) {
            System.out.println("Max speed must be strictly positive.");
            return;
        }

        System.out.print("Enter payload capacity in kg: ");
        var payload = parseDoubleOrDefault(scanner, 350.0);
        if (payload < 0) {
            System.out.println("Payload capacity cannot be negative.");
            return;
        }

        System.out.print("Enter battery capacity in kWh: ");
        var battery = parseDoubleOrDefault(scanner, 0.0);
        if (battery < 0) {
            System.out.println("Battery capacity cannot be negative.");
            return;
        }

        try {
            var vehicle = fleet.registerCustomVehicle(plate, type, speed, payload, battery);
            System.out.println("Registered vehicle: " + vehicle);
        } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
            System.out.println("Operation failed: " + e.getMessage());
        }
    }

    private void handleCloneVehicle(Scanner scanner) {
        var vehicles = fleet.listVehicles();
        if (vehicles.isEmpty()) {
            System.out.println("No vehicles registered to clone from.");
            return;
        }

        System.out.println("Available template vehicles:");
        for (var i = 0; i < vehicles.size(); i++) {
            System.out.printf("%d. %s%n", i + 1, vehicles.get(i));
        }
        System.out.print("Select vehicle index: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var indexStr = scanner.nextLine().strip();

        try {
            var index = Integer.parseInt(indexStr) - 1;
            if (index < 0 || index >= vehicles.size()) {
                System.out.println("Index out of range.");
                return;
            }
            var template = vehicles.get(index);
            System.out.print("Enter new license plate: ");
            if (!scanner.hasNextLine()) {
                return;
            }
            var newPlate = scanner.nextLine().strip();
            if (newPlate.isBlank()) {
                System.out.println("License plate cannot be blank.");
                return;
            }
            if (fleet.findByLicensePlate(newPlate).isPresent()) {
                System.out.printf("Vehicle with license plate %s is already registered.%n", newPlate);
                return;
            }

            var clone = fleet.cloneVehicleFromTemplate(template.id(), newPlate);
            System.out.println("Cloned vehicle: " + clone);
        } catch (NumberFormatException e) {
            System.out.println("Invalid number format.");
        } catch (SecurityException | IllegalArgumentException e) {
            System.out.println("Operation failed: " + e.getMessage());
        }
    }

    private void handleListVehicles() {
        var vehicles = fleet.listVehicles();
        if (vehicles.isEmpty()) {
            System.out.println("Fleet is empty.");
            return;
        }
        System.out.printf("Registered fleet vehicles: %d units%n", vehicles.size());
        for (var vehicle : vehicles) {
            System.out.println(" - " + vehicle);
        }
    }

    private void handleTelemetryPing(Scanner scanner) {
        System.out.print("Enter vehicle license plate: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var plate = scanner.nextLine().strip();
        if (plate.isBlank()) {
            System.out.println("License plate cannot be blank.");
            return;
        }

        var vehicleOpt = fleet.findByLicensePlate(plate);
        if (vehicleOpt.isEmpty()) {
            System.out.println("No vehicle found with license plate: " + plate);
            return;
        }

        var vehicle = vehicleOpt.get();
        System.out.print("Enter current speed in km/h: ");
        var speed = parseDoubleOrDefault(scanner, 50.0);
        if (speed < 0) {
            System.out.println("Speed cannot be negative.");
            return;
        }

        var ping = new TelemetryPing(vehicle.id(), 47.0245, 28.8322, speed, Instant.now());
        var compliant = fleet.submitTelemetry(ping);
        if (compliant) {
            System.out.printf("Telemetry compliant: %.1f km/h within limit %.1f km/h.%n",
                    speed, vehicle.maxSpeedKmh() + fleet.configuration().speedToleranceKmh());
        }
    }

    private void handleRemoveVehicle(Scanner scanner) {
        System.out.print("Enter license plate to remove: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var plate = scanner.nextLine().strip();
        if (plate.isBlank()) {
            System.out.println("License plate cannot be blank.");
            return;
        }

        var vehicleOpt = fleet.findByLicensePlate(plate);
        if (vehicleOpt.isEmpty()) {
            System.out.println("No vehicle found with license plate: " + plate);
            return;
        }

        try {
            if (fleet.removeVehicle(vehicleOpt.get().id())) {
                System.out.println("Removed vehicle: " + plate);
            } else {
                System.out.println("Failed to remove vehicle.");
            }
        } catch (SecurityException e) {
            System.out.println("Operation failed: " + e.getMessage());
        }
    }

    private void handleSwitchRole(Scanner scanner) {
        System.out.println("Current role: " + fleet.currentRole());
        System.out.println("1. ADMIN");
        System.out.println("2. VIEWER");
        System.out.print("Select role: ");
        if (!scanner.hasNextLine()) {
            return;
        }
        var choice = scanner.nextLine().strip();
        switch (choice) {
            case "1", "ADMIN" -> fleet.switchRole(AccessRole.ADMIN);
            case "2", "VIEWER" -> fleet.switchRole(AccessRole.VIEWER);
            default -> {
                System.out.println("Invalid role selection.");
                return;
            }
        }
        System.out.println("Operator role updated to: " + fleet.currentRole());
    }

    private void handleShowConfig() {
        var config = fleet.configuration();
        System.out.println("Fleet configuration:");
        System.out.println(" - System version: " + config.systemVersion());
        System.out.println(" - Fleet region: " + config.fleetRegion());
        System.out.println(" - Ingestion interval: " + config.telemetryPingIntervalSec() + " s");
        System.out.println(" - Speed tolerance: " + config.speedToleranceKmh() + " km/h");
    }

    private VehicleType parseVehicleType(String input) {
        var normalized = input.strip().toUpperCase();
        return switch (normalized) {
            case "1", "SCOOTER" -> VehicleType.SCOOTER;
            case "2", "CAR", "PASSENGER_CAR", "PASSENGER CAR" -> VehicleType.PASSENGER_CAR;
            case "3", "VAN", "CARGO_VAN", "CARGO VAN" -> VehicleType.CARGO_VAN;
            default -> VehicleType.PASSENGER_CAR;
        };
    }

    private double parseDoubleOrDefault(Scanner scanner, double defaultValue) {
        if (!scanner.hasNextLine()) {
            return defaultValue;
        }
        var input = scanner.nextLine().strip();
        if (input.isBlank()) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(input);
        } catch (NumberFormatException e) {
            System.out.println("Invalid numeric input. Using default: " + defaultValue);
            return defaultValue;
        }
    }
}

