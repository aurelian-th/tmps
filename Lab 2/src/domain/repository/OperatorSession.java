package domain.repository;

import java.util.Objects;

public final class OperatorSession {
    private AccessRole role;

    public OperatorSession(AccessRole initialRole) {
        this.role = Objects.requireNonNull(initialRole);
    }

    public AccessRole currentRole() {
        return role;
    }

    public void setRole(AccessRole role) {
        this.role = Objects.requireNonNull(role);
    }
}

