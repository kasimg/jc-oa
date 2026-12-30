package com.jc.oa.system.sysadmin.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import com.jc.oa.system.sysadmin.mapper.SysadminOrgRefMapper;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 角色权限配置校验: 工作汇报部门范围 reportDeptIds 规范化 (去重保序) + 存在/启用校验。
 * 规则外置于本组件, 角色写服务只做取行与保存。
 */
@Component
@RequiredArgsConstructor
public class SysadminRoleValidator {

    private final SysadminOrgRefMapper orgRefMapper;

    /**
     * 校验并规范化部门 id 集 (字符串数字形态): 空数组合法 (清空配置); 非法/不存在/停用 →
     * SYS-0122 逐项列出。合法项保序去重返回。
     */
    public List<String> reportDeptIds(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        List<String> invalid = new ArrayList<>();
        for (String value : raw) {
            collectNormalized(value, normalized, invalid);
        }
        if (!normalized.isEmpty()) {
            verifyActive(normalized, invalid);
        }
        if (!invalid.isEmpty()) {
            throw SysadminErrorCode.REPORT_DEPT_UNKNOWN.of(
                    String.join(SysadminConstants.SEP_DUNHAO, invalid));
        }
        return List.copyOf(normalized);
    }

    private static void collectNormalized(String raw, Set<String> normalized, List<String> invalid) {
        String id = OaTexts.trim(raw);
        if (isPositiveNumber(id)) {
            normalized.add(id);
        } else if (!id.isEmpty()) {
            invalid.add(id);
        }
    }

    private void verifyActive(Set<String> normalized, List<String> invalid) {
        Set<Long> active = Set.copyOf(orgRefMapper.activeDeptIds(String.join(",", normalized)));
        for (String id : normalized) {
            if (!active.contains(Long.parseLong(id))) {
                invalid.add(id);
            }
        }
    }

    private static boolean isPositiveNumber(String value) {
        if (value.isEmpty()) {
            return false;
        }
        try {
            return Long.parseLong(value) > 0;
        } catch (NumberFormatException e) {
            // swallow-ok: 非数字 id 由调用方归入非法部门列表统一报 SYS-0122
            return false;
        }
    }
}