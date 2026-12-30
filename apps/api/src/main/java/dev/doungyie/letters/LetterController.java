package dev.doungyie.letters;

import dev.doungyie.shared.ApiProblem;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/letters")
class LetterController {
    private final DraftService drafts;

    LetterController(DraftService drafts) { this.drafts = drafts; }

    record Edit(@Positive Long recipientId, @Size(max=120) String label, @Size(max=20000) String content) {
        void validate(boolean create) {
            if (label != null && label.isBlank()) throw ApiProblem.invalid();
            if (create && (recipientId == null || label == null || content == null)) throw ApiProblem.invalid();
            if (recipientId == null && label == null && content == null) throw ApiProblem.invalid();
        }
    }

    static long version(String tag) {
        if (!tag.matches("\"[1-9][0-9]{0,17}\"")) throw ApiProblem.invalid();
        return Long.parseLong(tag.substring(1, tag.length() - 1));
    }

    private ResponseEntity<DraftService.Draft> result(DraftService.Draft draft, int status) {
        return ResponseEntity.status(status).eTag("\"" + draft.version() + "\"").body(draft);
    }

    @GetMapping
    List<DraftService.Summary> list(Principal principal, @RequestParam(required=false) UUID after,
                                   @RequestParam(defaultValue="20") int limit) {
        return drafts.list(Long.parseLong(principal.getName()), after, limit);
    }

    @PostMapping
    ResponseEntity<DraftService.Draft> create(Principal principal, @RequestHeader("Idempotency-Key") UUID key,
                                            @RequestBody @Valid Edit edit) {
        edit.validate(true);
        return result(drafts.create(Long.parseLong(principal.getName()), key, edit), 201);
    }

    @GetMapping("/{id}")
    ResponseEntity<DraftService.Draft> read(Principal principal, @PathVariable UUID id) {
        return result(drafts.read(Long.parseLong(principal.getName()), id), 200);
    }

    @PatchMapping("/{id}")
    ResponseEntity<DraftService.Draft> save(Principal principal, @PathVariable UUID id,
                                          @RequestHeader("If-Match") String tag, @RequestBody @Valid Edit edit) {
        edit.validate(false);
        return result(drafts.save(Long.parseLong(principal.getName()), id, version(tag), edit), 200);
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> remove(Principal principal, @PathVariable UUID id, @RequestHeader("If-Match") String tag) {
        drafts.remove(Long.parseLong(principal.getName()), id, version(tag));
        return ResponseEntity.noContent().build();
    }
}
