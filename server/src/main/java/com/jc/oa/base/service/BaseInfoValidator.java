package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.enums.BaseStatusEnum;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.base.entity.BaseInfoEntity;
import com.jc.oa.base.mapper.BaseAttendanceRefMapper;
import com.jc.oa.base.mapper.BaseAttendanceRefMapper.ActiveGroupMemberRow;
import com.jc.oa.base.mapper.BaseInfoMapper;
import com.jc.oa.base.mapper.BaseOrgRefMapper;
import com.jc.oa.base.mapper.BaseOrgRefMapper.DeptRow;
import com.jc.oa.base.service.support.BaseAffiliationSupport;
import com.jc.oa.hros.org.OrgConstants;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地档案校验器 (红线 I24: 多行规则外置域内 Validator)。
 * 边界类型口径 = OrgConstants.BOUNDARY_CATEGORIES (5/6/7), 与组织域同源不改词。
 */
@Component
@RequiredArgsConstructor
public class BaseInfoValidator {

    private final BaseOrgRefMapper orgRefMapper;
    private final BaseInfoMapper baseMapper;
    private final BaseAttendanceRefMapper attendanceRefMapper;
    private final BaseAffiliationSupport affiliation;

    /** 编码规则 (非空 + 列宽; service 只留一行调用; V221 起仅显式传码路径可达, 留空走自动生成) */
    public String checkCode(String code) {
        if (OaTexts.blankToNull(code) == null) {
            throw BaseErrorCode.CODE_EMPTY.of();
        }
        if (code.length() > BaseConstants.CODE_MAX) {
            throw BaseErrorCode.CODE_TOO_LONG.of(BaseConstants.CODE_MAX);
        }
        return code;
    }

    /** 名称规则 (非空 + 列宽; service 只留一行调用; V221 起基地名自有列) */
    public String checkName(String name) {
        if (OaTexts.blankToNull(name) == null) {
            throw BaseErrorCode.NAME_EMPTY.of();
        }
        if (name.length() > BaseConstants.NAME_MAX) {
            throw BaseErrorCode.NAME_TOO_LONG.of(BaseConstants.NAME_MAX);
        }
        return name;
    }

    /** 启停状态值域 (1 启用 / 2 停用) */
    public void checkStatusValue(Integer status) {
        if (BaseStatusEnum.ofCode(status) == null) {
            throw BaseErrorCode.FILTER_BAD.of();
        }
    }

    /**
     * 新建/编辑: 挂接必备 (deptId 空 = BASE-1041; 列仍可空, 存量未挂接行编辑时须补挂) +
     * 未删边界类型 + 一对一 (排除自身, 编辑哨兵 -1 恒不命中) + 挂靠链闸 (祖先链与子树均无
     * 其他基地, 链路单源在 BaseAffiliationSupport —— 定案 11 写入侧强校验); code 唯一恒闸。
     */
    public void checkSave(Long id, Long deptId, String code) {
        long exclude = id == null ? -1L : id;
        if (deptId == null) {
            throw BaseErrorCode.DEPT_REQUIRED.of();
        }
        DeptRow dept = orgRefMapper.allDepartments().stream()
                .filter(row -> row.id() == deptId)
                .findFirst()
                .orElseThrow(BaseErrorCode.DEPT_NOT_BOUNDARY::of);
        if (dept.category() == null
                || !OrgConstants.BOUNDARY_CATEGORIES.contains(dept.category())) {
            throw BaseErrorCode.DEPT_NOT_BOUNDARY.of();
        }
        if (baseMapper.selectCount(Wrappers.<BaseInfoEntity>lambdaQuery()
                .eq(BaseInfoEntity::getDeptId, deptId)
                .ne(BaseInfoEntity::getId, exclude)) > 0) {
            throw BaseErrorCode.DEPT_TAKEN.of();
        }
        affiliation.checkAttachFree(deptId, id);
        if (baseMapper.selectCount(Wrappers.<BaseInfoEntity>lambdaQuery()
                .eq(BaseInfoEntity::getCode, code)
                .ne(BaseInfoEntity::getId, exclude)) > 0) {
            throw BaseErrorCode.CODE_TAKEN.of();
        }
    }

    /** 启用基地经营核算前的完整三互斥校验（边界类型 + 一对一/非嵌套 + 非保密区子树） */
    public void checkOperatingMutualExclusion(Long id, Long deptId, String code) {
        checkSave(id, deptId, code);
        affiliation.checkConfidentialFree(deptId);
    }

    /**
     * 已启用基地经营核算时调整组织绑定的校验：
     * ① 三互斥校验（边界类型 + 一对一/非嵌套 + 非保密区子树）；
     * ② 活跃考勤组成员迁移检查（若该基地名下活跃考勤组仍包含不在新子树内的成员则拦截）；
     * ③ 二次确认标记必填（confirmRebind = true）。
     */
    public void checkRebind(BaseInfoEntity current, Long targetDeptId, Boolean confirmRebind) {
        boolean enabling = Boolean.TRUE.equals(current.getOperatingEnabled());
        boolean deptChanged = targetDeptId != null && !targetDeptId.equals(current.getDeptId());
        if (!enabling || !deptChanged) {
            return;
        }
        affiliation.checkConfidentialFree(targetDeptId);
        checkActiveAttendanceMembersInSubtree(current.getId(), targetDeptId);
        if (!Boolean.TRUE.equals(confirmRebind)) {
            throw BaseErrorCode.REBIND_CONFIRM_REQUIRED.of();
        }
    }

    /** 改绑前拦截：该基地名下活跃考勤组不得存在新节点子树外的在挂成员 */
    private void checkActiveAttendanceMembersInSubtree(long baseId, long targetDeptId) {
        Set<Long> newSubtree = affiliation.subtreeIds(targetDeptId);
        Map<String, Set<String>> outsideByGroup = new LinkedHashMap<>();
        for (ActiveGroupMemberRow row : attendanceRefMapper.activeBaseGroupMembers(baseId)) {
            if (row.departmentId() == null || !newSubtree.contains(row.departmentId())) {
                outsideByGroup.computeIfAbsent(OaTexts.text(row.groupName()), k -> new LinkedHashSet<>())
                        .add(OaTexts.text(row.empName()));
            }
        }
        if (!outsideByGroup.isEmpty()) {
            Map.Entry<String, Set<String>> first = outsideByGroup.entrySet().iterator().next();
            throw BaseErrorCode.REBIND_ATT_GROUP_HAS_OUTSIDE_MEMBERS.of(
                    first.getKey(), String.join(BaseConstants.SEPARATOR_CN, first.getValue()));
        }
    }
}
