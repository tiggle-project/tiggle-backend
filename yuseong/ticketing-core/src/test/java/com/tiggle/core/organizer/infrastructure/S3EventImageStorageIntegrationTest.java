package com.tiggle.core.organizer.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.core.LocalStackTestcontainersConfiguration;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.organizer.application.EventImageStorage;
import com.tiggle.core.organizer.application.PresignedPutUrl;
import com.tiggle.core.organizer.application.UploadedImageMetadata;
import com.tiggle.core.organizer.domain.EventImage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, LocalStackTestcontainersConfiguration.class})
class S3EventImageStorageIntegrationTest {

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Autowired
    private EventImageStorage eventImageStorage;

    @Test
    @DisplayName("발급받은 Presigned PUT URL로 실제 업로드한 뒤 HeadObject로 타입과 크기를 검증한다")
    void presignPutUploadAndHeadObjectSucceed() throws Exception {
        byte[] payload = "fake-png-image-payload".getBytes(StandardCharsets.UTF_8);
        String objectKey = EventImage.generateObjectKey(101L, "image/png");

        PresignedPutUrl presigned = eventImageStorage.presignPutObject(objectKey, "image/png", payload.length);

        assertThat(presigned.uploadUrl()).isNotBlank();
        assertThat(presigned.uploadUrl()).contains("X-Amz-SignedHeaders=");
        assertThat(presigned.uploadUrl()).contains("content-length").contains("content-type");
        assertThat(presigned.expiresAt()).isAfter(Instant.now());
        assertThat(presigned.requiredHeaders()).containsEntry("Content-Type", "image/png");

        HttpRequest putRequest = HttpRequest.newBuilder(URI.create(presigned.uploadUrl()))
                .header("Content-Type", presigned.requiredHeaders().get("Content-Type"))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();
        HttpResponse<String> response = httpClient.send(putRequest, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);

        Optional<UploadedImageMetadata> metadata = eventImageStorage.headObject(objectKey);
        assertThat(metadata).isPresent();
        assertThat(metadata.get().contentType()).isEqualTo("image/png");
        assertThat(metadata.get().fileSize()).isEqualTo(payload.length);
    }

    @Test
    @DisplayName("서명된 파일 크기와 다른 크기의 본문으로 Presigned PUT 업로드를 시도하면 S3가 거절한다")
    void rejectsPresignedPutWhenPayloadSizeMismatchesSignature() throws Exception {
        byte[] declaredPayload = "1234567890".getBytes(StandardCharsets.UTF_8);
        byte[] largerPayload = "1234567890-extra-bytes".getBytes(StandardCharsets.UTF_8);
        String objectKey = EventImage.generateObjectKey(102L, "image/jpeg");

        PresignedPutUrl presigned = eventImageStorage.presignPutObject(objectKey, "image/jpeg", declaredPayload.length);

        HttpRequest putRequest = HttpRequest.newBuilder(URI.create(presigned.uploadUrl()))
                .header("Content-Type", "image/jpeg")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(largerPayload))
                .build();
        HttpResponse<String> response = httpClient.send(putRequest, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(eventImageStorage.headObject(objectKey)).isEmpty();
    }

    @Test
    @DisplayName("서명된 Content-Type과 다른 헤더로 Presigned PUT 업로드를 시도하면 S3가 거절한다")
    void rejectsPresignedPutWhenContentTypeMismatchesSignature() throws Exception {
        byte[] payload = "webp-bytes".getBytes(StandardCharsets.UTF_8);
        String objectKey = EventImage.generateObjectKey(103L, "image/webp");

        PresignedPutUrl presigned = eventImageStorage.presignPutObject(objectKey, "image/webp", payload.length);

        HttpRequest putRequest = HttpRequest.newBuilder(URI.create(presigned.uploadUrl()))
                .header("Content-Type", "image/png")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();
        HttpResponse<String> response = httpClient.send(putRequest, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(eventImageStorage.headObject(objectKey)).isEmpty();
    }

    @Test
    @DisplayName("S3에 업로드되지 않은 객체 키로 HeadObject를 호출하면 빈 Optional을 반환한다")
    void returnsEmptyWhenObjectDoesNotExist() {
        String missingKey = EventImage.generateObjectKey(104L, "image/jpeg");

        assertThat(eventImageStorage.headObject(missingKey)).isEmpty();
    }
}
