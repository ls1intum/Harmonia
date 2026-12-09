package de.tum.cit.aet.usermanagement.service;

import de.tum.cit.aet.artemis.ArtemisClientService;
import de.tum.cit.aet.core.exceptions.SshKeyProvisioningException;
import de.tum.cit.aet.core.security.CryptoService;
import de.tum.cit.aet.repositoryProcessing.ssh.SshKeyProvisioningService;
import de.tum.cit.aet.usermanagement.dto.LoginRequestDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private static final String SERVER_URL = "https://artemis.tum.de";
    private static final LoginRequestDTO REQUEST = new LoginRequestDTO("ge64zoh", "secret", SERVER_URL, "478");

    private ArtemisClientService artemis;
    private SshKeyProvisioningService sshKeys;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        artemis = mock(ArtemisClientService.class);
        sshKeys = mock(SshKeyProvisioningService.class);
        authService = new AuthService(artemis, new CryptoService("test-secret"), sshKeys);
        when(artemis.authenticate(SERVER_URL, "ge64zoh", "secret")).thenReturn("jwt-token");
    }

    @Test
    void login_provisionsSshKeyAfterInstructorCheck() {
        when(artemis.isUserInstructor(SERVER_URL, "jwt-token", 478L, "ge64zoh")).thenReturn(true);

        assertThat(authService.login(REQUEST, true)).isNotEmpty();

        InOrder order = inOrder(artemis, sshKeys);
        order.verify(artemis).authenticate(SERVER_URL, "ge64zoh", "secret");
        order.verify(artemis).isUserInstructor(SERVER_URL, "jwt-token", 478L, "ge64zoh");
        order.verify(sshKeys).ensureKey(SERVER_URL, "ge64zoh", "jwt-token");
    }

    @Test
    void login_returnsBadGatewayWhenProvisioningFails() {
        when(artemis.isUserInstructor(SERVER_URL, "jwt-token", 478L, "ge64zoh")).thenReturn(true);
        doThrow(new SshKeyProvisioningException("boom")).when(sshKeys).ensureKey(any(), any(), any());

        assertThatThrownBy(() -> authService.login(REQUEST, true))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(e.getReason()).isEqualTo("Could not register Harmonia's SSH key in Artemis");
                });
    }

    @Test
    void login_doesNotProvisionWhenNotInstructor() {
        when(artemis.isUserInstructor(SERVER_URL, "jwt-token", 478L, "ge64zoh")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(REQUEST, true)).isInstanceOf(ResponseStatusException.class);

        verify(sshKeys, never()).ensureKey(any(), any(), any());
    }
}
