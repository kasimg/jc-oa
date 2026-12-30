package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.permission.PermissionConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.system.auth.SysManageErrorCode;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysRoleMenuEntity;
import com.jc.oa.system.mapper.SysRoleMapper;
import com.jc.oa.system.mapper.SysRoleMenuMapper;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.RoleRow;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.RoleDelete;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.RolePoints;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.RoleToggle;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.RoleUpsert;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.common.base.OaTexts;

/**
 * 角色写动作 (契约 §2 role-create / update / toggle / delete / points)。
 *
 * <p>点集权威在 sys_field_data 载体 (抓包原序直出); sys_role_menu 退化为「只增不减」的粗粒度
 * 授权索引 —— 保存点集时只追加缺失关联, 不删旧行, 让 {@code @perm.has('system:x')} 这类
 * V4 若依权限点也能随授权扩张, 而面板取消勾选的语义由载体保证 (§2 末)。</p>
 */
@Service
@RequiredArgsConstructor
public class SysadminRoleService {

    /** 前端 SysRoleModal 角色编码规则 */
    private static final Pattern CODE = Pattern.compile(SystemConstants.RE_ROLE_CODE);

    /** 自动发号形态 (role_+数字) 识别 */
    private static final Pattern AUTO_CODE = Pattern.compile(SystemConstants.RE_ROLE_AUTO);

    private final SysRoleMapper sysRoleMapper;
    private final SysRoleMenuMapper sysRoleMenuMapper;
    private final SysadminRoleQuery roleQuery;
    private final SysadminRoleValidator roleValidator;
    private final SysadminPermCatalog catalog;
    private final SysadminStore store;

    /** 建自定义角色 (is_preset=false; 点集另由 role-points 保存) */
    @Transactional
    public RoleRow create(RoleUpsert req) {
        // R2: 标识服务端现算为权威, 前端灰显仅预览; 缺省现算 / 旧调用显式传码两轨并存 (创建后锁死不变)
        String code = OaTexts.firstNonBlank(req.code(), nextAutoCode());
        if (!CODE.matcher(code).matches()) {
            throw SysadminErrorCode.ROLE_CODE_FORMAT.of();
        }
        if (findByKey(code) != null) {
            throw SysManageErrorCode.ROLE_CODE_EXISTS.of();
        }
        requireNameFree(OaTexts.trim(req.name()));
        Long parentId = resolveParent(req.parent(), code, true);
        SysRoleEntity role = new SysRoleEntity();
        role.setRoleKey(code);
        role.setName(OaTexts.trim(req.name()));
        role.setRemark(OaTexts.blankToNull(req.desc()));
        role.setParentId(parentId);
        role.setDataScope(dataScopeOf(req.base()));
        role.setIsPreset(false);
        role.setStatus(0);
        role.setOrderNum(nextOrderNum());
        // 查重与落库间的并发窗口撞 uk_sys_role_key (partial) 折 SYS-0053 人话 (FX4)
        DupKeyGuard.guard(() -> sysRoleMapper.insert(role), SysManageErrorCode.DUP_UKS);
        store.saveRoleCarrier(role.getId(), req.base(), List.of(), List.of());
        return rowOf(role.getRoleKey());
    }

    /** 改角色: 预置角色只改名称/描述 (code 与 base 输入框在前端 disabled) */
    @Transactional
    public RoleRow update(RoleUpsert req) {
        SysRoleEntity role = roleQuery.requireByKey(req.code());
        boolean preset = Boolean.TRUE.equals(role.getIsPreset());
        boolean changed = false;
        String name = OaTexts.trim(req.name());
        if (!Objects.equals(role.getName(), name)) {
            // E2 ①: 与 create 对称的名称查重 (改名同样占 SYS-0011; 同码自比不撞, 故只在改名时查)
            requireNameFree(name);
            role.setName(name);
            changed = true;
        }
        String desc = OaTexts.blankToNull(req.desc());
        if (!Objects.equals(OaTexts.text(role.getRemark()), OaTexts.text(desc))) {
            role.setRemark(desc);
            changed = true;
        }
        if (!preset) {
            Long parentId = resolveParent(req.parent(), req.code(), false);
            String base = OaTexts.firstNonBlank(req.base(), roleQuery.baseOf(role));
            if (!Objects.equals(role.getParentId(), parentId)) {
                role.setParentId(parentId);
                changed = true;
            }
            if (!roleQuery.baseOf(role).equals(base)) {
                store.saveRoleCarrier(role.getId(), base, roleQuery.ownPoints(role),
                        roleQuery.ownReportDeptIds(role));
            }
            role.setDataScope(dataScopeOf(base));
        }
        if (changed) {
            // MP NOT_NULL 策略跳过实体 null 字段: 清空描述/解除父角色要显式 SET NULL
            sysRoleMapper.update(role, Wrappers.<SysRoleEntity>lambdaUpdate()
                    .eq(SysRoleEntity::getId, role.getId())
                    .set(role.getRemark() == null, SysRoleEntity::getRemark, null)
                    .set(role.getParentId() == null, SysRoleEntity::getParentId, null));
        }
        return rowOf(req.code());
    }

