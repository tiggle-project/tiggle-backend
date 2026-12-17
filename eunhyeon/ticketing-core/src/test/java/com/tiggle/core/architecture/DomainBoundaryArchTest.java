package com.tiggle.core.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import java.util.List;

// 규칙: 도메인 밖의 클래스는 그 도메인의 api 패키지만 참조하고,
// api 패키지는 자기 도메인 내부를 드러내지 않으며, 도메인 사이에 순환 참조가 없다.
@AnalyzeClasses(packages = "com.tiggle.core", importOptions = ImportOption.DoNotIncludeTests.class)
class DomainBoundaryArchTest {

    private static final String BASE_PACKAGE = "com.tiggle.core";
    private static final List<String> DOMAINS =
            List.of("auth", "organizer", "reservation", "payment", "coupon", "audit");

    @ArchTest
    static final ArchRule outsideClassesUseOnlyDomainApi = CompositeArchRule.of(DOMAINS.stream()
            .map(domain -> noClasses()
                    .that()
                    .resideOutsideOfPackage(domainPackage(domain))
                    .should()
                    .dependOnClassesThat(internalOf(domain))
                    .because(domain + " 밖에서는 " + domain + ".api만 참조한다"))
            .toList());

    @ArchTest
    static final ArchRule apiDoesNotExposeDomainInternals = CompositeArchRule.of(DOMAINS.stream()
            .map(domain -> noClasses()
                    .that()
                    .resideInAPackage(apiPackage(domain))
                    .should()
                    .dependOnClassesThat(internalOf(domain))
                    .because(domain + ".api가 내부 클래스를 드러내면 다른 도메인이 내부에 묶인다"))
            .toList());

    @ArchTest
    static final ArchRule domainsAreFreeOfCycles =
            slices().matching(BASE_PACKAGE + ".(*)..").should().beFreeOfCycles();

    private static DescribedPredicate<JavaClass> internalOf(String domain) {
        return resideInAPackage(domainPackage(domain)).and(not(resideInAPackage(apiPackage(domain))));
    }

    private static String domainPackage(String domain) {
        return BASE_PACKAGE + "." + domain + "..";
    }

    private static String apiPackage(String domain) {
        return BASE_PACKAGE + "." + domain + ".api..";
    }
}
