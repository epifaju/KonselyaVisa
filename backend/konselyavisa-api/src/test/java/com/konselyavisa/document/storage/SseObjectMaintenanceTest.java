package com.konselyavisa.document.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.CopyObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

@ExtendWith(MockitoExtension.class)
class SseObjectMaintenanceTest {

    @Mock
    private S3Client s3Client;

    private SseObjectMaintenance maintenance;

    @BeforeEach
    void setUp() {
        StorageProperties properties = new StorageProperties();
        properties.setBucket("docs");
        maintenance = new SseObjectMaintenance(s3Client, properties);
    }

    @Test
    void rewriteCopiesUnencryptedObjectsAndVerifiesSse() {
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder()
                        .contents(S3Object.builder().key("plain").build())
                        .isTruncated(false)
                        .build());
        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(HeadObjectResponse.builder().build())
                .thenReturn(HeadObjectResponse.builder()
                        .serverSideEncryption(ServerSideEncryption.AES256)
                        .build());
        when(s3Client.copyObject(any(CopyObjectRequest.class))).thenReturn(CopyObjectResponse.builder().build());

        assertThat(maintenance.rewriteUnencryptedObjects()).isEqualTo(1);

        ArgumentCaptor<CopyObjectRequest> captor = ArgumentCaptor.forClass(CopyObjectRequest.class);
        verify(s3Client).copyObject(captor.capture());
        assertThat(captor.getValue().serverSideEncryption()).isEqualTo(ServerSideEncryption.AES256);
        assertThat(captor.getValue().sourceKey()).isEqualTo("plain");
        assertThat(captor.getValue().destinationKey()).isEqualTo("plain");
    }

    @Test
    void rewriteFailsClosedWhenCopyStaysUnencrypted() {
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder()
                        .contents(List.of(S3Object.builder().key("plain").build()))
                        .isTruncated(false)
                        .build());
        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(HeadObjectResponse.builder().build());
        when(s3Client.copyObject(any(CopyObjectRequest.class))).thenReturn(CopyObjectResponse.builder().build());

        assertThatThrownBy(() -> maintenance.rewriteUnencryptedObjects())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unencrypted");
    }

    @Test
    void rewriteSkipsAlreadyEncryptedObjects() {
        when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder()
                        .contents(S3Object.builder().key("sealed").build())
                        .isTruncated(false)
                        .build());
        when(s3Client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(HeadObjectResponse.builder()
                        .serverSideEncryption(ServerSideEncryption.AES256)
                        .build());

        assertThat(maintenance.rewriteUnencryptedObjects()).isZero();
        verify(s3Client, never()).copyObject(any(CopyObjectRequest.class));
    }
}
