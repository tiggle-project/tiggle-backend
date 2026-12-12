import net.ltgt.gradle.errorprone.errorprone
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.jvm.toolchain.JavaLanguageVersion

plugins {
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.errorprone) apply false
}

allprojects {
    group = "com.tiggle"
    version = "0.0.1-SNAPSHOT"

    repositories {
        mavenCentral()
    }
}

subprojects {
    // 1. 공통 플러그인 적용
    apply(plugin = "java")
    apply(plugin = "checkstyle")
    apply(plugin = "com.diffplug.spotless")
    apply(plugin = "net.ltgt.errorprone")

    // 2. Java 21 툴체인 설정
    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }

    // 3. ErrorProne 컴파일러 의존성 연결
    dependencies {
        add("errorprone", rootProject.libs.errorprone.core)
    }

    // 4. Spotless (Palantir Java Format) 설정
    extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            palantirJavaFormat(rootProject.libs.versions.palantir.java.format.get())
            removeUnusedImports()
            trimTrailingWhitespace()
            endWithNewline()
        }
    }

    // 5. Checkstyle 버전 및 설정 파일 연결
    extensions.configure<org.gradle.api.plugins.quality.CheckstyleExtension> {
        toolVersion = rootProject.libs.versions.checkstyle.get()
        isIgnoreFailures = false
    }

    tasks.withType<JavaCompile>().configureEach {
        options.errorprone {
            disableWarningsInGeneratedCode.set(true)
        }
    }

    tasks.withType<Test> {
        useJUnitPlatform()
    }
}
