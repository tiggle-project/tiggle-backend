package com.tiggle.core.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;

@AnalyzeClasses(packages = "com.tiggle.core", importOptions = ImportOption.DoNotIncludeTests.class)
class DomainBoundaryArchTest {

    private static final String BASE_PACKAGE = "com.tiggle.core.";
    private static final List<String> DOMAINS =
            List.of("auth", "organizer", "reservation", "payment", "coupon", "audit");

    @ArchTest
    void domainsCanOnlyAccessOtherDomainsThroughApi(JavaClasses classes) {
        for (String domain : DOMAINS) {
            String[] otherDomainPackages = DOMAINS.stream()
                    .filter(other -> !other.equals(domain))
                    .map(other -> BASE_PACKAGE + other + "..")
                    .toArray(String[]::new);
            String[] otherApiPackages = DOMAINS.stream()
                    .filter(other -> !other.equals(domain))
                    .map(other -> BASE_PACKAGE + other + ".api..")
                    .toArray(String[]::new);

            noClasses().that().resideInAPackage(BASE_PACKAGE + domain + "..")
                    .should().dependOnClassesThat(resideInAnyPackage(otherDomainPackages)
                            .and(not(resideInAnyPackage(otherApiPackages))))
                    .because("other domains expose their contracts through api packages")
                    .check(classes);
        }
    }

    @ArchTest
    static final ArchRule domainsMustBeFreeOfCycles =
            slices().matching(BASE_PACKAGE + "(*)..").should().beFreeOfCycles();
}
