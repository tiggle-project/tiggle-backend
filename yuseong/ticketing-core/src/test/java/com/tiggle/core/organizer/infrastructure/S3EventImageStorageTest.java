package com.tiggle.core.organizer.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@ExtendWith(MockitoExtension.class)
class S3EventImageStorageTest {

    private static final String OBJECT_KEY = "events/1/550e8400-e29b-41d4-a716-446655440000.png";

    @Mock
    private S3Client s3Client;

    @Mock
    private S3Presigner s3Presigner;

    private S3EventImageStorage s3EventImageStorage;

    @BeforeEach
    void setUp() {
        S3Properties s3Properties = new S3Properties(
                "tiggle-events",
                "ap-northeast-2",
                "http://localhost:4566",
                true,
                "test",
                "test",
                Duration.ofMinutes(5));
        s3EventImageStorage = new S3EventImageStorage(s3Client, s3Presigner, s3Properties);
    }

    @Test
    @DisplayName("presignPutObject에서 SdkException이 발생하면 IMAGE_STORAGE_ERROR(502)로 변환한다")
    void convertsSdkExceptionToImageStorageErrorOnPresign() {
        given(s3Presigner.presignPutObject(any(PutObjectPresignRequest.class)))
                .willThrow(SdkClientException.create("network timeout"));

        assertThatThrownBy(() -> s3EventImageStorage.presignPutObject(OBJECT_KEY, "image/png", 1024L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.IMAGE_STORAGE_ERROR);
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 500})
    @DisplayName("presignPutObject에서 S3Exception이 발생하면 IMAGE_STORAGE_ERROR(502)로 변환한다")
    void convertsS3ExceptionToImageStorageErrorOnPresign(int statusCode) {
        given(s3Presigner.presignPutObject(any(PutObjectPresignRequest.class)))
                .willThrow(S3Exception.builder()
                        .statusCode(statusCode)
                        .message("s3 error")
                        .build());

        assertThatThrownBy(() -> s3EventImageStorage.presignPutObject(OBJECT_KEY, "image/png", 1024L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.IMAGE_STORAGE_ERROR);
    }

    @Test
    @DisplayName("headObject에서 NoSuchKeyException이 발생하면 Optional.empty를 반환한다")
    void returnsEmptyOnNoSuchKeyException() {
        given(s3Client.headObject(any(HeadObjectRequest.class)))
                .willThrow(NoSuchKeyException.builder().message("not found").build());

        assertThat(s3EventImageStorage.headObject(OBJECT_KEY)).isEmpty();
    }

    @Test
    @DisplayName("headObject에서 404 상태의 S3Exception이 발생하면 Optional.empty를 반환한다")
    void returnsEmptyOnNotFoundS3Exception() {
        given(s3Client.headObject(any(HeadObjectRequest.class)))
                .willThrow(S3Exception.builder()
                        .statusCode(404)
                        .message("not found")
                        .build());

        assertThat(s3EventImageStorage.headObject(OBJECT_KEY)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 500})
    @DisplayName("headObject에서 404가 아닌 S3Exception(403, 500)이 발생하면 IMAGE_STORAGE_ERROR(502)로 변환한다")
    void convertsNonNotFoundS3ExceptionToImageStorageErrorOnHeadObject(int statusCode) {
        given(s3Client.headObject(any(HeadObjectRequest.class)))
                .willThrow(S3Exception.builder()
                        .statusCode(statusCode)
                        .message("s3 failure")
                        .build());

        assertThatThrownBy(() -> s3EventImageStorage.headObject(OBJECT_KEY))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.IMAGE_STORAGE_ERROR);
    }

    @Test
    @DisplayName("headObject에서 일반 SdkException이 발생하면 IMAGE_STORAGE_ERROR(502)로 변환한다")
    void convertsSdkExceptionToImageStorageErrorOnHeadObject() {
        given(s3Client.headObject(any(HeadObjectRequest.class)))
                .willThrow(SdkClientException.create("connection reset"));

        assertThatThrownBy(() -> s3EventImageStorage.headObject(OBJECT_KEY))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.IMAGE_STORAGE_ERROR);
    }
}
