package dev.doungyie.audit;

import dev.doungyie.access.GuestService;
import dev.doungyie.release.ReleaseService;
import dev.doungyie.shared.ApiProblem;
import java.security.Principal;
import java.time.*;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@Service
@Profile("mysql")
class DeliveryReports {
    private final JdbcClient db;
    private final GuestService guest;
    private final ReleaseService releases;
    private final LetterActivity activity;
    private final Clock clock;

    DeliveryReports(JdbcClient db, GuestService guest, ReleaseService releases, LetterActivity activity, Clock clock) {
        this.db = db;
        this.guest = guest;
        this.releases = releases;
        this.activity = activity;
        this.clock = clock;
    }

    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC); }

    @Transactional
    public void reportReading(String token) {
        var grant = guest.fileGrant(token);
        long letter = db.sql("SELECT id FROM letters WHERE id=? AND version=? AND state='RELEASED' FOR UPDATE")
            .params(grant.letter(),grant.version()).query(Long.class).optional().orElseThrow(ApiProblem::missing);
        record(letter,"READER");
    }

    @Transactional
    public void reportOwner(long owner, UUID ref) {
        long letter = db.sql("""
            SELECT id FROM letters WHERE owner_id=? AND public_id=? AND state IN ('ARMED','RELEASED') FOR UPDATE
            """).params(owner,ref.toString()).query(Long.class).optional().orElseThrow(ApiProblem::missing);
        record(letter,"OWNER");
    }

    private void record(long letter, String source) {
        db.sql("""
            INSERT INTO delivery_reports(id,letter_id,source,reported_at) VALUES(?,?,?,?)
            ON DUPLICATE KEY UPDATE letter_id=letter_id
            """).params(UUID.randomUUID().toString(),letter,source,now()).update();
    }

    record Report(String id, String source, Instant reportedAt) {}

    List<Report> pending() {
        return db.sql("""
            SELECT r.id,r.source,r.reported_at FROM delivery_reports r JOIN letters l ON l.id=r.letter_id
            WHERE r.paused_at IS NULL AND l.state IN ('ARMED','RELEASED')
            ORDER BY r.reported_at,r.id LIMIT 100
            """).query((r,i) -> new Report(r.getString(1),r.getString(2),
                r.getObject(3,LocalDateTime.class).toInstant(ZoneOffset.UTC))).list();
    }

    @Transactional
    public void pause(long operator, UUID report) {
        db.sql("SELECT user_id FROM support_operators WHERE user_id=? FOR UPDATE").param(operator)
            .query(Long.class).optional().orElseThrow(ApiProblem::missing);
        record Target(long letter, String state) {}
        var target = db.sql("""
            SELECT l.id,l.state FROM delivery_reports r JOIN letters l ON l.id=r.letter_id
            WHERE r.id=? FOR UPDATE
            """).param(report.toString()).query((r,i)->new Target(r.getLong(1),r.getString(2)))
            .optional().orElseThrow(ApiProblem::missing);
        if ("PAUSED".equals(target.state())) return;
        if (!"ARMED".equals(target.state()) && !"RELEASED".equals(target.state())) throw ApiProblem.conflict();
        var time = now();
        if (db.sql("SELECT COUNT(*) FROM delivery_reports WHERE paused_by=? AND paused_at>?")
            .params(operator,time.minusMinutes(15)).query(Integer.class).single() >= 10)
            throw new ApiProblem(429,"RATE_LIMITED");
        db.sql("UPDATE letters SET state='PAUSED', updated_at=? WHERE id=?").params(time,target.letter()).update();
        db.sql("UPDATE delivery_reports SET paused_by=?,paused_at=? WHERE id=?")
            .params(operator,time,report.toString()).update();
        releases.stopDelivery(target.letter());
        activity.record(target.letter(),"PAUSED");
    }
}

@RestController
@Profile("mysql")
@RequestMapping("/api/v1")
class ReportController {
    private final DeliveryReports reports;
    ReportController(DeliveryReports reports) { this.reports = reports; }

    @PostMapping("/reading-session/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reader(@RequestHeader(value="X-Reading-Token", required=false) String token) {
        reports.reportReading(token);
    }

    @PostMapping("/letters/{id}/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void owner(Principal principal, @PathVariable UUID id) {
        reports.reportOwner(Long.parseLong(principal.getName()),id);
    }

    @GetMapping("/support/reports")
    List<DeliveryReports.Report> pending() { return reports.pending(); }

    @PostMapping("/support/reports/{id}/pause")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void pause(Principal principal, @PathVariable UUID id) {
        reports.pause(Long.parseLong(principal.getName()),id);
    }
}
