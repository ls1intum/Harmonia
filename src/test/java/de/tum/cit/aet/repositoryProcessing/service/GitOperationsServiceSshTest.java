package de.tum.cit.aet.repositoryProcessing.service;

import de.tum.cit.aet.artemis.ArtemisClientService;
import de.tum.cit.aet.core.config.HarmoniaProperties;
import de.tum.cit.aet.repositoryProcessing.ssh.SshKeyProvisioningService;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GitOperationsServiceSshTest {

    private static final String SSH_URI = "ssh://git@artemis.tum.de:7921/ITP2526/itp2526-teamseven.git";

    private final GitOperationsService service = new GitOperationsService(mock(ArtemisClientService.class),
            mock(HarmoniaProperties.class), mock(GitRateLimiter.class), mock(SshKeyProvisioningService.class));

    @Test
    void pull_rewritesHttpsOriginToSsh(@TempDir Path dir) throws Exception {
        try (Git git = Git.init().setDirectory(dir.toFile()).call()) {
            git.remoteAdd().setName("origin").setUri(new URIish("https://artemis.tum.de/git/ITP2526/itp2526-teamseven.git")).call();

            service.ensureSshOrigin(git, SSH_URI);

            assertThat(git.getRepository().getConfig().getString("remote", "origin", "url")).isEqualTo(SSH_URI);
        }
    }

    @Test
    void pull_rewritesSshOriginWhenEndpointChanged(@TempDir Path dir) throws Exception {
        try (Git git = Git.init().setDirectory(dir.toFile()).call()) {
            // Artemis moved its SSH port since the repository was cloned
            git.remoteAdd().setName("origin").setUri(new URIish("ssh://git@artemis.tum.de:7999/ITP2526/itp2526-teamseven.git")).call();

            service.ensureSshOrigin(git, SSH_URI);

            assertThat(git.getRepository().getConfig().getString("remote", "origin", "url")).isEqualTo(SSH_URI);
        }
    }
}
