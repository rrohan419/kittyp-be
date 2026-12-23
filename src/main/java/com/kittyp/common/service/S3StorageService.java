/**
 * @author rrohan419@gmail.com
 */
package com.kittyp.common.service;

import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.kittyp.common.dto.FileUploadRequest;
import com.kittyp.common.exception.CustomException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

/**
 * @author rrohan419@gmail.com
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class S3StorageService {

    @Value("${aws.invoice.bucket.name}")
    private String invoiceBucket;

    @Value("${aws.user.bucket.name}")
    private String userBucket;

    private final S3Presigner s3Presigner;

    private final S3Client s3Client;

    public String uploadInvoice(String orderId, byte[] pdfBytes) {
        String key = "invoices/" + orderId + ".pdf";
        try {
            PutObjectRequest put = PutObjectRequest.builder()
                    .bucket(invoiceBucket)
                    .key(key)
                    .contentType("application/pdf")
                    .build();
            s3Client.putObject(put, RequestBody.fromBytes(pdfBytes));
        } catch (Exception e) {
            log.error("Error uploading invoice for order number {}: {}", orderId, e.getMessage());
            throw new CustomException("Failed to upload invoice PDF", HttpStatus.INTERNAL_SERVER_ERROR, e);
        }

        return key;
    }

    public String uploadTreatmentInvoice(String objectKey, byte[] pdfBytes) {
        try {
            PutObjectRequest put = PutObjectRequest.builder()
                    .bucket(invoiceBucket)
                    .key(objectKey)
                    .contentType("application/pdf")
                    .build();
            s3Client.putObject(put, RequestBody.fromBytes(pdfBytes));
        } catch (Exception e) {
            log.error("Error uploading treatment invoice {}: {}", objectKey, e.getMessage());
            throw new CustomException("Failed to upload treatment invoice PDF", HttpStatus.INTERNAL_SERVER_ERROR, e);
        }
        return objectKey;
    }

    public byte[] downloadTreatmentInvoice(String objectKey) {
        try {
            ResponseBytes<GetObjectResponse> bytes = s3Client.getObjectAsBytes(GetObjectRequest.builder()
                    .bucket(invoiceBucket)
                    .key(objectKey)
                    .build());
            return bytes.asByteArray();
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                throw new CustomException("Treatment invoice PDF not found", HttpStatus.NOT_FOUND);
            }
            throw new CustomException("Failed to download treatment invoice PDF", HttpStatus.INTERNAL_SERVER_ERROR, e);
        }
    }

    public URL presignedTreatmentInvoiceUrl(String objectKey, Duration ttl) {
        try {
            s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(invoiceBucket)
                    .key(objectKey)
                    .build());
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                throw new CustomException("Treatment invoice PDF not found", HttpStatus.NOT_FOUND);
            }
            throw e;
        }
        PresignedGetObjectRequest presignedRequest = s3Presigner.presignGetObject(builder -> builder
                .signatureDuration(ttl)
                .getObjectRequest(getReq -> getReq.bucket(invoiceBucket).key(objectKey)));
        return presignedRequest.url();
    }

    // public URL presignedUrl(String orderId, Duration ttl) {
    // String key = "invoices/" + orderId + ".pdf";
    // PresignedGetObjectRequest presignedRequest =
    // s3Presigner.presignGetObject(builder ->
    // builder.signatureDuration(ttl)
    // .getObjectRequest(getReq ->
    // getReq.bucket(bucket)
    // .key(key)
    // )
    // );
    //
    // return presignedRequest.url();
    // }

    public URL presignedInvoiceUrl(String orderId, Duration ttl) {
        String key = "invoices/" + orderId + ".pdf";

        // Check if object exists
        try {
            s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(invoiceBucket)
                    .key(key)
                    .build());
        } catch (S3Exception e) {
            if (e.awsErrorDetails() != null &&
                    "Not Found".equalsIgnoreCase(e.awsErrorDetails().errorMessage()) ||
                    e.statusCode() == 404) {
                log.warn("Invoice not found in S3 for order ID: {}", orderId);
                throw new CustomException("Invoice not avaliable for order number : " + orderId, HttpStatus.NOT_FOUND);
            }
            throw e; // other AWS errors (e.g., credentials issue)
        }

        // Generate presigned URL
        PresignedGetObjectRequest presignedRequest = s3Presigner
                .presignGetObject(builder -> builder.signatureDuration(ttl)
                        .getObjectRequest(getReq -> getReq.bucket(invoiceBucket)
                                .key(key)));

        return presignedRequest.url();
    }

    private String uploadFile(String folder, String fileName, byte[] fileData, String contentType) {
        String key = resolveFreeKey(folder, fileName);

        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(userBucket)
                .key(key)
                .contentType(contentType)
                .build();

        try {
            s3Client.putObject(putRequest, RequestBody.fromBytes(fileData));

            // generate S3 URL if needed
            return s3Client.utilities()
                    .getUrl(b -> b.bucket(userBucket).key(key))
                    .toExternalForm();
        } catch (Exception e) {
            throw new RuntimeException("Failed to upload file to S3: " + e.getMessage(), e);
        }
    }

    // Adds a timestamp (plus a short random part, for same-millisecond uploads) before the extension
    private String resolveFreeKey(String folder, String fileName) {
        String base = fileName;
        String ext = "";
        int dot = fileName.lastIndexOf('.');
        if (dot > 0) {
            base = fileName.substring(0, dot);
            ext = fileName.substring(dot);
        }
        String suffix = System.currentTimeMillis() + "-"
                + java.util.UUID.randomUUID().toString().substring(0, 4);
        String prefix = folder != null && !folder.isEmpty() ? folder + "/" : "";
        return prefix + base + "_" + suffix + ext;
    }

    public List<String> uploadMultipleFiles(String folder, List<FileUploadRequest> files) {
        List<String> uploadedKeys = new ArrayList<>();

        for (FileUploadRequest file : files) {
            String publicUrl = uploadFile(folder, file.getFileName(), file.getData(), file.getContentType());
            uploadedKeys.add(publicUrl);
        }

        return uploadedKeys;
    }

    public String uploadUserObject(String key, byte[] data, String contentType) {
        try {
            s3Client.putObject(PutObjectRequest.builder()
                    .bucket(userBucket)
                    .key(key)
                    .contentType(contentType)
                    .build(), RequestBody.fromBytes(data));
            return key;
        } catch (Exception e) {
            throw new CustomException("Failed to upload file to S3", HttpStatus.INTERNAL_SERVER_ERROR, e);
        }
    }

    public URL presignedUserObjectUrl(String key, Duration ttl) {
        PresignedGetObjectRequest request = s3Presigner.presignGetObject(builder -> builder
                .signatureDuration(ttl)
                .getObjectRequest(get -> get.bucket(userBucket).key(key)));
        return request.url();
    }

    public String userObjectKeyFromUrl(String fileUrl) {
        URI uri;
        try {
            uri = URI.create(fileUrl);
        } catch (IllegalArgumentException ex) {
            throw new CustomException("Certificate location is invalid", HttpStatus.BAD_REQUEST);
        }
        String bucketHost = s3Client.utilities().getUrl(b -> b.bucket(userBucket).key("validation")).getHost();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || !bucketHost.equalsIgnoreCase(uri.getHost()) || uri.getPort() != -1
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || uri.getPath() == null || !uri.getPath().startsWith("/")) {
            throw new CustomException("Certificate location is not supported", HttpStatus.BAD_REQUEST);
        }
        return uri.getPath().substring(1);
    }

    public String getPublicUrl(String key) {
        return "https://" + userBucket + ".s3.amazonaws.com/" + key;
    }

    public void deleteUserFileFromS3(String key) {
        try {
            DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                    .bucket(userBucket)
                    .key(key).build();
            s3Client.deleteObject(deleteObjectRequest);
        } catch (Exception e) {
            throw new CustomException("Failed to delete file from S3: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    public void deleteUserFileFromS3viaUrl(String fileUrl) {
        try {
            // Extract the key from the S3 URL
            String key = extractKeyFromUrl(fileUrl);

            // Delete the file using the extracted key
            DeleteObjectRequest deleteObjectRequest = DeleteObjectRequest.builder()
                    .bucket(userBucket)
                    .key(key)
                    .build();
            s3Client.deleteObject(deleteObjectRequest);

        } catch (Exception e) {
            throw new CustomException("Failed to delete file from S3: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private String extractKeyFromUrl(String fileUrl) throws Exception {
        // Create a URI from the provided URL
        URI uri = new URI(fileUrl);

        // Get the path (after the bucket name and domain)
        String path = uri.getPath();

        // The path will have a leading "/", so remove that
        if (path.startsWith("/")) {
            path = path.substring(1);
        }

        // Return the key (the part after the bucket name)
        return path;
    }

}
