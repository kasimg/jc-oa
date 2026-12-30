package com.jc.oa.system.auth.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewHolder;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.SupplierScopeSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.Resolved;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.service.SysadminRoleQuery;
import com.jc.oa.system.sysadmin.service.SysadminStore;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link RoleViewSource} 的实现: 会话主体 → 收窄链看到的角色视图。
 *
 * <p>解析口径与 {@code GET /api/sysadmin/me} 完全同源 (SysadminRoleQuery 的 effectiveRoleByUser +
 * resolved), 不另起一份角色算法 —— 同一件权限事实只允许有一个载体 (设计稿 §3)。</p>
 *
 * <p>scope 的读方 : {@code sys_role.data_scope} 列 1=全公司; 5=本人 → 按基线目录
 * 细分 mine/self。写方 dataScopeOf 不动 —— 此后改 data_scope 列, 行范围真的跟着变 (从装饰变
 * 事实)。admin 恒 all: 误改不能把自己关在门外 (SRC RoleResolver 戒律)。resolved.scope (目录
 * 展示口径, me 接口下发) 与本列无关, 维持常量目录。</p>
 *
 * <p>落位在 auth 域的 service 包而不是 common.permission: 分层门禁不允许 common 包直接依赖
 * {@code ..service..}, 链上只见 {@link RoleViewSource} 接口 (原聚合 contributor 集合注入同款套路, 聚合壳已随 B9b 退役)。</p>
 */
@Component
@RequiredArgsConstructor
public class RoleViewService implements RoleViewSource {

    /** 未登录 / 账号没挂角色 / 角色已删: 基线按 employee 判 (与 SysadminRoleQuery.baseOf 的回落一致);
     *  基线快照恒空 —— 匿名/系统线程无 @Masked 数据面可序列化, 且 employee 现无基线行 (V45 只录
     *  business/bdirector/admin/finance/pm/gm); 若将来 employee 落基线行, 有会话路径走的是
     *  fieldAclBase 现查, 本静态只服务「序列化回调里查不出主体」的兜底格 */
    private static final RoleView NO_ROLE = new RoleView(EMPTY, SystemConstants.BASE_EMPLOYEE, false, PermissionConstants.SCOPE_SELF, List.of(), EMPTY);

    private static final int DATA_SCOPE_ALL = 1;

    private final SysadminRoleQuery roleQuery;
    private final SysUserMapper userMapper;
    private final SupplierScopeSource supplierScopes;
    private final SysadminStore store;

    /**
     * 请求级记忆化: 序列化回调对同一请求数千次重放本方法, 解析一次后经
     * {@link RoleViewHolder} 复用 (AuthContextFilter finally 清, 线程池不串身份)。
     * FA4 定案「实时合并不缓存」是进程级禁缓存 —— 请求级下一请求自然失效, 不违反。
     */
    @Override
    @Transactional(readOnly = true)
    public RoleView current() {
        RoleView cached = RoleViewHolder.get();
        if (cached != null) {
            return cached;
        }
        RoleView view = toView(ActorUtils.idOrNull());
        RoleViewHolder.set(view);
        return view;
    }

    /** 会话主体 → resolved 视图; 解析不出来即 {@link #NO_ROLE} */
    @Transactional(readOnly = true)
    public RoleView toView(Long userId) {
        if (userId == null) {
            return NO_ROLE;
        }
        Long roleId = roleQuery.effectiveRoleByUser().get(userId);
        if (roleId == null) {
            // 无角色 ≠ 无供应商身份: s00xx 门户账号 BP3 起激活 ensureRole 必挂 supplier 角色,
            // 走到此分支 = 漏挂 (手工造号/流程中断), 写闸 bases/points 双不中必 AUTH-403
            // (2026-10-20 发起权刀实锤: oa-dev2 十二门户号唯一漏挂 s0005, 补挂即通);
            // sid 照解析 —— 静态 NO_ROLE 的 sid 恒 null 会让 self 白名单对门户失效;
            // 其余字段与静态 NO_ROLE 全同 (nickname 恒空 = mine 谓词原样不命中, 行为零变化;
            // 两层快照恒空 = 无角色身份无覆盖行可命中, 基线吃登记默认态)
            return new RoleView(EMPTY, SystemConstants.BASE_EMPLOYEE, false, PermissionConstants.SCOPE_SELF, List.of(),
                    EMPTY, supplierScopes.sidCodeOf(userId),
                    RoleView.fieldStatesOf(store.fieldAclBase(SystemConstants.BASE_EMPLOYEE)));
        }
        for (SysRoleEntity role : roleQuery.ordered()) {
            if (role.getId().equals(roleId)) {
                Resolved resolved = roleQuery.resolved(role);
                // 两层旁挂快照 (FA3 刀 2 基线 / FA4 覆盖, §2.2 旁挂生效态): 随身份装配,
                // 无进程级缓存, 编辑下一请求生效 (定案「实时合并不缓存」)
                Map<String, Masked.Mode> baselineStates =
                        RoleView.fieldStatesOf(store.fieldAclBase(resolved.base()));
                Map<String, Masked.Mode> overrideStates =
                        RoleView.fieldStatesOf(store.fieldAclOverride(resolved.code()));
                return new RoleView(resolved.code(), resolved.base(), resolved.money(),
                        scopeOf(role, resolved.base()), resolved.can(), nicknameOf(userId),
                        supplierScopes.sidCodeOf(userId), baselineStates, overrideStates,
                        roleQuery.effectiveReportDeptIds(role));
            }
        }
        return NO_ROLE;
    }

    /** data_scope 列 1=全公司; 其余 (5=本人) 按基线目录细分 mine/self; admin 恒 all */
    private static String scopeOf(SysRoleEntity role, String base) {
        if (SysadminConstants.ADMIN_ROLE.equals(role.getRoleKey())) {
            return PermissionConstants.SCOPE_ALL;
        }
        return Integer.valueOf(DATA_SCOPE_ALL).equals(role.getDataScope())
                ? PermissionConstants.SCOPE_ALL : SysadminConstants.baseOf(base).scope();
    }

    /** 显示名优先取会话主体 (免二次查库); 会话外 (系统线程) 兜底查 sys_user; 都没有 = 恒不命中 */
    private String nicknameOf(Long userId) {
        String fromSession = sessionNickname();
        if (!fromSession.isEmpty()) {
            return fromSession;
        }
        SysUserEntity user = userMapper.selectById(userId);
        return user == null || user.getNickname() == null ? EMPTY : user.getNickname();
    }

    private static String sessionNickname() {
        return ActorUtils.nicknameOrEmpty();
    }
}
