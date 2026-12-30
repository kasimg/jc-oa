package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/recruitment/job/save 请求体 (招聘职位扩展档新增/编辑)。
 * id 空 = 新增; positionId 指向 org 域 hros_position (查无 REC-1051), 一岗位一条在招记录
 * (未删行内查重 REC-1052, 编辑排除自身);
 * title 空 = 写侧回落岗位主档名 (〔自研定案〕对外名可与岗位名不同, 原站 job name 独立必填〔包 §2.1〕);
 * headcount 1~999 (REC-1053); channelIds 投放渠道 id 字符串数组 (逐个校验存在且未删 REC-1056)。
 * 在招开关 recruiting 不在本请求体 —— 只经 /job/toggle 改 (同候选人档位只经 transition 的纪律)。
 */
public record RecruitmentJobSaveRequest(
        String id,
        @NotBlank(message = "关联岗位为必填") @Size(max = 20, message = "岗位 id 过长")
        String positionId,
        @Size(max = 100, message = "职位名称过长") String title,
        Integer headcount,
        @Size(max = 1000, message = "职责要求文案过长") String dutyRequire,
        @Size(max = 50, message = "投放渠道过多") List<String> channelIds) {
}
