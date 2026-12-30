package com.jc.oa.ai.mapping;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.dto.AiEmployeeCandidateView;
import com.jc.oa.ai.dto.AiEmployeeResolveItemView;
import com.jc.oa.ai.dto.AiEmployeeResolveView;
import com.jc.oa.ai.enums.AiMatchStatusEnum;
import com.jc.oa.ai.mapper.AiEmployeeRefMapper.EmployeeRow;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.role.RoleKeySource.RoleKeysSnapshot;
import java.util.List;
import java.util.Locale;

/**
 * 员工解析读映射单源: 规范化 key / 池内匹配 / 候选装配 / 汇总计数全在此 (纯函数)。
 */
public final class AiEmployeeMapping {

    private AiEmployeeMapping() {
    }

    /** 匹配规范化: trim + 小写 */
    public static String norm(String raw) {
        return OaTexts.trim(raw).toLowerCase(Locale.ROOT);
    }

    /**
     * 池内命中行: displayName 规范化相等, 且 username 为空 (不消歧) 或忽略大小写相等。
     * 池序 = user_id 升序, 命中序即此序。
     */
    public static List<EmployeeRow> hitsOf(List<EmployeeRow> rows, String name, String username) {
        String normName = norm(name);
        String uname = OaTexts.trim(username);
        return rows.stream()
                .filter(row -> norm(row.displayName()).equals(normName))
                .filter(row -> uname.isEmpty() || uname.equalsIgnoreCase(row.username()))
                .toList();
    }

    /** 命中行 → 逐项视图: 0 项 NOT_FOUND / 1 项 MATCHED / >1 项 AMBIGUOUS */
    public static AiEmployeeResolveItemView itemOf(String sourceRef, List<EmployeeRow> hits,
            RoleKeysSnapshot roles) {
        if (hits.isEmpty()) {
            return new AiEmployeeResolveItemView(sourceRef, AiMatchStatusEnum.NOT_FOUND,
                    AiConstants.CODE_EMPLOYEE_NOT_FOUND, AiConstants.TEXT_NOT_FOUND, List.of());
        }
        List<AiEmployeeCandidateView> candidates = hits.stream()
                .map(row -> candidateOf(row, roles)).toList();
        if (hits.size() > 1) {
            return new AiEmployeeResolveItemView(sourceRef, AiMatchStatusEnum.AMBIGUOUS,
                    AiConstants.CODE_EMPLOYEE_AMBIGUOUS, AiConstants.TEXT_AMBIGUOUS, candidates);
        }
        return new AiEmployeeResolveItemView(sourceRef, AiMatchStatusEnum.MATCHED,
                AiConstants.OK_CODE, AiConstants.OK_TEXT, candidates);
    }

    /** 员工行 → 候选视图 (角色两键走 RoleKeySource 快照单源) */
    public static AiEmployeeCandidateView candidateOf(EmployeeRow row, RoleKeysSnapshot roles) {
        return new AiEmployeeCandidateView(row.username(), row.displayName(),
                roles.keyOf(row.userId()), roles.nameOf(row.userId()), onDuty(row));
    }

    /** 在册判据: 绑定档案且 workStatus 1~3 (与 web PERSON_ACCOUNTS 同口径) */
    public static boolean onDuty(EmployeeRow row) {
        Integer workStatus = row.workStatus();
        return row.employeeId() != null && workStatus != null
                && workStatus >= 1 && workStatus <= 3;
    }

    /** 逐项结果 → 汇总壳 (四项计数由逐项态现算) */
    public static AiEmployeeResolveView viewOf(List<AiEmployeeResolveItemView> items) {
        return new AiEmployeeResolveView(items.size(), countOf(items, AiMatchStatusEnum.MATCHED),
                countOf(items, AiMatchStatusEnum.AMBIGUOUS),
                countOf(items, AiMatchStatusEnum.NOT_FOUND), items);
    }

    private static int countOf(List<AiEmployeeResolveItemView> items, AiMatchStatusEnum status) {
        return (int) items.stream().filter(item -> item.status() == status).count();
    }
}
