package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/recruitment/candidate/save 请求体 (新增/编辑候选人)。
 * id 空 = 新增 (初始档位恒 30 待初筛; 档位只许经 transition 动作改, 编辑不碰状态列);
 * channelId 字符串全局口径, 非数字 REC-1013、查无 REC-1001、渠道停用拒新挂 REC-1004;
 * mobile 11 位形态闸 REC-1011; 同渠道同手机 (未删行, 编辑排除自身) 拒 REC-1012;
 * applyDate 空 = 建档当日, 传值必须 yyyy-MM-dd (REC-1040)。
 * positionId 可空增量 (V114): 传值 = 挂靠/换挂 org 岗位, 非数字 REC-1013、岗位查无 REC-1051、
 * 无招聘扩展档 REC-1057、职位停招拒新挂 REC-1055 (原职位续编辑放行, 同停用渠道口径);
 * 空 = 不动原挂靠〔自研定案: 照 updateById 非空列策略, 本期不做显式清挂靠〕;
 * intentPosition 自由文本仍必填 (存量口径不动, 与职位挂靠并存)。
 */
public record RecruitmentCandidateSaveRequest(
        String id,
        @NotBlank(message = "候选人姓名为必填") @Size(max = 100, message = "候选人姓名过长")
        String name,
        @NotBlank(message = "手机号为必填") @Size(max = 20, message = "手机号过长")
        String mobile,
        @NotBlank(message = "意向职位为必填") @Size(max = 100, message = "意向职位过长")
        String intentPosition,
        @Size(max = 20, message = "职位 id 过长") String positionId,
        @NotBlank(message = "渠道 id 为必填") @Size(max = 20, message = "渠道 id 过长")
        String channelId,
        @Size(max = 500, message = "备注过长") String remark,
        @Size(max = 10, message = "投递日期格式过长") String applyDate) {
}
