package dev.doungyie.profiles;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1")
class ProfileController {
    private final ProfileService service;

    ProfileController(ProfileService service) { this.service = service; }

    record Edit(@Size(max=120) String displayName, Boolean lookupOptIn) {}
    record Contact(@Size(max=100) String alias, @Email @Size(max=254) String email) {}

    @GetMapping("/me/profile")
    ProfileService.View view(Principal principal) {
        return service.view(Long.parseLong(principal.getName()));
    }

    @PatchMapping("/me/profile")
    ProfileService.View edit(Principal principal, @Valid @RequestBody Edit edit) {
        return service.edit(Long.parseLong(principal.getName()), edit);
    }

    @GetMapping("/recipients")
    List<ProfileService.Recipient> list(Principal principal, @RequestParam(defaultValue="0") long after,
                                       @RequestParam(defaultValue="20") int limit) {
        return service.list(Long.parseLong(principal.getName()), after, limit);
    }

    @PostMapping("/recipients")
    @ResponseStatus(HttpStatus.CREATED)
    ProfileService.Recipient create(Principal principal, @Valid @RequestBody Contact contact) {
        return service.create(Long.parseLong(principal.getName()), contact);
    }

    @PatchMapping("/recipients/{id}")
    ProfileService.Recipient update(Principal principal, @PathVariable long id, @Valid @RequestBody Contact contact) {
        return service.update(Long.parseLong(principal.getName()), id, contact);
    }

    @DeleteMapping("/recipients/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(Principal principal, @PathVariable long id) {
        service.delete(Long.parseLong(principal.getName()), id);
    }
}
