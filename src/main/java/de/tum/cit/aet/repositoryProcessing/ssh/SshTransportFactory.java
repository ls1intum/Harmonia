package de.tum.cit.aet.repositoryProcessing.ssh;

import org.eclipse.jgit.api.TransportConfigCallback;
import org.eclipse.jgit.transport.SshTransport;
import org.eclipse.jgit.transport.Transport;
import org.eclipse.jgit.transport.sshd.SshdSessionFactory;
import org.eclipse.jgit.transport.sshd.SshdSessionFactoryBuilder;
import org.eclipse.jgit.util.FileUtils;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.security.KeyPair;
import java.util.List;
import java.util.Set;

/**
 * Builds the JGit SSH configuration for one Git command: public-key authentication with the instructor's
 * Harmonia key, and host key verification against the fingerprints Artemis publishes.
 * Nothing is read from or written to the user's {@code ~/.ssh}.
 */
public final class SshTransportFactory {

    private SshTransportFactory() {
    }

    /**
     * Creates the transport configuration for one Git command. Close it after the command to release the
     * SSH session factory and delete its temporary directory.
     *
     * @param keyPair      the instructor's key pair
     * @param fingerprints the accepted SHA-256 host key fingerprints
     * @return a callback to pass to {@code setTransportConfigCallback}
     */
    public static SshTransportConfig callbackFor(KeyPair keyPair, Set<String> fingerprints) {
        File tmp;
        try {
            tmp = Files.createTempDirectory("harmonia-ssh").toFile();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create a temporary SSH directory", e);
        }
        SshdSessionFactory factory = new SshdSessionFactoryBuilder()
                .setHomeDirectory(tmp)
                .setSshDirectory(tmp)
                .setPreferredAuthentications("publickey")
                .setDefaultKeysProvider(dir -> List.of(keyPair))
                .setServerKeyDatabase((home, sshDir) -> new FingerprintServerKeyDatabase(fingerprints))
                .build(null);
        return new SshTransportConfig(factory, tmp);
    }

    /**
     * JGit transport callback bound to one SSH session factory.
     */
    public static final class SshTransportConfig implements TransportConfigCallback, AutoCloseable {

        private final SshdSessionFactory factory;
        private final File tmp;

        private SshTransportConfig(SshdSessionFactory factory, File tmp) {
            this.factory = factory;
            this.tmp = tmp;
        }

        @Override
        public void configure(Transport transport) {
            if (transport instanceof SshTransport sshTransport) {
                sshTransport.setSshSessionFactory(factory);
            }
        }

        @Override
        public void close() {
            factory.close();
            try {
                FileUtils.delete(tmp, FileUtils.RECURSIVE | FileUtils.IGNORE_ERRORS);
            } catch (IOException e) {
                // IGNORE_ERRORS: nothing to do
            }
        }
    }
}
