package de.tum.cit.aet.repositoryProcessing.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.ZonedDateTime;

/**
 * An SSH public key registered in an Artemis user account.
 *
 * @param id         the key's ID in Artemis
 * @param label      the label the key was registered with
 * @param publicKey  the OpenSSH public key line
 * @param expiryDate when Artemis stops accepting the key, or {@code null} if it never expires
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ArtemisSshPublicKeyDTO(Long id, String label, String publicKey, ZonedDateTime expiryDate) {
}
