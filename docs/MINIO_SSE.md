# MinIO SSE-S3

Spring Boot stays the download authority. Objects are encrypted at rest with SSE-S3. There is no presigned URL.

## Local / demo KMS

Compose and `.env.example` set a **static local/demo** key:

```
MINIO_KMS_SECRET_KEY=konselyavisa-minio-sse:<base64-32-byte-key>
```

This is the same class of secret as the other Compose demo passwords. Production must use a real KMS (KES / Vault), not this static key.

MinIO SSE-S3 **fails** if `MINIO_KMS_SECRET_KEY` is missing. A MinIO container started without that variable must be **recreated** (keep the `minio_data` volume):

```
docker compose -f infrastructure/docker-compose.yml up -d --force-recreate --no-deps minio
```

## Do not rotate the static key blindly

SSE-S3 objects are wrapped with the current KMS key. If `MINIO_KMS_SECRET_KEY` is lost or rotated without a planned re-encrypt:

- existing SSE objects become **unreadable**
- downloads through the API fail with `error.document.storage_unavailable`

Keep the key with the other environment secrets. Rotate only with a documented rewrite onto the new key, after a backup of `minio_data`. Never change the key on a running demo volume “to try a new value”.

## Historical objects

Objects already stored in `minio_data` **before** SSE was enabled stay unencrypted until they are rewritten. New `put` calls send `AES256` and the API fails closed if the stored object is not encrypted. Bucket default encryption is applied at startup; a failure aborts storage rather than writing plaintext.

On API startup, `SseStartupCheck` logs how many objects still lack SSE-S3. It does **not** rewrite them unless `KONSELYAVISA_STORAGE_SSE_REWRITE_ON_STARTUP=true`.

Rewrite / backfill (same bucket, copy-in-place with SSE):

1. Confirm MinIO is running **with** the same `MINIO_KMS_SECRET_KEY` that will remain in use.
2. Run the rewrite once, using either path:
   - Set `KONSELYAVISA_STORAGE_SSE_REWRITE_ON_STARTUP=true` and restart the API. Startup copies each unencrypted object onto itself with `AES256`, verifies `HEAD`, and **fails closed** if any object remains unencrypted.
   - Or copy with the MinIO client (`mc`) against the local API port:

```
mc alias set konselya http://localhost:9010 minio minioDevPass1
mc encrypt set sse-s3 konselya/konselyavisa-docs
mc cp --recursive konselya/konselyavisa-docs konselya/konselyavisa-docs
```

   The API bean `SseObjectMaintenance.rewriteUnencryptedObjects()` is the same copy-in-place used by the startup flag.
3. Set the rewrite flag back to `false`, restart the API, and confirm the unencrypted count is `0`.

Until that rewrite, do not claim that historical objects are encrypted.

## Recreate after enabling KMS

If the local stack was started before KMS was added, recreate **only** MinIO as above. Existing plaintext objects remain readable and unencrypted until the rewrite. New uploads require KMS.
