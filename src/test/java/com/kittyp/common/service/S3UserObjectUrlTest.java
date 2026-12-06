package com.kittyp.common.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.kittyp.common.exception.CustomException;

import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Utilities;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class S3UserObjectUrlTest {
    @Test
    void acceptsOnlyUrlsForConfiguredUserBucket() {
        S3Client client = mock(S3Client.class);
        S3Utilities utilities = S3Utilities.builder().region(Region.AP_SOUTH_1).build();
        when(client.utilities()).thenReturn(utilities);
        S3StorageService service = new S3StorageService(mock(S3Presigner.class), client);
        ReflectionTestUtils.setField(service, "userBucket", "test-user-bucket");
        String url = utilities.getUrl(b -> b.bucket("test-user-bucket")
                .key("clinical/a/p/vaccines/2026/01/cert.pdf")).toString();
        assertEquals("clinical/a/p/vaccines/2026/01/cert.pdf", service.userObjectKeyFromUrl(url));
        assertThrows(CustomException.class,
                () -> service.userObjectKeyFromUrl("https://other.example/clinical/a/p/vaccines/2026/01/cert.pdf"));
        assertThrows(CustomException.class, () -> service.userObjectKeyFromUrl(url + "?unexpected=1"));
    }
}
