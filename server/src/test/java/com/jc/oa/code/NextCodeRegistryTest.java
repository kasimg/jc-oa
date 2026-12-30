package com.jc.oa.code;

import com.jc.oa.common.code.NextCodeContributor;
import com.jc.oa.common.code.NextCodeService;
import com.jc.oa.common.code.NextCodeView;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.UserPointsSource;
import com.jc.oa.common.web.BizException;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 发号聚合器装配纪律 (OPT-B2) —— 不启 Spring，直接 new 服务验注册表。
 * 形状照 PermissionPolicy 的 fail-fast：契约错误在启动期炸，不留到运行期默默给错号。
 */
class NextCodeRegistryTest {

    /** 恒真闸 (注册表纪律与点闸正交, 点闸行为见 WriteGateIntegrationTest FX6 格) */
    private static final PointGate ALLOW_ALL = new PointGate(
            () -> new RoleView("admin", "admin", true, "all", List.of(), "管"),
            noPoints());

    /** 点集桩: 单测只关心树点 can, 若依 perms 与通知受众恒空 */
    private static UserPointsSource noPoints() {
        return new UserPointsSource() {
            @Override
            public List<String> pointsOf(Long userId) {
                return List.of();
            }

            @Override
            public List<Long> holdersOf(String point) {
                return List.of();
            }
        };
    }

    private static NextCodeContributor contributorOf(List<String> domains, String code) {
        return new NextCodeContributor() {
            @Override
            public List<String> domains() {
                return domains;
            }

            @Override
            public String point(String domain) {
                return domain + ".point";
            }

            @Override
            public String next(String domain, String period) {
                return code;
            }
        };
    }

    @Test
    void routesDomainToItsContributor() {
        NextCodeService service = new NextCodeService(
                List.of(contributorOf(List.of("alpha"), "A-001"), contributorOf(List.of("beta"), "B-001")),
                ALLOW_ALL);
        assertThat(service.nextCode("alpha", "").code()).isEqualTo("A-001");
        assertThat(service.nextCode("beta", " ").code()).isEqualTo("B-001");
        assertThat(service.nextCode(" beta ", "")).isEqualTo(new NextCodeView("beta", "B-001"));
    }

    @Test
    void unknownDomainFailsAsValidation() {
        NextCodeService service = new NextCodeService(
                List.of(contributorOf(List.of("alpha"), "A-001")), ALLOW_ALL);
        assertThatThrownBy(() -> service.nextCode("ghost", ""))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("未知发号域: ghost");
        assertThatThrownBy(() -> service.nextCode(null, ""))
                .isInstanceOf(BizException.class);
    }

    @Test
    void domainWithoutTargetPointDenied() {
        // FX6: 预览挂目标域写点 —— 闸不放行即 AUTH-403, 不出号
        RoleView pm = new RoleView("pm", "pm", false, "all", List.of("other.point"), "pm操作员");
        PointGate deny = new PointGate(() -> pm, noPoints());
        NextCodeService service = new NextCodeService(
                List.of(contributorOf(List.of("alpha"), "A-001")), deny);
        assertThatThrownBy(() -> service.nextCode("alpha", ""))
                .isInstanceOfSatisfying(BizException.class,
                        e -> assertThat(e.getErrorCode().code()).isEqualTo("AUTH-403"));
        // 目标域点命中即放行 (树点 can 形态)
        PointGate grant = new PointGate(
                () -> new RoleView("pm", "pm", false, "all", List.of("alpha.point"), "pm操作员"),
                noPoints());
        assertThat(new NextCodeService(List.of(contributorOf(List.of("alpha"), "A-001")), grant)
                .nextCode("alpha", "").code()).isEqualTo("A-001");
    }

    @Test
    void duplicateDomainRegistrationFailsFast() {
        assertThatThrownBy(() -> new NextCodeService(
                List.of(contributorOf(List.of("alpha"), "A-001"), contributorOf(List.of("alpha"), "X-001")),
                ALLOW_ALL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("发号域重复登记: alpha");
    }
}
