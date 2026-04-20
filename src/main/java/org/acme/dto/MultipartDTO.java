package org.acme.dto;

import java.util.List;

public record MultipartDTO<T>(String key, String uploadId, List<T> parts) {
}
