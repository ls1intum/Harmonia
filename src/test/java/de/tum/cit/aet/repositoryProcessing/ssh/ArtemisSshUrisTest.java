package de.tum.cit.aet.repositoryProcessing.ssh;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArtemisSshUrisTest {

    private static final String HTTPS_URI =
            "https://artemis.tum.de/git/ITP2526ITP2526PROJECTWORK/itp2526itp2526projectwork-teamseven.git";
    private static final String SSH_URI =
            "ssh://git@artemis.tum.de:7921/ITP2526ITP2526PROJECTWORK/itp2526itp2526projectwork-teamseven.git";

    @Test
    void toSshUri_mapsHttpsGitPath() {
        assertThat(ArtemisSshUris.toSshUri(HTTPS_URI, "ssh://git@artemis.tum.de:7921/")).isEqualTo(SSH_URI);
    }

    @Test
    void toSshUri_handlesEdgeForms() {
        assertThat(ArtemisSshUris.toSshUri(HTTPS_URI, "ssh://git@artemis.tum.de:7921")).isEqualTo(SSH_URI);
        assertThat(ArtemisSshUris.toSshUri(SSH_URI, "ssh://git@artemis.tum.de:7921/")).isEqualTo(SSH_URI);
        assertThat(ArtemisSshUris.toSshUri(HTTPS_URI + "/", "ssh://git@artemis.tum.de:7921/")).isEqualTo(SSH_URI);
        // A username in the HTTPS URI does not end up in the SSH URI
        assertThat(ArtemisSshUris.toSshUri(
                "https://ge64zoh@artemis.tum.de/git/ITP2526ITP2526PROJECTWORK/itp2526itp2526projectwork-teamseven.git",
                "ssh://git@artemis.tum.de:7921/")).isEqualTo(SSH_URI);
        assertThatThrownBy(() -> ArtemisSshUris.toSshUri("https://host/x/repo.git", "ssh://git@host:7921/"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("https://host/x/repo.git");
        assertThatThrownBy(() -> ArtemisSshUris.toSshUri("https://host/git/", "ssh://git@host:7921/"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("https://host/git/");
    }
}
