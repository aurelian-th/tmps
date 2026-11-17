package domain.service;

import domain.models.TelemetryPing;

public final class GeoTagAlertDecorator extends AlertDispatcherDecorator {
    public GeoTagAlertDecorator(AlertDispatcherPort wrapped) {
        super(wrapped);
    }

    @Override
    public void dispatchAlert(TelemetryPing ping, String message) {
        var tagged = "%s | coords: %.4f, %.4f".formatted(message, ping.latitude(), ping.longitude());
        wrapped().dispatchAlert(ping, tagged);
    }
}

