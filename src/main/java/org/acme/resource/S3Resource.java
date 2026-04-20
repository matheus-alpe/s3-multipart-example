package org.acme.resource;

import java.util.List;

import org.acme.dto.AbortMultipartRequestDTO;
import org.acme.dto.MultipartBodyDTO;
import org.acme.dto.MultipartDTO;
import org.acme.dto.MultipartUploadDTO;
import org.acme.dto.PresignedDownloadResponseDTO;
import org.acme.dto.PresignedPartDTO;
import org.acme.dto.S3ObjectDTO;
import org.acme.dto.StartRequestDTO;
import org.acme.service.S3Service;

import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

@Path("/uploads")
public class S3Resource {
    private final S3Service s3Service;

    @Inject
    public S3Resource(S3Service s3Service) {
        this.s3Service = s3Service;
    }

    @GET
    @Path("/list-multipart")
    public List<MultipartUploadDTO> listUploads() {
        return s3Service.listMultipartUploads()
                .stream()
                .map(upload -> new MultipartUploadDTO(
                        upload.key(),
                        upload.uploadId(),
                        upload.storageClassAsString(),
                        upload.initiated()))
                .toList();
    }

    @GET
    @Path("/list-objects")
    public List<S3ObjectDTO> listObjects() {
        return s3Service.listObjects()
                .stream()
                .map(obj -> new S3ObjectDTO(
                        obj.key(),
                        obj.size(),
                        obj.lastModified(),
                        obj.eTag(),
                        obj.storageClassAsString()))
                .toList();
    }

    @GET
    @Path("/download-url")
    public PresignedDownloadResponseDTO downloadUrl(@QueryParam("key") String key) {
        return new PresignedDownloadResponseDTO(s3Service.generatePresignedDownloadUrl(key));
    }

    @POST
    @Path("/start")
    public MultipartBodyDTO start(StartRequestDTO request) {
        String uploadId = s3Service.createMultipartUpload(request.filename());
        return new MultipartBodyDTO(request.filename(), uploadId);
    }

    @POST
    @Path("/urls")
    public List<PresignedPartDTO> urls(MultipartDTO<Integer> request) {
        return s3Service.generatePresignedUrls(request.key(), request.uploadId(), request.parts());
    }

    @POST
    @Path("/complete")
    public void complete(MultipartBodyDTO request) {
        s3Service.completeMultipartUpload(request.key(), request.uploadId());
    }

    @POST
    @Path("/abort")
    public void abort(AbortMultipartRequestDTO request) {
        s3Service.abortMultipartUpload(request.key(), request.uploadId());
    }

    @DELETE
    @Path("/delete-object")
    public void deleteObject(AbortMultipartRequestDTO request) {
        s3Service.deleteObject(request.key());
    }
}