    /** 名称全局唯一查重 (create/update 共用; @TableLogic 使逻辑删行不占位); 并发窗口由
     *  partial 唯一索引 uk_sys_role_name 兜底, 撞码经 DupKeyGuard 折 SYS-0011 */
    private void requireNameFree(String name) {
        if (sysRoleMapper.selectCount(
                Wrappers.<SysRoleEntity>lambdaQuery().eq(SysRoleEntity::getName, name)) > 0) {
            throw SysManageErrorCode.ROLE_NAME_EXISTS.of();
        }
    }

    /** 启停: 停用角色在下拉/继承目录里消失 (读侧 enabled 驱动) */
    @Transactional
    public RoleRow toggle(RoleToggle req) {
        SysRoleEntity role = roleQuery.requireByKey(req.code());
        boolean current = SysadminRoleQuery.isEnabled(role);
        boolean target = req.enabled() == null ? !current : req.enabled();
        if (target != current) {
            role.setStatus(target ? 0 : 1);
            sysRoleMapper.updateById(role);
        }
        return rowOf(req.code());
    }

    /** 逻辑删: 预置禁删 (SYS-0012)、已挂账号禁删 (SYS-0013); 二次删 → SYS-0107 */
    @Transactional
    public void delete(RoleDelete req) {
        SysRoleEntity role = roleQuery.requireByKey(req.code());
        if (Boolean.TRUE.equals(role.getIsPreset())) {
            throw SysManageErrorCode.PRESET_ROLE_UNDELETABLE.of();
        }
        Integer users = roleQuery.userCountByRole().get(role.getId());
        if (users != null && users > 0) {
            throw SysManageErrorCode.ROLE_IN_USE.of();
        }
        sysRoleMapper.deleteById(role.getId());
    }

    /** 存权限点: 树序自选点集写载体 (幂等, 集合语义) */
    @Transactional
    public RoleRow points(RolePoints req) {
        SysRoleEntity role = roleQuery.requireByKey(req.code());
        List<String> points = req.points() == null ? List.of() : req.points();
        Set<String> known = catalog.keys();
        // 收集全部未知键一次抛 (权限目录根治 2026-10-22): 逐键即抛只报「有错」, 补欠后排查要对得出缺哪几键
        List<String> unknown = new ArrayList<>();
        for (String point : points) {
            if (!known.contains(point) && !unknown.contains(point)) {
                unknown.add(point);
            }
        }
        if (!unknown.isEmpty()) {
            throw SysadminErrorCode.POINT_UNKNOWN.of(String.join(SysadminConstants.SEP_DUNHAO, unknown));
        }
        List<String> before = store.roleCarrier(role.getId()).points();
        List<String> nextReportDeptIds = req.reportDeptIds() == null
                ? roleQuery.ownReportDeptIds(role)
                : roleValidator.reportDeptIds(req.reportDeptIds());
        store.saveRoleCarrier(role.getId(), roleQuery.baseOf(role), points, nextReportDeptIds);
        grantIndex(role.getId(), points);
        logPointsDiff(role, before, points);
        return rowOf(req.code());
    }

