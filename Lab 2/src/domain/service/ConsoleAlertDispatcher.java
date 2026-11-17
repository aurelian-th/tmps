package domain.service;

import domain.models.TelemetryPing;

public final class ConsoleAlertDispatcher implements AlertDispatcherPort {
    @Override
    public void dispatchAlert(TelemetryPing ping, String message) {
        System.out.printf("[alert] timestamp: %s | speed: %.1f km/h | reason: %s%n",
                ping.timestamp(), ping.speedKmh(), message);
    }
}

