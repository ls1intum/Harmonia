package de.tum.cit.aet.repositoryProcessing.repository;

import de.tum.cit.aet.repositoryProcessing.domain.ArtemisSshKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for the SSH keys Harmonia registers in instructors' Artemis accounts.
 */
@Repository
public interface ArtemisSshKeyRepository extends JpaRepository<ArtemisSshKey, UUID> {

    /**
     * Finds the key of one instructor on one Artemis server.
     *
     * @param artemisHost the host name of the Artemis server, e.g. {@code artemis.tum.de}
     * @param username    the Artemis login
     * @return the stored key, if any
     */
    Optional<ArtemisSshKey> findByArtemisHostAndUsername(String artemisHost, String username);
}
