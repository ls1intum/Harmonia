package de.tum.cit.aet.repositoryProcessing.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.ZonedDateTime;
import java.util.UUID;

/**
 * SSH key pair that Harmonia generated for one instructor on one Artemis server and registered
 * in that instructor's Artemis account. The private key is stored encrypted.
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@Table(name = "artemis_ssh_keys",
        uniqueConstraints = @UniqueConstraint(name = "uq_artemis_ssh_keys_host_user", columnNames = {"artemis_host", "username"}))
public class ArtemisSshKey {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "artemis_host", nullable = false)
    private String artemisHost;

    @Column(name = "username", nullable = false)
    private String username;

    /** PKCS#8 DER, Base64-encoded, then encrypted with {@code CryptoService}. */
    @Column(name = "encrypted_private_key", nullable = false, columnDefinition = "TEXT")
    private String encryptedPrivateKey;

    /** OpenSSH public key line, e.g. {@code ecdsa-sha2-nistp384 AAAA...}. */
    @Column(name = "public_key", nullable = false, columnDefinition = "TEXT")
    private String publicKey;

    /** ID of the key in Artemis, used to delete it on rotation. */
    @Column(name = "artemis_key_id")
    private Long artemisKeyId;

    @Column(name = "expires_at", nullable = false)
    private ZonedDateTime expiresAt;

    @Column(name = "created_at", nullable = false)
    private ZonedDateTime createdAt;
}
