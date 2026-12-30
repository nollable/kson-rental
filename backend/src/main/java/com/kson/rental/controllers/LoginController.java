package com.kson.rental.controllers;

import com.kson.rental.dto.LoginRequest;
import com.kson.rental.entities.User;
import com.kson.rental.services.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Inloggning med sessionscookie. Utloggningen (POST /auth/logout) sköts av Spring Security,
 * se SecurityConfig.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class LoginController {

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionStrategy;
    private final SecurityContextRepository securityContextRepository;

    public LoginController(AuthenticationManager authenticationManager,
                           SessionAuthenticationStrategy sessionStrategy,
                           SecurityContextRepository securityContextRepository) {
        this.authenticationManager = authenticationManager;
        this.sessionStrategy = sessionStrategy;
        this.securityContextRepository = securityContextRepository;
    }

    /**
     * Loggar in användaren och sparar inloggningen i sessionen.
     * Vid lyckad inloggning returneras id, användarnamn och en flagga (isAdmin) som anger om
     * användaren har administratörsbehörighet.
     * Fel användarnamn eller lösenord ger 401 (samma svar i båda fallen), saknade fält ger 400.
     *
     * @param loginRequest användarnamn och lösenord.
     * @return ResponseEntity med ett JSON-objekt
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest loginRequest,
                                   HttpServletRequest request,
                                   HttpServletResponse response) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(
                            loginRequest.username(), loginRequest.password()));
        } catch (BadCredentialsException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
                            "Fel användarnamn eller lösenord."));
        }

        sessionStrategy.onAuthentication(authentication, request, response);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        return ResponseEntity.ok(loginResponse((User) authentication.getPrincipal()));
    }

    /** Den inloggade användaren, i samma format som inloggningen. 401 om ingen är inloggad. */
    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal User currentUser) {
        return loginResponse(currentUser);
    }

    /** Tomt svar. Anropas av frontenden för att få cookien XSRF-TOKEN innan den skickar en ändring. */
    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf() {
        return ResponseEntity.noContent().build();
    }

    private static Map<String, Object> loginResponse(User user) {
        boolean isAdmin = UserService.ROLE_ADMIN.equals(user.getRole());
        return Map.of(
                "id", user.getId(),
                "username", user.getUsername(),
                "isAdmin", isAdmin);
    }
}
