package com.jc.oa.hros.recruitment.dto;

import java.util.List;

/**
 * 招聘职位行视图 (分页/详情/写端点回显共用)。
 * positionName 由调用方从 org 岗位只读反查批查带入 (缺失折空串, 同渠道名口径);
 * channelIds = JSONB 投放渠道 id 快照 (脏 id 折跳过, 展示位不炸列表; 渠道名由前端自查
 * GET /api/recruitment/channels —— 照考勤组 scope_* 快照口径, 后端不拼渠道名列);
 * appliedCount = 该岗位的未删候选人数 (本域一条聚合 SQL 查回, 红线 D19);
 * createdAt 出 yyyy-MM-dd HH:mm:ss 词面 (视图列恒 string 口径)。
 */
public record RecruitmentJobView(
        Long id,
        Long positionId,
        String positionName,
        String title,
        Integer headcount,
        Boolean recruiting,
        String dutyRequire,
        List<String> channelIds,
        long appliedCount,
        String createdAt) {
}
