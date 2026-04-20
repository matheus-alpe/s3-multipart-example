package org.acme.service;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.acme.dto.PresignedPartDTO;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import jakarta.enterprise.context.ApplicationScoped;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CreateMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListPartsRequest;
import software.amazon.awssdk.services.s3.model.MultipartUpload;
import software.amazon.awssdk.services.s3.model.Part;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

@ApplicationScoped
public class S3Service {

        private static final Logger LOG = Logger.getLogger(S3Service.class);

        private final S3Client s3;
        private final S3Presigner presigner;

        @ConfigProperty(name = "s3.bucket", defaultValue = "fallback-upload-bucket")
        String bucket;

        @ConfigProperty(name = "s3.presigned-download-expiry-minutes", defaultValue = "15")
        long presignedDownloadExpiryMinutes;

        public S3Service(
                        @ConfigProperty(name = "s3.endpoint") String endpoint,
                        @ConfigProperty(name = "s3.region") String region,
                        @ConfigProperty(name = "s3.access-key") String accessKey,
                        @ConfigProperty(name = "s3.secret-key") String secretKey) {
                var credentials = StaticCredentialsProvider.create(
                                AwsBasicCredentials.create(accessKey, secretKey));

                this.s3 = S3Client.builder()
                                .endpointOverride(URI.create(endpoint))
                                .region(Region.of(region))
                                .credentialsProvider(credentials)
                                .forcePathStyle(true)
                                .build();

                this.presigner = S3Presigner.builder()
                                .endpointOverride(URI.create(endpoint))
                                .region(Region.of(region))
                                .credentialsProvider(credentials)
                                .serviceConfiguration(S3Configuration.builder()
                                                .pathStyleAccessEnabled(true)
                                                .build())
                                .build();
        }

        public void createBucketIfNotExists() {
                var buckets = s3.listBuckets().buckets();
                boolean bucketExists = buckets.stream()
                                .anyMatch(b -> b.name().equals(this.bucket));

                if (!bucketExists) {
                        LOG.infof("Bucket '%s' does not exist. Creating it.", this.bucket);
                        s3.createBucket(b -> b.bucket(this.bucket));
                        LOG.infof("Bucket '%s' created successfully.", this.bucket);
                } else {
                        LOG.infof("Bucket '%s' already exists. Skipping creation.", this.bucket);
                }
        }

        public List<MultipartUpload> listMultipartUploads() {
                return s3.listMultipartUploads(b -> b.bucket(this.bucket))
                                .uploads();
        }

        public List<S3Object> listObjects() {
                return s3.listObjects(b -> b.bucket(this.bucket)).contents();
        }

        public String createMultipartUpload(String key) {
                LOG.infof("Initiating multipart upload for key: %s, bucket: %s", key, this.bucket);
                var response = s3.createMultipartUpload(
                                CreateMultipartUploadRequest.builder()
                                                .bucket(this.bucket)
                                                .key(key)
                                                .build());

                LOG.infof("Multipart upload created. uploadId: %s", response.uploadId());
                return response.uploadId();
        }

        public List<PresignedPartDTO> generatePresignedUrls(String key, String uploadId, List<Integer> parts) {
                LOG.infof("Generating presigned URLs for key: %s, uploadId: %s, parts: %s", key, uploadId, parts);
                return parts.stream()
                                .map(part -> {
                                        var presigned = presigner.presignUploadPart(b -> b
                                                        .signatureDuration(Duration.ofMinutes(15))
                                                        .uploadPartRequest(r -> r
                                                                        .bucket(this.bucket)
                                                                        .key(key)
                                                                        .uploadId(uploadId)
                                                                        .partNumber(part)));

                                        String url = presigned.url().toString();
                                        LOG.infof("Generated presigned URL for part %d: %s", part, url);
                                        return new PresignedPartDTO(part, url);
                                }).toList();
        }

        public void completeMultipartUpload(String key, String uploadId) {
                LOG.infof("Listing uploaded parts for key: %s, uploadId: %s", key, uploadId);

                // Fetch ETags directly from MinIO — the browser cannot read them due to
                // MinIO not supporting Access-Control-Expose-Headers: ETag in CORS.
                List<Part> uploadedParts = s3.listParts(
                                ListPartsRequest.builder()
                                                .bucket(this.bucket)
                                                .key(key)
                                                .uploadId(uploadId)
                                                .build())
                                .parts();

                LOG.infof("Found %d uploaded parts", uploadedParts.size());

                List<CompletedPart> completedParts = uploadedParts.stream()
                                .map(p -> CompletedPart.builder()
                                                .partNumber(p.partNumber())
                                                .eTag(p.eTag())
                                                .build())
                                .toList();

                LOG.infof("Completing multipart upload for key: %s, uploadId: %s, parts count: %d", key, uploadId,
                                completedParts.size());
                s3.completeMultipartUpload(
                                CompleteMultipartUploadRequest.builder()
                                                .bucket(this.bucket)
                                                .key(key)
                                                .uploadId(uploadId)
                                                .multipartUpload(m -> m.parts(completedParts))
                                                .build());
                LOG.infof("Multipart upload completed for key: %s", key);
        }

        public void abortMultipartUpload(String key, String uploadId) {
                LOG.infof("Aborting multipart upload for key: %s, uploadId: %s", key, uploadId);
                s3.abortMultipartUpload(b -> b
                                .bucket(this.bucket)
                                .key(key)
                                .uploadId(uploadId));
                LOG.infof("Multipart upload aborted for key: %s", key);
        }

        public String generatePresignedDownloadUrl(String key) {
                LOG.infof("Generating presigned download URL for key: %s", key);
                var getObjectRequest = GetObjectRequest.builder()
                                .bucket(this.bucket)
                                .key(key)
                                .responseContentDisposition("attachment; filename=\"" + key + "\"")
                                .build();

                var presignRequest = GetObjectPresignRequest.builder()
                                .signatureDuration(Duration.ofMinutes(presignedDownloadExpiryMinutes))
                                .getObjectRequest(getObjectRequest)
                                .build();

                String url = presigner.presignGetObject(presignRequest).url().toString();
                LOG.infof("Generated presigned download URL for key: %s", key);
                return url;
        }

        public void deleteObject(String key) {
                LOG.infof("Deleting object with key: %s from bucket: %s", key, this.bucket);
                s3.deleteObject(b -> b
                                .bucket(this.bucket)
                                .key(key));
                LOG.infof("Object with key: %s deleted successfully from bucket: %s", key, this.bucket);
        }
}
