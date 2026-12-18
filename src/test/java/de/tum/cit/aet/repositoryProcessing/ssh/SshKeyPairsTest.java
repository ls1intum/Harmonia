package de.tum.cit.aet.repositoryProcessing.ssh;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;

import static org.assertj.core.api.Assertions.assertThat;

class SshKeyPairsTest {

    @Test
    void generate_producesP384EcKey() {
        KeyPair kp = SshKeyPairs.generate();
        assertThat(kp.getPublic()).isInstanceOf(ECPublicKey.class);
        assertThat(((ECPublicKey) kp.getPublic()).getParams().getCurve().getField().getFieldSize()).isEqualTo(384);
    }

    @Test
    void toOpenSshPublicKey_usesNistp384Prefix() {
        assertThat(SshKeyPairs.toOpenSshPublicKey(SshKeyPairs.generate().getPublic())).startsWith("ecdsa-sha2-nistp384 AAAA");
    }

    @Test
    void encodeDecode_roundTrips() {
        KeyPair kp = SshKeyPairs.generate();
        KeyPair back = SshKeyPairs.decode(SshKeyPairs.encodePrivateKey(kp.getPrivate()),
                SshKeyPairs.toOpenSshPublicKey(kp.getPublic()));
        assertThat(back.getPrivate().getEncoded()).isEqualTo(kp.getPrivate().getEncoded());
        assertThat(back.getPublic().getEncoded()).isEqualTo(kp.getPublic().getEncoded());
    }
}
