package de.tum.cit.aet.core.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * DTO holding Artemis authentication credentials.
 * Used to pass credentials through the application layers cleanly.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ArtemisCredentials(
        String serverUrl,
        String jwtToken,
        String username,
        String password
) {
    /**
     * Checks if the credentials contain valid authentication data.
     *
     * @return true if serverUrl and jwtToken are present
     */
    public boolean isValid() {
        return serverUrl != null && !serverUrl.isBlank()
                && jwtToken != null && !jwtToken.isBlank();
    }

    /**
     * Checks if the data needed for Git operations is available. Git runs over SSH with the instructor's
     * Harmonia key, which is looked up by server URL and username, so no password is needed.
     *
     * @return true if both serverUrl and username are present
     */
    public boolean hasGitCredentials() {
        return serverUrl != null && !serverUrl.isBlank()
                && username != null && !username.isBlank();
    }
}
