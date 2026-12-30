package com.jc.oa.system.sysadmin.service;

import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.FieldAclView;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.FieldEntry;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.FieldStateRow;
import com.jc.oa.system.sysadmin.dto.SysadminRequest.FieldAclSave;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.common.base.OaConstants.EMPTY;

/**
 * 字段 ACL 覆盖行读写 (FA4, 设计稿 field-acl-registry §3.3)。
 *
 * <p>读 = 某角色的覆盖行原文 + 全登记字段生效态与来源层标记 (判定走 {@link PermissionPolicy#resolveTraced},
 * 与序列化链单源同判); 写 = 整角色覆盖行保存, 未登记字段/非法态值拒写 (登记制闭环:
 * 登记簿之外不可配)。基线行无写侧 (只由 seed/migration 维护, §2.3)。</p>
 */
@Service
@RequiredArgsConstructor
public class SysadminFieldAclService {

    private final SysadminRoleQuery roleQuery;
    private final SysadminStore store;
    private final PermissionPolicy policy;

    /** 读: 覆盖行原文 + 登记字段生效态/来源层 (供 FA5 界面直吃)。override 段按键序稳定出
     *  (旁挂快照 Map.copyOf 不保序, 直接迭代会抖) */
    @Transactional(readOnly = true)
    public FieldAclView view(String code) {
        SysRoleEntity role = roleQuery.requireByKey(code);
        String base = roleQuery.baseOf(role);
        RoleView target = targetView(role, base);
        List<FieldEntry> override = new ArrayList<>();
        target.overrideStates().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> override.add(new FieldEntry(e.getKey(), e.getValue().name())));
        return new FieldAclView(role.getRoleKey(), base, SysadminConstants.baseOf(base).money(),
                override, effectiveRows(target));
    }

    /** 写: 整角色覆盖行保存 (幂等); 空表 = 删覆盖行回落基线默认 */
    @Transactional
    public FieldAclView save(FieldAclSave req) {
        SysRoleEntity role = roleQuery.requireByKey(req.code());
        Map<String, String> clean = validated(req.fields());
        if (clean.isEmpty()) {
            store.deleteFieldAclOverride(role.getRoleKey());
        } else {
            store.saveFieldAclOverride(role.getRoleKey(), clean);
        }
        return view(req.code());
    }

    /** 目标角色的判定视图 (money 取基线目录真值; 覆盖/基线两层快照现查, 不缓存) */
    private RoleView targetView(SysRoleEntity role, String base) {
        return new RoleView(role.getRoleKey(), base, SysadminConstants.baseOf(base).money(),
                PermissionConstants.SCOPE_ALL, List.of(), EMPTY, null,
                RoleView.fieldStatesOf(store.fieldAclBase(base)),
                RoleView.fieldStatesOf(store.fieldAclOverride(role.getRoleKey())));
    }

    /** 全登记字段逐枚溯源 (键序 = policy JSON 序, 键内 hide→mask→visible; 判定与序列化链单源;
     *  category 随行透出喂 FA5 分组/筛选, 未挂分类 = null 前端归「未分类」) */
    private List<FieldStateRow> effectiveRows(RoleView target) {
        List<FieldStateRow> rows = new ArrayList<>();
        for (Map.Entry<String, PermissionPolicy.FieldAcl> entry : policy.fieldAclMap().entrySet()) {
            List<String> fields = new ArrayList<>(entry.getValue().hide());
            fields.addAll(entry.getValue().mask());
            fields.addAll(entry.getValue().visible());
            for (String field : fields) {
                PermissionPolicy.Decision hit = policy.resolveTraced(entry.getKey(), field, target);
                rows.add(new FieldStateRow(entry.getKey(), field, hit.state().name(), hit.source(),
                        entry.getValue().categories().get(field)));
            }
        }
        return rows;
    }

    /** 写校验 (登记制闭环): readKey/field 未登记 → SYS-0112, SYSTEM 类锁定 → SYS-0115, 态值出三态值域 → SYS-0113 */
    private Map<String, String> validated(Map<String, String> fields) {
        Map<String, String> clean = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            String key = entry.getKey();
            int sep = key.indexOf(PermissionConstants.FIELD_STATE_KEY_SEP);
            PermissionPolicy.FieldAcl acl = sep <= 0 ? null
                    : policy.fieldAcl(key.substring(0, sep));
            String field = sep <= 0 ? null : key.substring(sep + 1);
            if (acl == null || field == null || !(acl.hide().contains(field) || acl.mask().contains(field)
                    || acl.visible().contains(field))) {
                throw SysadminErrorCode.FIELD_ACL_FIELD_UNKNOWN.of();
            }
            // SYSTEM 类锁定 (§七-5): 覆盖层根本建不起来, 登记默认 VISIBLE 由 FieldAclRules 折算兜底
            if (FieldAclCategoryConstants.SYSTEM.equals(acl.categories().get(field))) {
                throw SysadminErrorCode.FIELD_ACL_SYSTEM_LOCKED.of();
            }
            clean.put(key, modeOf(entry.getValue()).name());
        }
        return clean;
    }

    private static Masked.Mode modeOf(String value) {
        try {
            return Masked.Mode.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw SysadminErrorCode.FIELD_ACL_STATE_BAD.of();
        }
    }
}
