package com.jc.oa.kbfile.dto;

import java.util.List;

/**
 * POST /api/kbfile/assign/batch 请求体 (2026-12-22 规章制度权限改造):
 * 一批资料统一覆盖为同一份下载分配 (三维 AND 语义同单行 assign)。
 *
 * @param ids 主键列表 (至少一个 live 行; 空/任一行不存在 → KBF-0003 整批回滚)
 * @param deptIds 分配部门 (含子树); null/空 = 不按部门分配
 * @param userIds 分配员工; null/空 = 不按员工分配
 * @param roleIds 分配角色; null/空 = 不按角色分配; 三维全空 = 仅上传人/admin
 */
public record KbFileAssignBatchRequest(List<String> ids, List<Long> deptIds, List<Long> userIds,
        List<Long> roleIds) {
}