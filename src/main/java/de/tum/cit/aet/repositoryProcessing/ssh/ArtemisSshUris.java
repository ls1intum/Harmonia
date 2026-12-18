package de.tum.cit.aet.repositoryProcessing.ssh;

import java.net.URI;

/**
 * Maps the HTTPS repository URIs Artemis reports to the SSH URIs Harmonia clones from.
 */
public final class ArtemisSshUris {

    private static final String GIT_PATH_PREFIX = "/git/";

    private ArtemisSshUris() {
    }

    /**
     * Converts an Artemis repository URI to its SSH form. The repository path after {@code /git/} is appended
     * to the SSH clone URL template, e.g. {@code https://artemis.tum.de/git/PROJ/proj-team.git} with the template
     * {@code ssh://git@artemis.tum.de:7921/} becomes {@code ssh://git@artemis.tum.de:7921/PROJ/proj-team.git}.
     *
     * @param repositoryUri       the repository URI from Artemis; an {@code ssh://} URI is returned unchanged
     * @param sshCloneUrlTemplate the SSH clone URL template from Artemis' {@code /management/info}
     * @return the SSH URI of the repository
     * @throws IllegalArgumentException if the URI has no {@code /git/} path or no repository after it
     */
    public static String toSshUri(String repositoryUri, String sshCloneUrlTemplate) {
        if (repositoryUri == null || repositoryUri.isBlank()) {
            throw new IllegalArgumentException("Repository URI is empty");
        }
        if (repositoryUri.startsWith("ssh://")) {
            return repositoryUri;
        }
        String path;
        try {
            path = URI.create(repositoryUri.trim()).getRawPath();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Cannot convert repository URI to SSH: " + repositoryUri, e);
        }
        if (path == null || !path.startsWith(GIT_PATH_PREFIX)) {
            throw new IllegalArgumentException("Repository URI has no /git/ path, cannot convert it to SSH: " + repositoryUri);
        }
        String repositoryPath = path.substring(GIT_PATH_PREFIX.length());
        while (repositoryPath.startsWith("/")) {
            repositoryPath = repositoryPath.substring(1);
        }
        while (repositoryPath.endsWith("/")) {
            repositoryPath = repositoryPath.substring(0, repositoryPath.length() - 1);
        }
        if (repositoryPath.isBlank()) {
            throw new IllegalArgumentException("Repository URI names no repository after /git/: " + repositoryUri);
        }
        String base = sshCloneUrlTemplate.endsWith("/") ? sshCloneUrlTemplate : sshCloneUrlTemplate + "/";
        return base + repositoryPath;
    }
}
