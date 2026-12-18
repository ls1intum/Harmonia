package de.tum.cit.aet.repositoryProcessing.ssh;

import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.digest.BuiltinDigests;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.security.PublicKey;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class FingerprintServerKeyDatabaseTest {

    private static final InetSocketAddress ADDRESS = InetSocketAddress.createUnresolved("artemis.tum.de", 7921);

    @Test
    void accept_acceptsMatchingFingerprint() {
        PublicKey serverKey = SshKeyPairs.generate().getPublic();
        String fingerprint = KeyUtils.getFingerPrint(BuiltinDigests.sha256, serverKey);

        var database = new FingerprintServerKeyDatabase(Set.of("SHA256:other", fingerprint));

        assertThat(database.accept("[artemis.tum.de]:7921", ADDRESS, serverKey, null, null)).isTrue();
        assertThat(database.lookup("[artemis.tum.de]:7921", ADDRESS, null)).isEmpty();
    }

    @Test
    void accept_rejectsUnknownKey() {
        PublicKey known = SshKeyPairs.generate().getPublic();
        PublicKey attacker = SshKeyPairs.generate().getPublic();

        var database = new FingerprintServerKeyDatabase(Set.of(KeyUtils.getFingerPrint(BuiltinDigests.sha256, known)));

        assertThat(database.accept("[artemis.tum.de]:7921", ADDRESS, attacker, null, null)).isFalse();
    }

    @Test
    void accept_rejectsWhenNoFingerprints() {
        var database = new FingerprintServerKeyDatabase(Set.of());

        assertThat(database.accept("[artemis.tum.de]:7921", ADDRESS, SshKeyPairs.generate().getPublic(), null, null)).isFalse();
    }
}
