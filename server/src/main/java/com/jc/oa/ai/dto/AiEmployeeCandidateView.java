package com.jc.oa.ai.dto;

/**
 * 员工解析候选行: 可直接落库的显示名 + username 消歧 + 角色两键 +
 * onDuty (绑定在册员工 workStatus 1~3, 对齐 web PERSON_ACCOUNTS)。
 */
public record AiEmployeeCandidateView(String username, String displayName, String roleKey,
        String roleName, boolean onDuty) {
}
