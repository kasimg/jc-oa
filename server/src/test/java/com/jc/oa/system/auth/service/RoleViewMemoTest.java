package com.jc.oa.system.auth.service;

import com.jc.oa.common.base.OperatorHolder;
import com.jc.oa.common.permission.RoleViewHolder;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.SupplierScopeSource;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.Resolved;
import com.jc.oa.system.sysadmin.service.SysadminRoleQuery;
import com.jc.oa.system.sysadmin.service.SysadminStore;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BP1 RoleView 请求级记忆化语义直测: 同请求两次 {@code current()} 同实例且解析链只走一趟;
 * holder clear 后重新装配 (FA4「实时合并不缓存」是进程级禁缓存, 请求级下一请求自然失效 ——
 * clear 即换请求)。既有 FieldAclOverrideTest/MaskParityTest 以 {@code current::get} lambda 桩,
 * 不经过本 service, 不受影响。
 */
class RoleViewMemoTest {

    /** 解析链趟数计数 (effectiveRoleByUser = toView 第一站) */
    private final AtomicInteger passes = new AtomicInteger();

    private final RoleViewService service = new RoleViewService(stubRoleQuery(), null, sidNull(), stubStore());

    @BeforeEach
    void login() {
        // 入口防御清 (与 AuthContextFilter 同口径): 套件里其它测试可能在本线程残留记忆化视图
        RoleViewHolder.clear();
        OperatorHolder.set(1L);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new LoginPrincipal(1L, "admin", "测试员", false), null));
    }

    @AfterEach
    void logout() {
        // 与 AuthContextFilter finally 同口径, 不让记忆化视图/主体泄漏进别的测试线程状态
        RoleViewHolder.clear();
        OperatorHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("同请求两次 current() 同实例, 解析链只走一趟")
    void sameRequestMemoizes() {
        RoleView first = service.current();
        assertThat(service.current()).isSameAs(first);
        assertThat(passes.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("holder clear 后重新装配 (下一请求语义)")
    void clearRearms() {
        RoleView first = service.current();
        RoleViewHolder.clear();
        RoleView second = service.current();
        assertThat(second).isNotSameAs(first);
        assertThat(passes.get()).isEqualTo(2);
    }

    /** 只桩 toView 走的三站, 依赖全 null (会话 nickname 非空, userMapper 不触) */
    private SysadminRoleQuery stubRoleQuery() {
        SysRoleEntity role = new SysRoleEntity();
        role.setId(2L);
        role.setRoleKey("pm");
        role.setDataScope(1);
        return new SysadminRoleQuery(null, null, null, null) {
            @Override
            public Long effectiveRoleIdOf(Long userId) {
                passes.incrementAndGet();
                return Long.valueOf(1L).equals(userId) ? 2L : null;
            }

            @Override
            public SysRoleEntity roleById(Long roleId) {
                return Long.valueOf(2L).equals(roleId) ? role : null;
            }

            @Override
            public Map<Long, Long> effectiveRoleByUser() {
                throw new AssertionError("toView 不应全表扫描 sys_user_role");
            }

            @Override
            public List<SysRoleEntity> ordered() {
                throw new AssertionError("toView 不应全表扫描 sys_role");
            }

            @Override
            public Resolved resolved(SysRoleEntity r) {
                return new Resolved("pm", "pm", "项目经理", false, "all",
                        List.of(), List.of(), null, true, true);
            }

            @Override
            public List<String> effectiveReportDeptIds(SysRoleEntity r) {
                return List.of();
            }
        };
    }

    private static SupplierScopeSource sidNull() {
        return userId -> null;
    }

    private SysadminStore stubStore() {
        return new SysadminStore(null, null, null, null) {
            @Override
            public String fieldAclBase(String base) {
                return null;
            }

            @Override
            public String fieldAclOverride(String roleKey) {
                return null;
            }
        };
    }
}
