package com.konselyavisa.document.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Reports historical objects that still lack SSE-S3. When
 * {@code konselyavisa.storage.sse-rewrite-on-startup=true}, rewrites those objects
 * in place and fails closed if any remain unencrypted.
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
    private final StorageProperties properties;

    public SseStartupCheck(SseObjectMaintenance sseObjectMaintenance, StorageProperties properties) {
        this.sseObjectMaintenance = sseObjectMaintenance;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (properties.isSseRewriteOnStartup()) {
                int rewritten = sseObjectMaintenance.rewriteUnencryptedObjects();
                int remaining = sseObjectMaintenance.countUnencryptedObjects();
                if (remaining > 0) {
                    throw new IllegalStateException(
                            "SSE-S3 rewrite left " + remaining + " unencrypted object(s)");
                }
                log.info("SSE-S3 startup rewrite completed; rewritten={}", rewritten);
                return;
            }
            int unencrypted = sseObjectMaintenance.countUnencryptedObjects();
            if (unencrypted > 0) {
                log.warn(
                        "Object storage has {} object(s) without SSE-S3. Historical objects stay unencrypted until rewrite. See docs/MINIO_SSE.md.",
                        unencrypted);
            }
        } catch (RuntimeException ex) {
            if (properties.isSseRewriteOnStartup()) {
                throw ex;
            }
            log.warn("SSE-S3 startup check did not complete; unencrypted historical objects may remain");
        }
    }
}
