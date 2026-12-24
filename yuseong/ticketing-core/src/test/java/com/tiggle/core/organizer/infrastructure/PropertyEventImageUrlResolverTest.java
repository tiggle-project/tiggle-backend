package com.tiggle.core.organizer.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PropertyEventImageUrlResolverTest {

    @ParameterizedTest
    @CsvSource({
        "https://cdn.tiggle.test, events/1/poster.jpg, https://cdn.tiggle.test/events/1/poster.jpg",
        "https://cdn.tiggle.test/, events/1/poster.jpg, https://cdn.tiggle.test/events/1/poster.jpg",
        "https://cdn.tiggle.test///, ///events/1/poster.jpg, https://cdn.tiggle.test/events/1/poster.jpg",
        "http://localhost:4566/tiggle-events/, events/2/banner.png, http://localhost:4566/tiggle-events/events/2/banner.png"
    })
    @DisplayName("베이스 URL과 객체 키의 슬래시 경계를 정규화해 절대 이미지 URL을 조합한다")
    void resolvesNormalizedAbsoluteUrl(String baseUrl, String objectKey, String expectedUrl) {
        PropertyEventImageUrlResolver resolver = new PropertyEventImageUrlResolver(new StorageProperties(baseUrl));

        assertThat(resolver.resolve(objectKey)).isEqualTo(expectedUrl);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "/relative/path", "ftp://cdn.tiggle.test"})
    @DisplayName("유효하지 않은 publicBaseUrl 설정은 StorageProperties 생성 시 예외를 던진다")
    void rejectsInvalidPublicBaseUrl(String invalidBaseUrl) {
        assertThatThrownBy(() -> new StorageProperties(invalidBaseUrl)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("객체 키가 비어 있거나 슬래시뿐이면 예외를 던진다")
    void rejectsBlankOrSlashOnlyObjectKey() {
        PropertyEventImageUrlResolver resolver =
                new PropertyEventImageUrlResolver(new StorageProperties("https://cdn.tiggle.test"));

        assertThatThrownBy(() -> resolver.resolve(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve("   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve("///")).isInstanceOf(IllegalArgumentException.class);
    }
}
