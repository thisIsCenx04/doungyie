package dev.doungyie.letters;

import java.io.InputStream;
import java.security.Principal;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/letters/{id}/attachments")
class AttachmentController {
    private final Attachments attachments;

    AttachmentController(Attachments attachments) { this.attachments = attachments; }

    @PostMapping
    DraftService.Draft add(Principal principal, @PathVariable UUID id, @RequestHeader("If-Match") String tag,
                           @RequestHeader("Content-Type") String type, InputStream input) {
        return attachments.add(Long.parseLong(principal.getName()),id,LetterController.version(tag),type,input);
    }

    @GetMapping("/{fileId}")
    ResponseEntity<byte[]> get(Principal principal, @PathVariable UUID id, @PathVariable UUID fileId) {
        return attachments.ownerFile(Long.parseLong(principal.getName()),id,fileId);
    }

    @DeleteMapping("/{fileId}")
    DraftService.Draft remove(Principal principal, @PathVariable UUID id, @PathVariable UUID fileId,
                              @RequestHeader("If-Match") String tag) {
        return attachments.remove(Long.parseLong(principal.getName()),id,LetterController.version(tag),fileId);
    }
}
