package com.tiggle.core.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.springframework.web.bind.annotation.RestController;

@AnalyzeClasses(packages = "com.tiggle.core", importOptions = ImportOption.DoNotIncludeTests.class)
class DomainBoundaryArchTest {

    private static final List<String> DOMAINS =
            List.of("auth", "organizer", "reservation", "payment", "coupon", "audit");

    @ArchTest
    @DisplayName("도메인 간에는 상대 도메인의 api 패키지만 참조할 수 있다")
    void domainsDependOnlyOnOtherDomainsApiPackage(JavaClasses classes) {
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
    @DisplayName("도메인 간 순환 참조를 금지한다")
    void domainsAreFreeOfCycles(JavaClasses classes) {
        slices().matching("com.tiggle.core.(*)..")
                .namingSlices("$1")
                .should()
                .beFreeOfCycles()
                .check(classes);
    }

    @ArchTest
    @DisplayName("공용 패키지는 특정 도메인에 의존하지 않는다")
    void commonPackageDoesNotDependOnAnyDomain(JavaClasses classes) {
        noClasses()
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
                .check(classes);
    }

    @ArchTest
    @DisplayName("도메인 계층은 application, presentation, infrastructure에 의존하지 않는다")
    void domainLayerDoesNotDependOnApplicationPresentationOrInfrastructure(JavaClasses classes) {
        noClasses()
                .that()
                .resideInAPackage("com.tiggle.core.*.domain..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "com.tiggle.core.*.application..",
                        "com.tiggle.core.*.presentation..",
                        "com.tiggle.core.*.infrastructure..")
                .check(classes);
    }

    @ArchTest
    @DisplayName("application 계층은 infrastructure 계층에 의존하지 않는다")
    void applicationLayerDoesNotDependOnInfrastructureLayer(JavaClasses classes) {
        noClasses()
                .that()
                .resideInAPackage("com.tiggle.core.*.application..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("com.tiggle.core.*.infrastructure..")
                .check(classes);
    }

    @ArchTest
    @DisplayName("application 계층은 presentation 계층에 의존하지 않는다")
    void applicationLayerDoesNotDependOnPresentationLayer(JavaClasses classes) {
        noClasses()
                .that()
                .resideInAPackage("com.tiggle.core.*.application..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("com.tiggle.core.*.presentation..")
                .check(classes);
    }

    @ArchTest
    @DisplayName("application 계층은 HTTP 웹 프레임워크 타입에 의존하지 않는다")
    void applicationLayerDoesNotDependOnHttpWebTypes(JavaClasses classes) {
        noClasses()
                .that()
                .resideInAPackage("com.tiggle.core.*.application..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("org.springframework.http..", "org.springframework.web..", "jakarta.servlet..")
                .check(classes);
    }

    @ArchTest
    @DisplayName("api 계층은 도메인 내부 계층에 의존하지 않는다")
    void apiLayerDoesNotDependOnInternalLayers(JavaClasses classes) {
        noClasses()
                .that()
                .resideInAPackage("com.tiggle.core.*.api..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "com.tiggle.core.*.domain..",
                        "com.tiggle.core.*.application..",
                        "com.tiggle.core.*.presentation..",
                        "com.tiggle.core.*.infrastructure..")
                .check(classes);
    }

    @ArchTest
    @DisplayName("infrastructure 계층은 presentation 계층에 의존하지 않는다")
    void infrastructureLayerDoesNotDependOnPresentationLayer(JavaClasses classes) {
        noClasses()
                .that()
                .resideInAPackage("com.tiggle.core.*.infrastructure..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("com.tiggle.core.*.presentation..")
                .check(classes);
    }

    @ArchTest
    @DisplayName("presentation 계층은 infrastructure 계층에 의존하지 않는다")
    void presentationLayerDoesNotDependOnInfrastructureLayer(JavaClasses classes) {
        noClasses()
                .that()
                .resideInAPackage("com.tiggle.core.*.presentation..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("com.tiggle.core.*.infrastructure..")
                .check(classes);
    }

    @ArchTest
    @DisplayName("도메인 내부 계층 간 순환 참조를 금지한다")
    void domainInternalLayersAreFreeOfCycles(JavaClasses classes) {
        for (String domain : DOMAINS) {
            String domainPrefix = "com.tiggle.core." + domain + ".";
            boolean hasClasses = classes.stream()
                    .anyMatch(javaClass -> javaClass.getPackageName().startsWith(domainPrefix));
            if (hasClasses) {
                slices().matching("com.tiggle.core." + domain + ".(*)..")
                        .namingSlices("$1")
                        .should()
                        .beFreeOfCycles()
                        .check(classes);
            }
        }
    }

    @ArchTest
    @DisplayName("presentation 계층은 JPA 엔티티에 직접 의존하지 않는다")
    void presentationLayerDoesNotDependOnJpaEntities(JavaClasses classes) {
        noClasses()
                .that()
                .resideInAPackage("com.tiggle.core.*.presentation..")
                .should()
                .dependOnClassesThat()
                .areAnnotatedWith(Entity.class)
                .check(classes);
    }

    @ArchTest
    @DisplayName("컨트롤러는 Swagger 문서 인터페이스를 구현해야 한다")
    void restControllersImplementDocsInterface(JavaClasses classes) {
        classes()
                .that()
                .areAnnotatedWith(RestController.class)
                .should(implementDocsInterface())
                .check(classes);
    }

    @ArchTest
    @DisplayName("컨트롤러는 Swagger 어노테이션을 직접 참조하지 않는다")
    void restControllersDoNotDependDirectlyOnSwaggerAnnotations(JavaClasses classes) {
        noClasses()
                .that()
                .areAnnotatedWith(RestController.class)
                .should()
                .dependOnClassesThat()
                .resideInAPackage("io.swagger.v3.oas.annotations..")
                .check(classes);
    }

    private static ArchCondition<JavaClass> implementDocsInterface() {
        return new ArchCondition<>("이름이 Docs로 끝나는 인터페이스를 구현한다") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                boolean implemented = item.getAllRawInterfaces().stream()
                        .anyMatch(iface -> iface.getSimpleName().endsWith("Docs"));
                String message = item.getName() + " 클래스는 *Docs 인터페이스를 구현해야 합니다.";
                events.add(new SimpleConditionEvent(item, implemented, message));
            }
        };
    }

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
