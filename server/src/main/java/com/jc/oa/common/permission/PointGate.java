package com.jc.oa.common.permission;

import com.jc.oa.common.base.OperatorHolder;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 功能点判定点 (FX6) —— 写闸 ({@code WriteGateInterceptor}) 与读侧动态闸
 * (next-code 目标域写点 / file/download 归属闸) 共用的「当前会话持有任一点」判定。
 *
 * <p>判据与写闸同一口径: 有效点集 = 树点 can ({@link RoleView#points}) ∪ 若依 perms
 * ({@link UserPointsSource}), 任一命中即过; admin 基线恒通 (SRC 戒律「管理员不受勾选影响」)。
 * 收敛成一件是防三处各写一份并集算法迟早判出两个结果。</p>
 */
@Component
public class PointGate {

    private final RoleViewSource roles;
    private final UserPointsSource points;

    public PointGate(RoleViewSource roles, UserPointsSource points) {
        this.roles = roles;
        this.points = points;
    }

    /** 当前会话基线 code (写闸 bases 判定消费) */
    public String base() {
        return roles.current().base();
    }

    /** 当前会话是否为供应商门户身份 (判据单源 RoleView.supplierSession) */
    public boolean supplierSession() {
        return roles.current().supplierSession();
    }

    /** 当前会话持有 required 中任一点即真; admin 基线恒真 */
    public boolean holds(String... required) {
        if (PermissionConstants.ADMIN.equals(base())) {
            return true;
        }
        Set<String> held = heldPoints();
        for (String point : required) {
            if (held.contains(point)) {
                return true;
            }
            if (point != null && point.startsWith("act:") && held.contains(point.substring(4))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 当前会话有效权限点集 (若依 perms 原样 ∪ RoleView.points 双向 act: 归一化)。
     * 不剥离 sys_role_menu 中目录行自带的 act: 前缀，确保权威载体 (sys_field_data) 撤点后不被粗粒度索引轨穿透写闸。
     */
    public Set<String> heldPoints() {
        Set<String> held = new HashSet<>(points.pointsOf(OperatorHolder.get()));
        RoleView role = roles.current();
        if (role != null) {
            addNormalized(held, role.points());
        }
        return held;
    }

    private static void addNormalized(Set<String> held, Collection<String> raw) {
        if (raw == null) {
            return;
        }
        for (String p : raw) {
            if (p == null || p.isEmpty()) {
                continue;
            }
            held.add(p);
            if (p.startsWith("act:")) {
                held.add(p.substring(4));
            } else if (!p.startsWith("menu:") && !p.startsWith("page:")) {
                held.add("act:" + p);
            }
        }
    }

    /** 返回候选点集中当前会话实际持有的子集; admin 基线返回全部候选点 (复用 act: 前缀归一化) */
    public Set<String> heldPoints(Collection<String> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Set.of();
        }
        if (PermissionConstants.ADMIN.equals(base())) {
            return Set.copyOf(candidates);
        }
        Set<String> held = heldPoints();
        held.retainAll(candidates);
        return held;
    }
}
