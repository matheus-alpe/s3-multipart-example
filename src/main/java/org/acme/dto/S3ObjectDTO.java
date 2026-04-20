package org.acme.dto;

import java.time.Instant;

public record S3ObjectDTO(
    String key,
    long size,
    Instant lastModified,
    String eTag,
    String storageClass) {

}
