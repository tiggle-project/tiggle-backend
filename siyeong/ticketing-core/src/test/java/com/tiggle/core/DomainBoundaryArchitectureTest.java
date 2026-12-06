package com.tiggle.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DomainBoundaryArchitectureTest {

    // 1. 팀 공통 6개 도메인 목록
    private static final List<String> DOMAINS =
            List.of("auth", "organizer", "reservation", "payment", "coupon", "audit");

    private static JavaClasses importedClasses;

    @BeforeAll
    static void setUp() {
        // 2. 테스트 클래스를 제외한 메인 프로덕션 코드만 스캔
        importedClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.tiggle.core");
    }

    @Test
    @DisplayName("다른 도메인을 참조할 때는 오직 해당 도메인의 api 패키지만 참조할 수 있다")
    void domainsShouldOnlyAccessOtherDomainsThroughApiPackage() {
        for (String sourceDomain : DOMAINS) {
            for (String targetDomain : DOMAINS) {
                if (sourceDomain.equals(targetDomain)) {
                    continue;
                }

                // 3. sourceDomain 내부 클래스가 targetDomain의 api 외 패키지(..domain.., ..infrastructure.. 등)에 접근하는 것을 금지
                noClasses()
                        .that()
                        .resideInAPackage("..core." + sourceDomain + "..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAnyPackage(
                                "..core." + targetDomain + ".domain..",
                                "..core." + targetDomain + ".application..",
                                "..core." + targetDomain + ".infrastructure..",
                                "..core." + targetDomain + ".presentation..")
                        .because(sourceDomain + " 도메인은 " + targetDomain + " 도메인의 api 패키지만 참조할 수 있습니다.")
                        .check(importedClasses);
            }
        }
    }
}
