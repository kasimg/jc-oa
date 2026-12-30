package com.jc.oa.arch;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

/** ArchUnit 测试共享类扫描缓存: JUnit 默认 PER_METHOD 生命周期, 实例字段会每个 @Test 重扫全仓字节码. */
final class ArchFixtures {

    private ArchFixtures() {
    }

    private static final class Holder {
        static final JavaClasses MAIN = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.jc.oa");
        static final JavaClasses ALL = new ClassFileImporter().importPackages("com.jc.oa");
    }

    static JavaClasses mainClasses() {
        return Holder.MAIN;
    }

    static JavaClasses allClasses() {
        return Holder.ALL;
    }
}
