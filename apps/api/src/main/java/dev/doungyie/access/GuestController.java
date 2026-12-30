package dev.doungyie.access;

import dev.doungyie.shared.ApiProblem;
import dev.doungyie.letters.Attachments;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1")
class GuestController {
    record Lookup(@NotNull UUID code) {}
    record LetterRef(@NotNull UUID letterRef) {}
    record Proof(@NotBlank @Size(max=64) String proof) {}
    record Answer(@NotBlank @Size(max=150) String answer) {}

    private final GuestService guest;
    private final AccessChecks access;

    private final Attachments attachments;

    GuestController(GuestService guest, AccessChecks access, Attachments attachments) {
        this.attachments = attachments;
        this.guest = guest;
        this.access = access;
    }

    @PostMapping("/lookup")
    GuestService.Directory lookup(@Valid @RequestBody Lookup input) {
        return guest.lookup(input.code());
    }

    @PostMapping("/challenges")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,String> challenge(@Valid @RequestBody LetterRef input, HttpServletRequest request) {
        return Map.of("id", access.start(input.letterRef().toString(), request.getRemoteAddr()));
    }

    @PostMapping("/challenges/{id}/verify")
    Map<String,String> verify(@PathVariable UUID id, @Valid @RequestBody Proof input, HttpServletRequest request) {
        String question = access.verify(id.toString(), input.proof(), request.getRemoteAddr());
        if (question == null) throw ApiProblem.invalid();
        return Map.of("question", question);
    }

    @PostMapping("/challenges/{id}/answer")
    Map<String,String> answer(@PathVariable UUID id, @Valid @RequestBody Answer input, HttpServletRequest request) {
        String token = guest.answer(id.toString(), input.answer(), request.getRemoteAddr());
        if (token == null) throw ApiProblem.invalid();
        return Map.of("token", token);
    }

    @GetMapping("/reading-session")
    GuestService.Reading read(@RequestHeader(value="X-Reading-Token", required=false) String token) {
        return guest.read(token);
    }

    @GetMapping("/reading-session/files/{fileId}")
    org.springframework.http.ResponseEntity<byte[]> file(@PathVariable UUID fileId,
            @RequestHeader(value="X-Reading-Token", required=false) String token) {
        var grant = guest.fileGrant(token);
        var result = attachments.download(grant.letter(),grant.version(),fileId);
        if (!grant.equals(guest.fileGrant(token))) throw ApiProblem.missing();
        return result;
    }

    @DeleteMapping("/reading-session")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@RequestHeader(value="X-Reading-Token", required=false) String token) {
        guest.close(token);
    }
}
