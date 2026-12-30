package com.jc.oa.arch;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 薪酬引擎隔离守卫 (薪酬项目模型计划 §2.3 四纪律的结构面, 2026-11-10 B 刀; C 刀接线 fast):
 * engine 包类只许依赖 SPI 载体 (Input/Result/CalcContext)、常量与 enums、support 纯函数件 ——
 * ① 禁 payroll.entity / payroll.mapper (R2 只读不写不触库, R3 事实纯投影经 Context, R4 参数随项目走
 * 不读企业设置实体); ② 禁 payroll.service 主流程类 (R1 列引擎互不依赖、不回调编排 —— CalcContext 是
 * SPI 载体放行, engine 包内部互依放行: 抽象基类 PayrollLeaveDeductEngine 是共享算式不是列依赖)。
 * 本仓 no- 形式 ArchUnit 有静默失效前科 (DomainBoundaryTest 头注), 照纪律用正向收集判空。
 * C 刀修订 (2026-11-10): B 刀实现与上述注释不符 —— 放行面没兑现, 对存量引擎全红 (support 纯函数件 /
 * 事实投影行 AttCalcRow / CalcContext.rule() 出参实体被误判违规), 只得游离在 fast 名单外; 本刀兑现
 * 注释放行例外并接线 check-java.sh 名单。原个税引擎 R2 例外已随 1b 刀个税改手填退役 (引擎删除,
 * 读本年此前单/级距表的需求一并消失)。例外只减不增: entity / 其余 mapper / service 主流程类新增依赖照禁。
 */
class PayrollEngineIsolationTest {

    private static final String ENGINE_PKG = "com.jc.oa.hros.payroll.service.engine";

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages(ENGINE_PKG);

    @Test
    void engines_depend_only_on_spi_constants_and_facts() {
        List<String> violations = new ArrayList<>();
        for (JavaClass clazz : classes) {
            if (!clazz.getPackageName().equals(ENGINE_PKG) && !clazz.getPackageName().startsWith(ENGINE_PKG + ".")) {
                continue;
            }
            for (Dependency dep : clazz.getDirectDependenciesFromSelf()) {
                JavaClass target = dep.getTargetClass();
                String pkg = target.getPackageName();
                String desc = clazz.getSimpleName() + " -> " + target.getName();
                if (pkg.startsWith("com.jc.oa.hros.payroll.entity.") || pkg.startsWith("com.jc.oa.hros.payroll.mapper.")
                        || pkg.equals("com.jc.oa.hros.payroll.entity") || pkg.equals("com.jc.oa.hros.payroll.mapper")) {
                    if (!allowedEntityOrMapper(target)) {
                        violations.add("触实体/映射器 (R2/R3/R4): " + desc);
                    }
                } else if (pkg.startsWith("com.jc.oa.hros.payroll.service")
                        && !pkg.startsWith(ENGINE_PKG)
                        && !pkg.startsWith("com.jc.oa.hros.payroll.service.support")
                        && !"CalcContext".equals(target.getSimpleName())) {
                    violations.add("碰主流程 (R1 引擎互不依赖/不回调编排; CalcContext 外全禁): " + desc);
                }
            }
        }
        assertThat(violations).as("薪酬引擎隔离违例 (计划 §2.3 四纪律):\n%s", String.join("\n", violations))
                .isEmpty();
    }

    /** 实体/映射器放行例外 (R3 投影出口形态, 例外只减不增): PayrollAttendanceRefMapper 及其嵌套
     *  (事实投影行 record, CalcContext.attOf 出参) / PayrollTaskRefMapper 及其嵌套 (D 刀 V234 任务量结
     *  事实投影行, CalcContext.taskOverQtyOf 出参, kind 9 引擎消费)。
     *  1c 刀 V250 起 PayrollAttRuleEntity 例外退役 (规则表已删, 扣额参数住项目 calc_config)。 */
    private static boolean allowedEntityOrMapper(JavaClass target) {
        String name = target.getName();
        return name.equals("com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper")
                || name.startsWith("com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper$")
                || name.equals("com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper")
                || name.startsWith("com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper$");
    }
}
