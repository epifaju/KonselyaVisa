package com.konselyavisa.document.storage;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/**
 * Shared MinIO Testcontainers factory. Every document/branding IT must start MinIO
 * through this helper so SSE-S3 KMS cannot be omitted.
 */
public final class MinioTestContainers {

    public static final String ROOT_USER = "minio";
    public static final String ROOT_PASSWORD = "minioDevPass1";
    public static final String KMS_SECRET_KEY =
            "konselyavisa-minio-sse:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

    private MinioTestContainers() {}

    @SuppressWarnings("resource")
    public static GenericContainer<?> create() {
        return new GenericContainer<>("minio/minio:latest")
                .withEnv("MINIO_ROOT_USER", ROOT_USER)
                .withEnv("MINIO_ROOT_PASSWORD", ROOT_PASSWORD)
                .withEnv("MINIO_KMS_SECRET_KEY", KMS_SECRET_KEY)
                .withCommand("server", "/data")
                .withExposedPorts(9000)
                .waitingFor(Wait.forListeningPort());
    }
}
