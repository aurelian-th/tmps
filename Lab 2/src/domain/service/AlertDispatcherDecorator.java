package domain.service;

import java.util.Objects;

public abstract class AlertDispatcherDecorator implements AlertDispatcherPort {
    private final AlertDispatcherPort wrapped;

    protected AlertDispatcherDecorator(AlertDispatcherPort wrapped) {
        this.wrapped = Objects.requireNonNull(wrapped);
    }

    protected AlertDispatcherPort wrapped() {
        return wrapped;
    }
}

