package dev.doungyie.identity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthentication;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/auth")
class IdentityController {
    private final IdentityService accounts;

    IdentityController(IdentityService accounts) {
        this.accounts = accounts;
    }

    record Address(@NotBlank @Email @Size(max = 254) String email) {}
    record Credentials(@NotBlank @Email @Size(max = 254) String email,
                       @NotBlank @Size(min = 12, max = 128) String password) {}
    record Proof(@NotNull @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token,
                 @NotBlank @Size(min = 12, max = 128) String password) {}

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void register(@Valid @RequestBody Address address) {
        accounts.request(address.email(), false);
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgot(@Valid @RequestBody Address address) {
        accounts.request(address.email(), true);
    }

    @PostMapping("/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verify(@Valid @RequestBody Proof proof) {
        accounts.setPassword(proof.token(), proof.password(), false);
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody Proof proof) {
        accounts.setPassword(proof.token(), proof.password(), true);
    }

    @PostMapping("/login")
    Map<String, String> login(@Valid @RequestBody Credentials credentials) {
        return Map.of("accessToken", accounts.login(credentials.email(), credentials.password()));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(BearerTokenAuthentication auth) {
        accounts.logout(auth.getToken().getTokenValue());
    }

    @ExceptionHandler({IdentityService.InvalidProof.class, MethodArgumentNotValidException.class,
        HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalid() {
        return Map.of("code", "INVALID_REQUEST", "requestId", UUID.randomUUID().toString());
    }

    @ExceptionHandler(IdentityService.InvalidLogin.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    Map<String, String> unauthorized() {
        return Map.of("code", "UNAUTHORIZED", "requestId", UUID.randomUUID().toString());
    }
}
