package com.konselyavisa.document.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Does not rewrite historical objects. Logs how many bucket objects still lack SSE-S3
 * so operators can run the documented backfill.
 */
@Component
@ConditionalOnProperty(
        prefix = "konselyavisa.storage",
        name = "sse-startup-check",
        havingValue = "true",
        matchIfMissing = true)
public class SseStartupCheck implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SseStartupCheck.class);

    private final SseObjectMaintenance sseObjectMaintenance;

    public SseStartupCheck(SseObjectMaintenance sseObjectMaintenance) {
        this.sseObjectMaintenance = sseObjectMaintenance;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int unencrypted = sseObjectMaintenance.countUnencryptedObjects();
            if (unencrypted > 0) {
                log.warn(
                        "Object storage has {} object(s) without SSE-S3. Historical objects stay unencrypted until rewrite. See docs/MINIO_SSE.md.",
                        unencrypted);
            }
        } catch (RuntimeException ex) {
            log.warn("SSE-S3 startup check did not complete; unencrypted historical objects may remain");
        }
    }
}
