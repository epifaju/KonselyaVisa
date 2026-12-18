package com.konselyavisa.document.storage;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.MetadataDirective;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

/**
 * Historical objects written before SSE-S3 stay unencrypted until rewritten.
 * Operators run {@link #rewriteUnencryptedObjects()} or enable
 * {@code konselyavisa.storage.sse-rewrite-on-startup}.
 */
@Component
public class SseObjectMaintenance {

    private static final Logger log = LoggerFactory.getLogger(SseObjectMaintenance.class);

    private final S3Client s3Client;
    private final StorageProperties properties;

    public SseObjectMaintenance(S3Client s3Client, StorageProperties properties) {
        this.s3Client = s3Client;
        this.properties = properties;
    }

    public int countUnencryptedObjects() {
        return listUnencryptedKeys().size();
    }

    public List<String> listUnencryptedKeys() {
        List<String> unencrypted = new ArrayList<>();
        String continuation = null;
        do {
            ListObjectsV2Response page = s3Client.listObjectsV2(ListObjectsV2Request.builder()
                    .bucket(properties.getBucket())
                    .continuationToken(continuation)
                    .build());
            for (S3Object object : page.contents()) {
                if (!isEncrypted(object.key())) {
                    unencrypted.add(object.key());
                }
            }
            continuation = Boolean.TRUE.equals(page.isTruncated()) ? page.nextContinuationToken() : null;
        } while (continuation != null);
        return unencrypted;
    }

    public int rewriteUnencryptedObjects() {
        List<String> keys = listUnencryptedKeys();
        int rewritten = 0;
        for (String key : keys) {
            s3Client.copyObject(CopyObjectRequest.builder()
                    .sourceBucket(properties.getBucket())
                    .sourceKey(key)
                    .destinationBucket(properties.getBucket())
                    .destinationKey(key)
                    .metadataDirective(MetadataDirective.COPY)
                    .serverSideEncryption(ServerSideEncryption.AES256)
                    .build());
            if (!isEncrypted(key)) {
                throw new IllegalStateException("Object remained unencrypted after SSE-S3 rewrite");
            }
            rewritten++;
        }
        log.info("Rewrote {} object(s) with SSE-S3 in bucket {}", rewritten, properties.getBucket());
        return rewritten;
    }

    private boolean isEncrypted(String key) {
        HeadObjectResponse head = s3Client.headObject(HeadObjectRequest.builder()
                .bucket(properties.getBucket())
                .key(key)
                .build());
        return head.serverSideEncryption() == ServerSideEncryption.AES256;
    }
}
