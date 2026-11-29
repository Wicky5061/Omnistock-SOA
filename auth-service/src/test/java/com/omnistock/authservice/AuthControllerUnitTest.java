package com.omnistock.authservice;

import com.omnistock.authservice.controller.AuthController;
import com.omnistock.authservice.dto.AuthResponse;
import com.omnistock.authservice.dto.LoginRequest;
import com.omnistock.authservice.dto.RegisterRequest;
import com.omnistock.authservice.model.User;
import com.omnistock.authservice.repository.UserRepository;
import com.omnistock.authservice.util.JwtUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerUnitTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtUtil jwtUtil;

    @InjectMocks
    private AuthController authController;

    @Test
    void login_whenCredentialsValid_shouldReturn200WithToken() {
        User stored = new User("admin", "$2a$10$encoded", "ROLE_ADMIN");
        when(userRepository.findByUsername("admin")).thenReturn(Optional.of(stored));
        when(passwordEncoder.matches("12345", "$2a$10$encoded")).thenReturn(true);
        when(jwtUtil.generateToken("admin", "ROLE_ADMIN")).thenReturn("jwt-token-123");

        ResponseEntity<?> response = authController.login(new LoginRequest("admin", "12345"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        AuthResponse body = assertInstanceOf(AuthResponse.class, response.getBody());
        assertEquals("jwt-token-123", body.getToken());
        assertEquals("admin", body.getUsername());
        assertEquals("ROLE_ADMIN", body.getRole());
    }

    @Test
    void login_whenWrongPassword_shouldReturn401WithoutGeneratingToken() {
        User stored = new User("admin", "$2a$10$encoded", "ROLE_ADMIN");
        when(userRepository.findByUsername("admin")).thenReturn(Optional.of(stored));
        when(passwordEncoder.matches("wrongpass", "$2a$10$encoded")).thenReturn(false);

        ResponseEntity<?> response = authController.login(new LoginRequest("admin", "wrongpass"));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        Map<?, ?> body = assertInstanceOf(Map.class, response.getBody());
        assertEquals("Invalid username or password", body.get("error"));
        verify(jwtUtil, never()).generateToken(any(), any());
    }

    @Test
    void login_whenUserNotFound_shouldReturn401() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        ResponseEntity<?> response = authController.login(new LoginRequest("ghost", "12345"));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verify(jwtUtil, never()).generateToken(any(), any());
    }

    @Test
    void register_whenNewAdmin_shouldEncodePasswordSaveAndReturn201() {
        when(userRepository.existsByUsername("admin")).thenReturn(false);
        when(passwordEncoder.encode("12345")).thenReturn("hashed-12345");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jwtUtil.generateToken("admin", "ROLE_ADMIN")).thenReturn("new-jwt");

        ResponseEntity<?> response = authController.register(new RegisterRequest(" admin ", "12345", "role_admin"));

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        AuthResponse body = assertInstanceOf(AuthResponse.class, response.getBody());
        assertEquals("admin", body.getUsername());
        assertEquals("ROLE_ADMIN", body.getRole());
        assertEquals("new-jwt", body.getToken());
        verify(userRepository).save(argThat(u ->
                "admin".equals(u.getUsername())
                        && "hashed-12345".equals(u.getPassword())
                        && "ROLE_ADMIN".equals(u.getRole())));
    }

    @Test
    void register_whenDuplicateUsername_shouldReturn409WithoutSaving() {
        when(userRepository.existsByUsername("alice")).thenReturn(true);

        ResponseEntity<?> response = authController.register(new RegisterRequest("alice", "12345", "ROLE_USER"));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        verify(userRepository, never()).save(any());
    }

    @Test
    void validateToken_whenValidAndInvalid_shouldReturnExpectedStatuses() {
        when(jwtUtil.validateToken("good-token")).thenReturn(true);
        when(jwtUtil.extractUsername("good-token")).thenReturn("admin");
        when(jwtUtil.extractRole("good-token")).thenReturn("ROLE_ADMIN");
        when(jwtUtil.validateToken("bad-token")).thenReturn(false);

        ResponseEntity<?> validResp = authController.validateToken("Bearer good-token");
        assertEquals(HttpStatus.OK, validResp.getStatusCode());
        Map<?, ?> validBody = assertInstanceOf(Map.class, validResp.getBody());
        assertEquals(true, validBody.get("valid"));
        assertEquals("admin", validBody.get("username"));

        ResponseEntity<?> missingHeader = authController.validateToken(null);
        assertEquals(HttpStatus.UNAUTHORIZED, missingHeader.getStatusCode());

        ResponseEntity<?> invalidResp = authController.validateToken("Bearer bad-token");
        assertEquals(HttpStatus.UNAUTHORIZED, invalidResp.getStatusCode());
    }
}
