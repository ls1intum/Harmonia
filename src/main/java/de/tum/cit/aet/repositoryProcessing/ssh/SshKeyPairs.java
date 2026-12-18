package de.tum.cit.aet.repositoryProcessing.ssh;

import org.apache.sshd.common.config.keys.AuthorizedKeyEntry;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.PublicKeyEntryResolver;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * Helpers for the ECDSA P-384 key pairs Harmonia uses to access Artemis over SSH.
 * Artemis accepts only RSA (at least 3072 bits) or ECDSA on nistp384/nistp521, so Ed25519 is not an option.
 */
public final class SshKeyPairs {

    private static final String ALGORITHM = "EC";
    private static final String CURVE = "secp384r1";

    private SshKeyPairs() {
    }

    /**
     * Generates a new ECDSA key pair on the secp384r1 curve.
     *
     * @return the generated key pair
     */
    public static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(ALGORITHM);
            generator.initialize(new ECGenParameterSpec(CURVE));
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not generate an ECDSA P-384 key pair", e);
        }
    }

    /**
     * Formats a public key as an OpenSSH line, e.g. {@code ecdsa-sha2-nistp384 AAAA...}.
     *
     * @param key the public key
     * @return the OpenSSH representation without a comment
     */
    public static String toOpenSshPublicKey(PublicKey key) {
        return PublicKeyEntry.toString(key);
    }

    /**
     * Encodes a private key as Base64 of its PKCS#8 DER form.
     *
     * @param key the private key
     * @return the Base64-encoded PKCS#8 bytes
     */
    public static String encodePrivateKey(PrivateKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    /**
     * Rebuilds a key pair from its stored representations.
     *
     * @param base64Pkcs8PrivateKey the private key as produced by {@link #encodePrivateKey(PrivateKey)}
     * @param openSshPublicKey      the public key as produced by {@link #toOpenSshPublicKey(PublicKey)}
     * @return the decoded key pair
     */
    public static KeyPair decode(String base64Pkcs8PrivateKey, String openSshPublicKey) {
        try {
            byte[] pkcs8 = Base64.getDecoder().decode(base64Pkcs8PrivateKey);
            PrivateKey privateKey = KeyFactory.getInstance(ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
            PublicKey publicKey = AuthorizedKeyEntry.parseAuthorizedKeyEntry(openSshPublicKey)
                    .resolvePublicKey(null, PublicKeyEntryResolver.FAILING);
            return new KeyPair(publicKey, privateKey);
        } catch (Exception e) {
            throw new IllegalStateException("Could not decode the stored SSH key pair", e);
        }
    }
}
