package domain.service;

import domain.models.TelemetryPing;

public final class UrgentTagAlertDecorator extends AlertDispatcherDecorator {
    public UrgentTagAlertDecorator(AlertDispatcherPort wrapped) {
        super(wrapped);
    }

    @Override
    public void dispatchAlert(TelemetryPing ping, String message) {
        wrapped().dispatchAlert(ping, "[URGENT] " + message);
    }
}

