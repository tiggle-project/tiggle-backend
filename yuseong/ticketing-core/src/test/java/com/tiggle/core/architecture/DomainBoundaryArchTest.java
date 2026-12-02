package com.tiggle.core.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;

@AnalyzeClasses(packages = "com.tiggle.core", importOptions = ImportOption.DoNotIncludeTests.class)
class DomainBoundaryArchTest {

    private static final List<String> DOMAINS =
            List.of("auth", "organizer", "reservation", "payment", "coupon", "audit");

    @ArchTest
    void 도메인_간에는_상대_도메인의_api_패키지만_참조할_수_있다(JavaClasses classes) {
        for (String domain : DOMAINS) {
            ArchRule rule = noClasses()
                    .that()
                    .resideInAPackage("com.tiggle.core." + domain + "..")
                    .should()
                    .dependOnClassesThat(otherDomainNonApiPackage(domain));
            rule.check(classes);
        }
    }

    @ArchTest
    static final ArchRule 도메인_간_순환_참조를_금지한다 = slices().matching("com.tiggle.core.(*)..")
            .namingSlices("$1")
            .should()
            .beFreeOfCycles();

    @ArchTest
    static final ArchRule 공용_패키지는_특정_도메인에_의존하지_않는다 = noClasses()
            .that()
            .resideInAPackage("com.tiggle.core.common..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "com.tiggle.core.auth..",
                    "com.tiggle.core.organizer..",
                    "com.tiggle.core.reservation..",
                    "com.tiggle.core.payment..",
                    "com.tiggle.core.coupon..",
                    "com.tiggle.core.audit..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule 도메인_계층은_presentation과_infrastructure에_의존하지_않는다 = noClasses()
            .that()
            .resideInAPackage("com.tiggle.core.*.domain..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("com.tiggle.core.*.presentation..", "com.tiggle.core.*.infrastructure..")
            .allowEmptyShould(true);

    private static DescribedPredicate<JavaClass> otherDomainNonApiPackage(String currentDomain) {
        List<DescribedPredicate<JavaClass>> predicates = DOMAINS.stream()
                .filter(other -> !other.equals(currentDomain))
                .map(other -> JavaClass.Predicates.resideInAPackage("com.tiggle.core." + other + "..")
                        .and(DescribedPredicate.not(
                                JavaClass.Predicates.resideInAPackage("com.tiggle.core." + other + ".api.."))))
                .toList();
        return new DescribedPredicate<>("다른 도메인의 api 외 패키지") {
            @Override
            public boolean test(JavaClass javaClass) {
                return predicates.stream().anyMatch(predicate -> predicate.test(javaClass));
            }
        };
    }
}