    /**
     * 甲闸刀留痕 (2026-11-01): 点集 ±diff 落 sys_oper_log 授权面 (business_type 4), 行自含
     * 角色名与 code —— 谁改了哪个角色、加减了什么点, 不点开载体即一目了然。集合语义无变化
     * (幂等重放) 不留行; 未知键校验在前, 失败写库前整体拒绝亦无行 (留痕行与保存同事务)。
     */
    private void logPointsDiff(SysRoleEntity role, List<String> before, List<String> after) {
        List<String> added = after.stream().filter(p -> !before.contains(p)).distinct().toList();
        List<String> removed = before.stream().filter(p -> !after.contains(p)).toList();
        if (added.isEmpty() && removed.isEmpty()) {
            return;
        }
        String field = String.format(SysadminConstants.FMT_POINTS_FIELD,
                role.getName(), role.getRoleKey());
        String from = removed.isEmpty() ? EMPTY : String.format(
                SysadminConstants.FMT_POINTS_DIFF_REMOVED, String.join(SysadminConstants.SEP_DUNHAO, removed));
        String to = added.isEmpty() ? EMPTY : String.format(
                SysadminConstants.FMT_POINTS_DIFF_ADDED, String.join(SysadminConstants.SEP_DUNHAO, added));
        store.appendOperLog(SysadminConstants.ROLE_POINTS_URL, 4, SysadminFormat.operParam(field, from, to));
    }

    /** 只追加授权索引 (append-only); page/act 点也入库, 便于后续按功能点做服务端闸口 */
    private void grantIndex(Long roleId, List<String> points) {
        if (points.isEmpty()) {
            return;
        }
        Set<Long> linked = new HashSet<>();
        for (SysRoleMenuEntity row : sysRoleMenuMapper.selectList(
                Wrappers.<SysRoleMenuEntity>lambdaQuery().eq(SysRoleMenuEntity::getRoleId, roleId))) {
            linked.add(row.getMenuId());
        }
        for (var menu : catalog.dirRows()) {
            if (points.contains(menu.getPerms()) && !linked.contains(menu.getId())) {
                SysRoleMenuEntity grant = new SysRoleMenuEntity();
                grant.setRoleId(roleId);
                grant.setMenuId(menu.getId());
                sysRoleMenuMapper.insert(grant);
            }
        }
    }

    /** BR-SYS-8 单级继承: 父必须是预置角色 (前端只列预置, 服务端为权威)、父自身无父、不得自指 */
    private Long resolveParent(String parentKey, String selfCode, boolean creating) {
        if (!OaTexts.hasText(parentKey)) {
            return null;
        }
        SysRoleEntity parent = findByKey(parentKey);
        if (parent == null || !Boolean.TRUE.equals(parent.getIsPreset())
                || parent.getParentId() != null) {
            throw SysManageErrorCode.INVALID_PARENT_ROLE.of();
        }
        if (!creating && parentKey.equals(selfCode)) {
            throw SysManageErrorCode.INVALID_PARENT_ROLE.of();
        }
        return parent.getId();
    }

    private SysRoleEntity findByKey(String code) {
        return sysRoleMapper.selectOne(Wrappers.<SysRoleEntity>lambdaQuery().eq(SysRoleEntity::getRoleKey, code));
    }

    /** R2 自动发号: role_+类内最小未占用号 —— 扫全表 role_key (预置+自定义一视同仁占号), 逻辑删行不占位可补; 并发同取撞 uk 由 DupKeyGuard 折 SYS-0053 */
    private String nextAutoCode() {
        Set<Long> used = new HashSet<>();
        for (SysRoleEntity role : sysRoleMapper.selectList(
                Wrappers.<SysRoleEntity>lambdaQuery().select(SysRoleEntity::getRoleKey))) {
            Matcher m = AUTO_CODE.matcher(OaTexts.text(role.getRoleKey()));
            if (m.matches()) {
                used.add(Long.parseLong(m.group(1)));
            }
        }
        long n = 1;
        while (used.contains(n)) {
            n++;
        }
        return String.format(SystemConstants.ROLE_AUTO_FORMAT, n);
    }

    private int nextOrderNum() {
        return roleQuery.ordered().stream().map(SysRoleEntity::getOrderNum).filter(Objects::nonNull)
                .max(Integer::compareTo).orElse(0) + 10;
    }

    /** sys_role.data_scope 是若依枚举 (1 全公司 / 5 本人); 基线 mine/self 均落 5 */
    private static int dataScopeOf(String base) {
        return PermissionConstants.SCOPE_ALL.equals(SysadminConstants.baseOf(base).scope()) ? 1 : 5;
    }

    private RoleRow rowOf(String code) {
        return roleQuery.roleRows().stream().filter(row -> code.equals(row.code()))
                .findFirst().orElseThrow(() -> SysadminErrorCode.ROLE_NOT_FOUND.of());
    }
}
