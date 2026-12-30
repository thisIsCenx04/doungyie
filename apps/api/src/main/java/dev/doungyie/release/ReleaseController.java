package dev.doungyie.release;

import dev.doungyie.shared.ApiProblem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/letters/{id}")
class ReleaseController {
    enum Mode { DIRECT, SCHEDULED }
    enum Visibility { PRIVATE, PUBLIC }

    record Request(@NotNull Mode mode, @NotNull Visibility visibility, Instant releaseAt,
                   @Size(max=64) String timezone) {
        void validate() {
            if (mode == Mode.DIRECT) {
                if (releaseAt != null || timezone != null) throw ApiProblem.invalid();
            } else if (releaseAt == null || timezone == null || !ZoneId.getAvailableZoneIds().contains(timezone)
                       || releaseAt.getNano() % 1000 != 0) throw ApiProblem.invalid();
        }
    }

    private final ReleaseService releases;

    ReleaseController(ReleaseService releases) { this.releases = releases; }

    @PostMapping("/publish")
    ReleaseService.Result publish(Principal principal, @PathVariable UUID id, @RequestHeader("If-Match") String tag,
                                  @RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody Request body) {
        body.validate();
        return releases.publish(Long.parseLong(principal.getName()), id, tag, key, body);
    }

    @PostMapping("/revoke")
    ReleaseService.Result revoke(Principal principal, @PathVariable UUID id, @RequestHeader("If-Match") String tag,
                                 @RequestHeader("Idempotency-Key") UUID key) {
        return releases.revoke(Long.parseLong(principal.getName()), id, tag, key);
    }
}
