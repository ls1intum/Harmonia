package de.tum.cit.aet.core.exceptions;

/**
 * Thrown when Harmonia cannot create, register, or load the SSH key it uses to access Artemis over Git.
 */
public class SshKeyProvisioningException extends RuntimeException {

    /**
     * Creates the exception with a detail message.
     *
     * @param message the detail message
     */
    public SshKeyProvisioningException(String message) {
        super(message);
    }

    /**
     * Creates the exception with a detail message and cause.
     *
     * @param message the detail message
     * @param cause   the cause
     */
    public SshKeyProvisioningException(String message, Throwable cause) {
        super(message, cause);
    }
}
