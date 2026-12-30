package com.jc.oa.kbfile.dto;

import java.util.List;

/**
 * POST /api/kbfile/assign 请求体 (任务计划 2026-12-15 公司资料分配)。
 *
 * <p>校验在 service 判 (DTO 不挂 Bean Validation 免 COMMON-0001 抢文案, 照 KbFileSaveRequest 同口径);
 * 操作人不在 body 内, 一律从会话取。</p>
 *
 * @param id 主键 (必填, 只编辑既有 live 行; 空/查无 → KBF-0003)
 * @param deptIds 分配部门 (hros_department.id, 含子树); null/空 = 不按部门分配
 * @param userIds 分配员工 (sys_user.id); null/空 = 不按员工分配
 * @param roleIds 分配角色 (sys_role.id); null/空 = 不按角色分配; 三维全空 = 仅上传人/admin
 */
public record KbFileAssignRequest(String id, List<Long> deptIds, List<Long> userIds,
        List<Long> roleIds) {
}