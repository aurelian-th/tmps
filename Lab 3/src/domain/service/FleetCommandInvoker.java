package domain.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.Optional;

public final class FleetCommandInvoker {
    private final Deque<FleetCommand> history = new ArrayDeque<>();

    public void executeCommand(FleetCommand command) {
        Objects.requireNonNull(command);
        command.execute();
        history.push(command);
    }

    public Optional<FleetCommand> undoLast() {
        if (history.isEmpty()) {
            return Optional.empty();
        }
        var command = history.pop();
        command.undo();
        return Optional.of(command);
    }
}

