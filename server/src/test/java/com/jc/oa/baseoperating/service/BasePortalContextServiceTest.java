package com.jc.oa.baseoperating.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.service.BaseAccessScopeService.BaseAccessScope;
import com.jc.oa.baseoperating.service.BasePortalContextService.BasePortalContextView;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 基地门户上下文服务测试（ADR 0031）：
 * 验证 fail-closed 空集、单基地锁死、四类门户角色推导、总部兼管多基地切换与越权 baseId 拦截。
 */
@Tag("data-safety")
class BasePortalContextServiceTest {

    private final BaseAccessScopeService accessScope = mock(BaseAccessScopeService.class);
    private final BaseOperatingBaseRefMapper baseRefMapper = mock(BaseOperatingBaseRefMapper.class);
    private final RoleViewSource roles = mock(RoleViewSource.class);
    private final BasePortalContextService service = new BasePortalContextService(
            accessScope, baseRefMapper, roles);

    private static BaseRow base(long id, String code, String name, boolean enabled) {
        return new BaseRow(id, id * 10, code, name, 1, enabled);
    }

    private static RoleView roleOf(String roleKey, List<String> points) {
        return new RoleView(roleKey, roleKey, false, "mine", points, "测试用户");
    }

    @Test
    void returnsFailClosedEmptyContextWhenScopeIsEmpty() {
        when(accessScope.current()).thenReturn(BaseAccessScope.none());
        BasePortalContextView view = service.context(null);
        assertThat(view.scopeMode()).isEqualTo(BaseOperatingConstants.SCOPE_NONE);
        assertThat(view.canSwitchBase()).isFalse();
        assertThat(view.defaultBaseId()).isNull();
        assertThat(view.bases()).isEmpty();
        assertThat(view.portalRole()).isEqualTo(BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE);
        assertThat(view.zone()).isEqualTo(2);
    }

    @Test
    void locksSingleBaseEmployeeToOwnBase() {
        when(accessScope.current()).thenReturn(
                new BaseAccessScope(BaseOperatingConstants.SCOPE_DEFAULT, false, 1L, Set.of(1L)));
        when(baseRefMapper.allBases()).thenReturn(List.of(
                base(1L, "BJ", "北京基地", true),
                base(2L, "SH", "上海基地", true)));
        when(roles.current()).thenReturn(roleOf("employee", List.of(BaseOperatingConstants.POINT_VIEW)));

        BasePortalContextView view = service.context(null);
        assertThat(view.canSwitchBase()).isFalse();
        assertThat(view.defaultBaseId()).isEqualTo(1L);
        assertThat(view.bases()).hasSize(1);
        assertThat(view.bases().get(0).baseName()).isEqualTo("北京基地");
        assertThat(view.portalRole()).isEqualTo(BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE);
        assertThat(view.zone()).isEqualTo(2);
    }

    @Test
    void derivesTaskLeaderAndBaseManagerRolesFromPermissions() {
        when(accessScope.current()).thenReturn(
                new BaseAccessScope(BaseOperatingConstants.SCOPE_DEFAULT, false, 1L, Set.of(1L)));
        when(baseRefMapper.allBases()).thenReturn(List.of(base(1L, "BJ", "北京基地", true)));

        when(roles.current()).thenReturn(roleOf("staff", List.of(BaseOperatingConstants.POINT_TASK)));
        assertThat(service.context(null).portalRole()).isEqualTo(BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER);

        when(roles.current()).thenReturn(roleOf("mgr", List.of(BaseOperatingConstants.POINT_PAYROLL)));
        assertThat(service.context(null).portalRole()).isEqualTo(BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER);
    }

    @Test
    void allowsMultiBaseSwitchForHqScopeAndExcludesDisabledBases() {
        when(accessScope.current()).thenReturn(
                new BaseAccessScope(BaseOperatingConstants.SCOPE_SPECIFIED, false, 1L, Set.of(1L, 2L, 3L)));
        when(baseRefMapper.allBases()).thenReturn(List.of(
                base(1L, "BJ", "北京基地", true),
                base(2L, "SH", "上海基地", true),
                base(3L, "GZ", "停用基地", false)));
        when(roles.current()).thenReturn(roleOf("hq", List.of(BaseOperatingConstants.POINT_VIEW)));

        BasePortalContextView view = service.context(2L);
        verify(accessScope).requireBaseAccess(2L);
        assertThat(view.canSwitchBase()).isTrue();
        assertThat(view.defaultBaseId()).isEqualTo(2L);
        assertThat(view.bases()).hasSize(2);
        assertThat(view.portalRole()).isEqualTo(BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI);
    }

    @Test
    void rejectsForgedBaseIdViaAccessScopeGuard() {
        doThrow(new IllegalArgumentException("无权访问目标基地"))
                .when(accessScope).requireBaseAccess(999L);

        assertThatThrownBy(() -> service.context(999L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("无权访问目标基地");
    }
}
