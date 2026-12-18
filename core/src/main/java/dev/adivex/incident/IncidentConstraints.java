package dev.adivex.incident;

import org.hibernate.exception.ConstraintViolationException;

public final class IncidentConstraints {

    private IncidentConstraints() {
    }

    public static boolean isDuplicateActiveIncident(
            Throwable exception) {

        Throwable cause = exception;

        while (cause != null) {

            if (cause instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState())
                    && "uq_active_incident".equals(
                            violation.getConstraintName())) {

                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }
}