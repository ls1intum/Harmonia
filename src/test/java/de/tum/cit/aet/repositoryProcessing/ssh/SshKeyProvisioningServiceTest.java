package de.tum.cit.aet.repositoryProcessing.ssh;

import de.tum.cit.aet.artemis.ArtemisClientService;
import de.tum.cit.aet.core.exceptions.SshKeyProvisioningException;
import de.tum.cit.aet.core.security.CryptoService;
import de.tum.cit.aet.repositoryProcessing.domain.ArtemisSshKey;
import de.tum.cit.aet.repositoryProcessing.dto.ArtemisSshPublicKeyDTO;
import de.tum.cit.aet.repositoryProcessing.repository.ArtemisSshKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.security.KeyPair;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SshKeyProvisioningServiceTest {

    private static final String SERVER_URL = "https://artemis.tum.de";
    private static final String HOST = "artemis.tum.de";
    private static final String USER = "ge64zoh";
    private static final String JWT = "jwt-token";

    private ArtemisClientService artemis;
    private ArtemisSshKeyRepository repository;
    private CryptoService crypto;
    private SshKeyProvisioningService service;

    /** Keys currently registered in the fake Artemis account. */
    private final List<ArtemisSshPublicKeyDTO> artemisKeys = new ArrayList<>();
    private final AtomicLong nextArtemisId = new AtomicLong(100);

    @BeforeEach
    void setUp() {
        artemis = mock(ArtemisClientService.class);
        repository = mock(ArtemisSshKeyRepository.class);
        crypto = new CryptoService("test-secret");
        service = new SshKeyProvisioningService(artemis, repository, crypto);

        doAnswer(invocation -> {
            artemisKeys.add(new ArtemisSshPublicKeyDTO(nextArtemisId.getAndIncrement(), invocation.getArgument(2),
                    invocation.getArgument(3), invocation.getArgument(4)));
            return null;
        }).when(artemis).addSshPublicKey(any(), any(), any(), any(), any());
        when(artemis.listSshPublicKeys(any(), any())).thenAnswer(invocation -> List.copyOf(artemisKeys));
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(repository.findByArtemisHostAndUsername(any(), any())).thenReturn(Optional.empty());
    }

    private ArtemisSshKey storedKey(CryptoService encryptor, KeyPair keyPair, Long artemisKeyId, ZonedDateTime expiresAt) {
        ArtemisSshKey key = new ArtemisSshKey();
        key.setArtemisHost(HOST);
        key.setUsername(USER);
        key.setEncryptedPrivateKey(encryptor.encrypt(SshKeyPairs.encodePrivateKey(keyPair.getPrivate())));
        key.setPublicKey(SshKeyPairs.toOpenSshPublicKey(keyPair.getPublic()));
        key.setArtemisKeyId(artemisKeyId);
        key.setExpiresAt(expiresAt);
        key.setCreatedAt(expiresAt.minusDays(180));
        return key;
    }

    private ArtemisSshKey registeredKey(KeyPair keyPair, long artemisKeyId, ZonedDateTime expiresAt) {
        ArtemisSshKey key = storedKey(crypto, keyPair, artemisKeyId, expiresAt);
        artemisKeys.add(new ArtemisSshPublicKeyDTO(artemisKeyId, "Harmonia", key.getPublicKey(), expiresAt));
        when(repository.findByArtemisHostAndUsername(HOST, USER)).thenReturn(Optional.of(key));
        return key;
    }

    private ArtemisSshKey savedKey() {
        ArgumentCaptor<ArtemisSshKey> captor = ArgumentCaptor.forClass(ArtemisSshKey.class);
        verify(repository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    void ensureKey_createsAndRegistersWhenNoneStored() {
        ZonedDateTime expected = ZonedDateTime.now(ZoneOffset.UTC).plusDays(180);

        service.ensureKey(SERVER_URL, USER, JWT);

        verify(artemis).addSshPublicKey(eq(SERVER_URL), eq(JWT), eq("Harmonia"), startsWith("ecdsa-sha2-nistp384 "),
                argThat(expiry -> Duration.between(expected, expiry).abs().compareTo(Duration.ofMinutes(1)) < 0));
        ArtemisSshKey saved = savedKey();
        assertThat(saved.getArtemisKeyId()).isEqualTo(100L);
        assertThat(saved.getArtemisHost()).isEqualTo(HOST);
        assertThat(saved.getUsername()).isEqualTo(USER);
        assertThat(saved.getPublicKey()).isEqualTo(artemisKeys.getFirst().publicKey());
        KeyPair decoded = SshKeyPairs.decode(crypto.decrypt(saved.getEncryptedPrivateKey()), saved.getPublicKey());
        assertThat(saved.getEncryptedPrivateKey()).isNotEqualTo(SshKeyPairs.encodePrivateKey(decoded.getPrivate()));
    }

    @Test
    void ensureKey_noopWhenStoredKeyValidAndPresent() {
        registeredKey(SshKeyPairs.generate(), 7L, ZonedDateTime.now(ZoneOffset.UTC).plusDays(100));

        service.ensureKey(SERVER_URL, USER, JWT);

        verify(artemis, never()).addSshPublicKey(any(), any(), any(), any(), any());
        verify(artemis, never()).deleteSshPublicKey(any(), any(), anyLong());
        verify(repository, never()).delete(any());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void ensureKey_regeneratesWhenKeyMissingInArtemis() {
        ArtemisSshKey old = registeredKey(SshKeyPairs.generate(), 7L, ZonedDateTime.now(ZoneOffset.UTC).plusDays(100));
        artemisKeys.clear(); // the instructor deleted the key in the Artemis settings

        service.ensureKey(SERVER_URL, USER, JWT);

        verify(repository).delete(old);
        verify(artemis).addSshPublicKey(eq(SERVER_URL), eq(JWT), eq("Harmonia"), any(), any());
        assertThat(savedKey().getPublicKey()).isNotEqualTo(old.getPublicKey());
    }

    @Test
    void ensureKey_rotatesWhenExpiringWithin14Days() {
        ArtemisSshKey old = registeredKey(SshKeyPairs.generate(), 7L, ZonedDateTime.now(ZoneOffset.UTC).plusDays(10));
        doAnswer(invocation -> artemisKeys.removeIf(key -> key.id() == 7L))
                .when(artemis).deleteSshPublicKey(SERVER_URL, JWT, 7L);

        service.ensureKey(SERVER_URL, USER, JWT);

        verify(artemis).deleteSshPublicKey(SERVER_URL, JWT, 7L);
        verify(repository).delete(old);
        verify(artemis).addSshPublicKey(eq(SERVER_URL), eq(JWT), eq("Harmonia"), any(), any());
        assertThat(savedKey().getArtemisKeyId()).isEqualTo(100L);
    }

    @Test
    void ensureKey_concurrentInsertReusesExistingKey() {
        ArtemisSshKey other = storedKey(crypto, SshKeyPairs.generate(), 55L, ZonedDateTime.now(ZoneOffset.UTC).plusDays(180));
        when(repository.findByArtemisHostAndUsername(HOST, USER)).thenReturn(Optional.empty(), Optional.of(other));
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq_artemis_ssh_keys_host_user"));

        service.ensureKey(SERVER_URL, USER, JWT);

        // The key this login registered is not stored, so it is removed from Artemis again
        verify(artemis).deleteSshPublicKey(SERVER_URL, JWT, 100L);
    }

    @Test
    void ensureKey_regeneratesWhenStoredKeyCannotBeDecrypted() {
        KeyPair keyPair = SshKeyPairs.generate();
        ArtemisSshKey old = storedKey(new CryptoService("another-secret"), keyPair, 7L,
                ZonedDateTime.now(ZoneOffset.UTC).plusDays(100));
        artemisKeys.add(new ArtemisSshPublicKeyDTO(7L, "Harmonia", old.getPublicKey(), old.getExpiresAt()));
        when(repository.findByArtemisHostAndUsername(HOST, USER)).thenReturn(Optional.of(old));

        service.ensureKey(SERVER_URL, USER, JWT);

        verify(artemis).deleteSshPublicKey(SERVER_URL, JWT, 7L);
        verify(repository).delete(old);
        verify(artemis).addSshPublicKey(eq(SERVER_URL), eq(JWT), eq("Harmonia"), any(), any());
        ArtemisSshKey saved = savedKey();
        assertThat(crypto.decrypt(saved.getEncryptedPrivateKey())).isNotBlank();
    }

    @Test
    void ensureKey_toleratesConcurrentDeleteOfOldRow() {
        ArtemisSshKey old = registeredKey(SshKeyPairs.generate(), 7L, ZonedDateTime.now(ZoneOffset.UTC).plusDays(100));
        artemisKeys.clear();
        // Another login of the same instructor deleted the row first
        doThrow(new ObjectOptimisticLockingFailureException(ArtemisSshKey.class, old.getId())).when(repository).delete(old);

        service.ensureKey(SERVER_URL, USER, JWT);

        verify(artemis).addSshPublicKey(eq(SERVER_URL), eq(JWT), eq("Harmonia"), any(), any());
        assertThat(savedKey().getArtemisKeyId()).isEqualTo(100L);
    }

    @Test
    void ensureKey_removesRegisteredKeyWhenStoringFails() {
        when(repository.saveAndFlush(any())).thenThrow(new IllegalStateException("database down"));

        assertThatThrownBy(() -> service.ensureKey(SERVER_URL, USER, JWT)).isInstanceOf(SshKeyProvisioningException.class);

        verify(artemis).deleteSshPublicKey(SERVER_URL, JWT, 100L);
    }

    @Test
    void ensureKey_throwsWhenArtemisFails() {
        doAnswer(invocation -> {
            throw new de.tum.cit.aet.core.exceptions.ArtemisConnectionException("boom");
        }).when(artemis).addSshPublicKey(any(), any(), any(), any(), any());

        assertThatThrownBy(() -> service.ensureKey(SERVER_URL, USER, JWT)).isInstanceOf(SshKeyProvisioningException.class);
    }

    @Test
    void ensureKey_acceptsServerUrlWithoutScheme() {
        service.ensureKey("artemis.tum.de", USER, JWT);

        assertThat(savedKey().getArtemisHost()).isEqualTo(HOST);
    }

    @Test
    void loadKeyPair_decryptsStoredKey() {
        KeyPair keyPair = SshKeyPairs.generate();
        registeredKey(keyPair, 7L, ZonedDateTime.now(ZoneOffset.UTC).plusDays(100));

        KeyPair loaded = service.loadKeyPair(SERVER_URL, USER);

        assertThat(loaded.getPrivate().getEncoded()).isEqualTo(keyPair.getPrivate().getEncoded());
        assertThat(loaded.getPublic().getEncoded()).isEqualTo(keyPair.getPublic().getEncoded());
    }

    @Test
    void loadKeyPair_throwsWhenMissing() {
        assertThatThrownBy(() -> service.loadKeyPair(SERVER_URL, USER))
                .isInstanceOf(SshKeyProvisioningException.class)
                .hasMessageContaining("log in again");
    }

    @Test
    void loadKeyPair_throwsWhenUndecryptable() {
        ArtemisSshKey old = storedKey(new CryptoService("another-secret"), SshKeyPairs.generate(), 7L,
                ZonedDateTime.now(ZoneOffset.UTC).plusDays(100));
        when(repository.findByArtemisHostAndUsername(HOST, USER)).thenReturn(Optional.of(old));

        assertThatThrownBy(() -> service.loadKeyPair(SERVER_URL, USER))
                .isInstanceOf(SshKeyProvisioningException.class)
                .hasMessageContaining("log in again");
    }
}
