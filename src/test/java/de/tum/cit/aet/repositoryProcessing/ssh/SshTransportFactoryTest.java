package de.tum.cit.aet.repositoryProcessing.ssh;

import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.digest.BuiltinDigests;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.server.Environment;
import org.apache.sshd.server.ExitCallback;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.channel.ChannelSession;
import org.apache.sshd.server.command.Command;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.TransportException;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.transport.UploadPack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Clones over a real SSH connection from an in-process SSH server that serves a local repository,
 * to check public-key authentication and host key verification end to end.
 */
class SshTransportFactoryTest {

    @TempDir
    Path tmp;

    private final KeyPair hostKey = SshKeyPairs.generate();
    private final KeyPair clientKey = SshKeyPairs.generate();
    private SshServer server;
    private Git source;
    private String repoUri;

    @BeforeEach
    void setUp() throws Exception {
        source = Git.init().setDirectory(tmp.resolve("source").toFile()).call();
        Files.writeString(tmp.resolve("source/README.md"), "hello");
        source.add().addFilepattern("README.md").call();
        source.commit().setMessage("Initial commit").setAuthor("a", "a@example.com").setCommitter("a", "a@example.com")
                .setSign(false).call();

        server = SshServer.setUpDefaultServer();
        server.setHost("localhost");
        server.setPort(0);
        server.setKeyPairProvider(KeyPairProvider.wrap(hostKey));
        server.setPublickeyAuthenticator((user, key, session) -> "git".equals(user)
                && KeyUtils.compareKeys(key, clientKey.getPublic()));
        server.setCommandFactory((channel, command) -> new UploadPackCommand(source.getRepository()));
        server.start();
        repoUri = "ssh://git@localhost:" + server.getPort() + "/PROJ/proj-team.git";
    }

    @AfterEach
    void tearDown() throws Exception {
        server.stop(true);
        source.close();
    }

    private String fingerprint(KeyPair keyPair) {
        return KeyUtils.getFingerPrint(BuiltinDigests.sha256, keyPair.getPublic());
    }

    private void cloneWith(KeyPair key, Set<String> fingerprints, Path target) throws Exception {
        try (SshTransportFactory.SshTransportConfig ssh = SshTransportFactory.callbackFor(key, fingerprints);
             Git ignored = Git.cloneRepository().setURI(repoUri).setDirectory(target.toFile())
                     .setTransportConfigCallback(ssh).call()) {
            // cloned
        }
    }

    @Test
    void clone_succeedsWithRegisteredKeyAndKnownHostKey() throws Exception {
        Path target = tmp.resolve("clone");

        cloneWith(clientKey, Set.of(fingerprint(hostKey)), target);

        assertThat(target.resolve("README.md")).hasContent("hello");
    }

    @Test
    void clone_refusesUnknownHostKey() {
        Set<String> otherHost = Set.of(fingerprint(SshKeyPairs.generate()));

        assertThatThrownBy(() -> cloneWith(clientKey, otherHost, tmp.resolve("clone")))
                .isInstanceOf(TransportException.class);
    }

    @Test
    void clone_refusesWhenNoFingerprints() {
        assertThatThrownBy(() -> cloneWith(clientKey, Set.of(), tmp.resolve("clone")))
                .isInstanceOf(TransportException.class);
    }

    @Test
    void clone_failsWithUnregisteredClientKey() {
        assertThatThrownBy(() -> cloneWith(SshKeyPairs.generate(), Set.of(fingerprint(hostKey)), tmp.resolve("clone")))
                .isInstanceOf(TransportException.class);
    }

    /** Serves {@code git-upload-pack} for one repository, whatever path is requested. */
    private static final class UploadPackCommand implements Command {

        private final Repository repository;
        private InputStream in;
        private OutputStream out;
        private OutputStream err;
        private ExitCallback exitCallback;

        UploadPackCommand(Repository repository) {
            this.repository = repository;
        }

        @Override
        public void setInputStream(InputStream in) {
            this.in = in;
        }

        @Override
        public void setOutputStream(OutputStream out) {
            this.out = out;
        }

        @Override
        public void setErrorStream(OutputStream err) {
            this.err = err;
        }

        @Override
        public void setExitCallback(ExitCallback callback) {
            this.exitCallback = callback;
        }

        @Override
        public void start(ChannelSession channel, Environment env) {
            Thread thread = new Thread(() -> {
                try {
                    new UploadPack(repository).upload(in, out, err);
                    out.flush();
                    exitCallback.onExit(0);
                } catch (Exception e) {
                    exitCallback.onExit(1, e.getMessage());
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        @Override
        public void destroy(ChannelSession channel) {
            // nothing to release
        }
    }
}
