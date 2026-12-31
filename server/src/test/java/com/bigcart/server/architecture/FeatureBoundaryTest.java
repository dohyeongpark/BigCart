package com.bigcart.server.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

/**
 * 기능 패키지 경계. 다른 기능이 필요하면 그 기능의 서비스 인터페이스(또는 domain 규칙)만 부른다.
 * SQL 이 다른 기능의 테이블을 JOIN 하는 것은 Java 의존이 아니라서 여기서 보지 않는다.
 * {@code notification} 은 {@code order} 패키지를 보지 않는다. 주문 상태 문구는 맡기는 쪽이 고른다.
 */
@AnalyzeClasses(packages = "com.bigcart.server", importOptions = ImportOption.DoNotIncludeTests.class)
class FeatureBoundaryTest {

    private static final String ROOT = "com.bigcart.server";

    @ArchTest
    static final ArchRule 컨트롤러는_매퍼에_기대지_않는다 = noClasses()
            .that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAPackage("..mapper..")
            .because("컨트롤러는 서비스만 부른다");

    @ArchTest
    static final ArchRule 다른_기능의_매퍼에_기대지_않는다 = classes()
            .that().resideInAPackage(ROOT + "..")
            .should(notDependOnOtherFeatureTypes(FeatureBoundaryTest::isMapper, "mapper"))
            .because("다른 기능의 테이블은 그 기능의 서비스 인터페이스로만 다룬다");

    @ArchTest
    static final ArchRule 다른_기능의_구현_클래스에_기대지_않는다 = classes()
            .that().resideInAPackage(ROOT + "..")
            .should(notDependOnOtherFeatureTypes(FeatureBoundaryTest::isImpl, "구현 클래스"))
            .because("다른 기능은 인터페이스로만 부른다");

    @ArchTest
    static final ArchRule 알림은_주문_패키지에_기대지_않는다 = noClasses()
            .that().resideInAPackage("..notification..")
            .should().dependOnClassesThat().resideInAPackage("..order..")
            .because("알림은 주문 상태 이름을 모르고, 맡기는 쪽이 제목·본문·받는 사람을 고른다");

    private static ArchCondition<JavaClass> notDependOnOtherFeatureTypes(
            java.util.function.Predicate<JavaClass> targetMatch, String kind) {
        return new ArchCondition<>("다른 기능의 " + kind + " 에 의존하지 않는다") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                String from = featureOf(item);
                if (from == null) {
                    return;
                }
                for (Dependency dependency : item.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    if (!targetMatch.test(target)) {
                        continue;
                    }
                    String to = featureOf(target);
                    if (to != null && !from.equals(to)) {
                        events.add(SimpleConditionEvent.violated(item, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static boolean isMapper(JavaClass type) {
        String pkg = type.getPackageName();
        return pkg.startsWith(ROOT + ".") && (pkg.endsWith(".mapper") || pkg.contains(".mapper."));
    }

    private static boolean isImpl(JavaClass type) {
        return type.getPackageName().startsWith(ROOT + ".") && type.getSimpleName().endsWith("Impl");
    }

    /**
     * {@code com.bigcart.server.<기능>} 의 기능 이름. {@code review.report} 는 {@code review} 로 본다.
     * 루트({@code ServerApplication})와 패키지가 없는 경우는 null.
     */
    static String featureOf(JavaClass type) {
        String pkg = type.getPackageName();
        if (!pkg.startsWith(ROOT + ".")) {
            return null;
        }
        String rest = pkg.substring(ROOT.length() + 1);
        int dot = rest.indexOf('.');
        return dot < 0 ? rest : rest.substring(0, dot);
    }
}
