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

    private final UploadParts parts;

    AttachmentController(Attachments attachments, UploadParts parts) {
        this.attachments = attachments;
        this.parts = parts;
    }

    @PostMapping
    ResponseEntity<DraftService.Draft> add(Principal principal, @PathVariable UUID id, @RequestHeader("If-Match") String tag,
            @RequestHeader(value="X-Upload-Id",required=false) UUID upload,
            @RequestHeader(value="X-Upload-Index",required=false) Integer index,
            @RequestHeader(value="X-Upload-Total",required=false) Integer total,
            @RequestHeader("Content-Type") String type, InputStream input) throws java.io.IOException {
        long owner=Long.parseLong(principal.getName()), version=LetterController.version(tag);
        if (upload!=null || index!=null || total!=null) {
            if (upload==null || index==null || total==null) throw dev.doungyie.shared.ApiProblem.invalid();
            attachments.check(owner,id,version,type,false);
            input=parts.accept(owner,id,version,upload,type,index,total,input);
            if(input==null) return ResponseEntity.accepted().build();
        }
        return ResponseEntity.ok(attachments.add(owner,id,version,type,input));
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
