package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

@Service
public class StorageService {
    private static final Logger log = LoggerFactory.getLogger(StorageService.class);
    public record UploadResult(String objectKey, long objectSize) {}

    private final AppProperties appProperties;
    private final S3Client s3Client;

    public StorageService(AppProperties appProperties) {
        this.appProperties = appProperties;
        if (!appProperties.getStorage().isEnabled()) {
            this.s3Client = null;
            return;
        }
        S3Client client = buildClient();
        if (appProperties.getStorage().isAutoCreateBucket()) {
            ensureBucketExists(client);
        }
        this.s3Client = client;
    }

    public boolean isEnabled() {
        return appProperties.getStorage().isEnabled();
    }

    public UploadResult uploadOutput(Long userId, Long jobId, String outputName, String mimeType, byte[] bytes) {
        if (!isEnabled()) {
            return null;
        }
        if (s3Client == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Object storage client is unavailable.");
        }
        String key = "users/" + userId + "/jobs/" + jobId + "/" + safeOutputName(outputName);
        return putBytes(key, mimeType, bytes);
    }

    public UploadResult uploadInput(Long userId, Long jobId, String inputName, String mimeType, byte[] bytes) {
        if (!isEnabled()) {
            return null;
        }
        if (s3Client == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Object storage client is unavailable.");
        }
        String key = "users/" + userId + "/jobs/" + jobId + "/input/" + safeOutputName(inputName);
        return putBytes(key, mimeType, bytes);
    }

    private UploadResult putBytes(String key, String mimeType, byte[] bytes) {
        try {
            PutObjectRequest.Builder reqBuilder = PutObjectRequest.builder()
                .bucket(appProperties.getStorage().getBucket())
                .key(key)
                .contentType(mimeType == null ? "application/octet-stream" : mimeType);
            applyEncryptionPolicy(reqBuilder);
            s3Client.putObject(reqBuilder.build(), RequestBody.fromBytes(bytes));
            return new UploadResult(key, bytes.length);
        } catch (S3Exception ex) {
            log.error("Storage upload failed. bucket={} key={} status={}", appProperties.getStorage().getBucket(), key, ex.statusCode(), ex);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Object storage upload failed.");
        }
    }

    public byte[] downloadObject(String objectKey) {
        if (!isEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Object storage disabled.");
        }
        if (s3Client == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Object storage client is unavailable.");
        }
        try {
            GetObjectRequest req = GetObjectRequest.builder()
                .bucket(appProperties.getStorage().getBucket())
                .key(objectKey)
                .build();
            return s3Client.getObjectAsBytes(req).asByteArray();
        } catch (S3Exception ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Stored media not found.");
        }
    }

    public ResponseInputStream<GetObjectResponse> downloadObjectStream(String objectKey) {
        if (!isEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Object storage disabled.");
        }
        if (s3Client == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Object storage client is unavailable.");
        }
        try {
            GetObjectRequest req = GetObjectRequest.builder()
                .bucket(appProperties.getStorage().getBucket())
                .key(objectKey)
                .build();
            return s3Client.getObject(req);
        } catch (S3Exception ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Stored media not found.");
        }
    }

    public void deleteObjectIfExists(String objectKey) {
        if (!isEnabled() || objectKey == null || objectKey.isBlank()) {
            return;
        }
        if (s3Client == null) {
            return;
        }
        try {
            s3Client.deleteObject(builder -> builder.bucket(appProperties.getStorage().getBucket()).key(objectKey));
        } catch (Exception ignored) {
            // non-blocking cleanup
        }
    }

    @PreDestroy
    public void close() {
        if (s3Client != null) {
            s3Client.close();
        }
    }

    private S3Client buildClient() {
        String region = appProperties.getStorage().getRegion();
        if (region == null || region.isBlank()) {
            region = "us-east-1";
        }
        AwsBasicCredentials credentials = AwsBasicCredentials.create(
            Objects.toString(appProperties.getStorage().getAccessKey(), ""),
            Objects.toString(appProperties.getStorage().getSecretKey(), "")
        );
        var builder = S3Client.builder()
            .region(Region.of(region))
            .credentialsProvider(StaticCredentialsProvider.create(credentials))
            .forcePathStyle(appProperties.getStorage().isPathStyle());
        String endpoint = appProperties.getStorage().getEndpoint();
        if (endpoint != null && !endpoint.isBlank()) {
            builder = builder.endpointOverride(URI.create(endpoint));
        }
        return builder.build();
    }

    private String safeOutputName(String outputName) {
        if (outputName == null || outputName.isBlank()) {
            return "output.bin";
        }
        return outputName.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void applyEncryptionPolicy(PutObjectRequest.Builder reqBuilder) {
        if (!appProperties.getStorage().isSseEnabled()) {
            return;
        }
        String mode = Objects.toString(appProperties.getStorage().getSseMode(), "AES256").trim().toUpperCase();
        if ("KMS".equals(mode) || "AWS_KMS".equals(mode)) {
            reqBuilder.serverSideEncryption(ServerSideEncryption.AWS_KMS);
            String keyId = appProperties.getStorage().getSseKmsKeyId();
            if (keyId != null && !keyId.isBlank()) {
                reqBuilder.ssekmsKeyId(keyId.trim());
            }
            return;
        }
        reqBuilder.serverSideEncryption(ServerSideEncryption.AES256);
    }

    private void ensureBucketExists(S3Client client) {
        String bucket = appProperties.getStorage().getBucket();
        if (bucket == null || bucket.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Object storage bucket is missing.");
        }
        try {
            client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            return;
        } catch (S3Exception ex) {
            if (ex.statusCode() != 404) {
                log.error("Storage bucket check failed. bucket={} status={}", bucket, ex.statusCode(), ex);
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Object storage bucket check failed.");
            }
        }
        try {
            client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            log.info("Created missing object storage bucket: {}", bucket);
        } catch (S3Exception ex) {
            if (ex.statusCode() == 409) {
                return;
            }
            log.error("Storage bucket creation failed. bucket={} status={}", bucket, ex.statusCode(), ex);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Object storage bucket creation failed.");
        }
    }
}
