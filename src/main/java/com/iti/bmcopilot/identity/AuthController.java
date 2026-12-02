package com.iti.bmcopilot.identity;

import com.iti.bmcopilot.audit.AuditService;
import com.iti.bmcopilot.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authManager;
    private final UserRepository users;
    private final TokenService tokens;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public AuthController(AuthenticationManager authManager, UserRepository users, TokenService tokens,
                          CurrentUserService currentUser, AuditService audit) {
        this.authManager = authManager;
        this.users = users;
        this.tokens = tokens;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        try {
            authManager.authenticate(new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        } catch (AuthenticationException e) {
            audit.recordDenied(request.username(), "LOGIN_FAILED", "USER", null, Map.of());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
        }
        AppUser user = users.findByUsername(request.username()).orElseThrow();
        TokenService.IssuedToken token = tokens.issue(user);
        audit.record(user.getUsername(), "LOGIN", "USER", String.valueOf(user.getId()), Map.of());
        return new LoginResponse(token.token(), "Bearer", token.expiresAt(), UserView.of(user));
    }

    @GetMapping("/me")
    public UserView me() {
        return UserView.of(currentUser.require());
    }

    public record LoginRequest(@NotBlank @Size(max = 50) String username,
                               @NotBlank @Size(max = 100) String password) {
    }

    public record LoginResponse(String accessToken, String tokenType, Instant expiresAt, UserView user) {
    }

    public record UserView(Long id, String username, String fullName, String branch, Role role) {
        static UserView of(AppUser u) {
            return new UserView(u.getId(), u.getUsername(), u.getFullName(), u.getBranch(), u.getRole());
        }
    }
}
