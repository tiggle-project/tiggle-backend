package com.tiggle.ticketing_core.architechture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import org.junit.jupiter.api.Test;

class DomainBoundaryArchTest {

    private static final String BASE_PACKAGE =
        "com.tiggle.ticketing_core";

    @Test
    void 도메인_내부_클래스는_같은_도메인에서만_참조한다() {
        JavaClasses importedClasses = new ClassFileImporter()
            .withImportOption(
                ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(BASE_PACKAGE);

        List<String> domains = List.of(
            "auth",
            "organizer",
            "reservation",
            "payment",
            "coupon",
            "audit"
        );

        for (String domain : domains) {
            String domainPackage = BASE_PACKAGE + "." + domain;

            classes()
                .that().resideInAPackage(domainPackage + "..")
                .and().resideOutsideOfPackage(
                    domainPackage + ".api..")
                .should().onlyHaveDependentClassesThat()
                .resideInAPackage(domainPackage + "..")
                .because("도메인 외부에는 api 패키지만 공개한다")
                .check(importedClasses);
        }
    }
}
