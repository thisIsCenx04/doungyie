package dev.doungyie.letters;

import dev.doungyie.access.Answers;
import dev.doungyie.shared.ApiProblem;
import dev.doungyie.shared.PrivateData;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@Service
@Profile("mysql")
class AccessSettings {
    enum Method { OTP, CODE }
    record Input(@NotNull Method method, @NotBlank @Size(max=300) String question,
                 @NotNull @Size(min=1,max=5) List<@NotBlank @Size(max=150) String> answers,
                 @NotNull Boolean ignoreCase, @NotNull Boolean ignoreAccents) {}
    record Result(long version, String code) {}

    private final JdbcClient db;
    private final DraftService drafts;
    private final PrivateData data;
    private final SecureRandom random = new SecureRandom();

    AccessSettings(JdbcClient db, DraftService drafts, PrivateData data) {
        this.db = db;
        this.drafts = drafts;
        this.data = data;
    }

    @Transactional
    public Result configure(long owner, UUID id, long version, Input input) {
        // Changing access increments the same optimistic version as editing the body.
        var draft = drafts.save(owner, id, version, new LetterController.Edit(null, null, null));
        long internal = db.sql("SELECT id FROM letters WHERE public_id=? AND owner_id=?")
            .params(id.toString(), owner).query(Long.class).single();
        String code = null;
        if (input.method() == Method.CODE) {
            byte[] bytes = new byte[24];
            random.nextBytes(bytes);
            code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }
        db.sql("""
            INSERT INTO letter_access(letter_id,version,method,encrypted_prompt,ignore_case,ignore_accents,code_hash)
            VALUES(?,?,?,?,?,?,?)
            """).params(internal, draft.version(), input.method().name(),
                data.seal(input.question(), "prompt:" + id + ":" + draft.version()),
                input.ignoreCase(), input.ignoreAccents(), code == null ? null : Answers.hash(code)).update();
        for (String raw : input.answers()) {
            String answer = Answers.normalize(raw, input.ignoreCase(), input.ignoreAccents());
            if (answer.isBlank()) throw ApiProblem.invalid();
            db.sql("INSERT INTO security_answers(letter_id,version,answer_hash) VALUES(?,?,?)")
                .params(internal, draft.version(), Answers.hash(answer)).update();
        }
        return new Result(draft.version(), code);
    }
}

@RestController
@Profile("mysql")
class AccessSettingsController {
    private final AccessSettings settings;

    AccessSettingsController(AccessSettings settings) { this.settings = settings; }

    @PutMapping("/api/v1/letters/{id}/access")
    AccessSettings.Result set(Principal principal, @PathVariable UUID id, @RequestHeader("If-Match") String tag,
                              @Valid @RequestBody AccessSettings.Input input) {
        return settings.configure(Long.parseLong(principal.getName()), id, LetterController.version(tag), input);
    }
}
