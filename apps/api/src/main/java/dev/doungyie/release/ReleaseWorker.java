package dev.doungyie.release;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@Profile("mysql & release-worker")
class ReleaseWorker {
    private final ReleaseService service;

    ReleaseWorker(ReleaseService service) { this.service = service; }

    @Scheduled(fixedDelay = 10000)
    void checkDueLetters() {
        service.releaseDue();
    }
}
