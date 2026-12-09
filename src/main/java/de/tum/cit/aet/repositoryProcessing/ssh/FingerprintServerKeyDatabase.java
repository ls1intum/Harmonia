package de.tum.cit.aet.repositoryProcessing.ssh;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.digest.BuiltinDigests;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.sshd.ServerKeyDatabase;

import java.net.InetSocketAddress;
import java.security.PublicKey;
import java.util.List;
import java.util.Set;

/**
 * Accepts an SSH server only if its host key matches one of the SHA-256 fingerprints Artemis publishes.
 * No known_hosts file is read or written, and an empty fingerprint set rejects every server.
 */
@Slf4j
public class FingerprintServerKeyDatabase implements ServerKeyDatabase {

    private final Set<String> sha256Fingerprints;

    /**
     * Creates the database.
     *
     * @param sha256Fingerprints the accepted fingerprints in the form {@code SHA256:...}
     */
    public FingerprintServerKeyDatabase(Set<String> sha256Fingerprints) {
        this.sha256Fingerprints = sha256Fingerprints == null ? Set.of() : Set.copyOf(sha256Fingerprints);
    }

    @Override
    public List<PublicKey> lookup(String connectAddress, InetSocketAddress remoteAddress, Configuration config) {
        return List.of();
    }

    @Override
    public boolean accept(String connectAddress, InetSocketAddress remoteAddress, PublicKey serverKey,
                          Configuration config, CredentialsProvider provider) {
        if (serverKey == null || sha256Fingerprints.isEmpty()) {
            log.warn("Refusing SSH connection to {}: Artemis published no host key fingerprints", connectAddress);
            return false;
        }
        String fingerprint = KeyUtils.getFingerPrint(BuiltinDigests.sha256, serverKey);
        if (!sha256Fingerprints.contains(fingerprint)) {
            log.warn("Refusing SSH connection to {}: host key {} is not one of the fingerprints Artemis publishes",
                    connectAddress, fingerprint);
            return false;
        }
        return true;
    }
}
