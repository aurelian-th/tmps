package domain.service;

public interface FleetCommand {
    void execute();

    void undo();

    String description();
}

