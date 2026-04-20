package org.acme.dto;

import java.time.Instant;

public record MultipartUploadDTO(
    String key,
    String uploadId,
    String storageClass,
    Instant initiated) {
}
