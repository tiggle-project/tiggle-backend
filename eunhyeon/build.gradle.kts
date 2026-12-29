import com.diffplug.gradle.spotless.SpotlessExtension

plugins {
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.errorprone) apply false
}

val palantirJavaFormatVersion = libs.versions.palantir.java.format.get()
val checkstyleVersion = libs.versions.checkstyle.get()
val errorproneCore = libs.errorprone.core

subprojects {
    apply(plugin = "java")
    apply(plugin = "com.diffplug.spotless")
    apply(plugin = "checkstyle")
    apply(plugin = "net.ltgt.errorprone")

    group = "com.tiggle"

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion = JavaLanguageVersion.of(21)
        }
    }

    // 포맷은 Spotless만 맡는다. Checkstyle에는 공백·들여쓰기 규칙을 넣지 않는다.
    extensions.configure<SpotlessExtension> {
        java {
            palantirJavaFormat(palantirJavaFormatVersion)
            trimTrailingWhitespace()
            endWithNewline()
        }
    }

    // 테스트 메서드 이름에 밑줄을 쓸 수 있도록 Checkstyle은 main에만 건다.
    extensions.configure<CheckstyleExtension> {
        toolVersion = checkstyleVersion
        configFile = rootProject.file("config/checkstyle/checkstyle.xml")
        maxWarnings = 0
    }
    tasks.named("checkstyleTest") {
        enabled = false
    }

    // Error Prone 경고는 빌드를 실패시키지 않는다(-Werror 미사용, 2026-12-17 결정).
    dependencies {
        add("errorprone", errorproneCore)
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}
