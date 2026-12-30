package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/recruitment/offer/save 请求体 (Offer 签发新增/编辑)。
 * id 空 = 新建 (恒 1 待发; 候选人须 50 录用档 REC-1071, 一人一张有效 offer REC-1072);
 * 编辑仅限待发草稿 (已发/终局拒 REC-1075), 且不换候选人挂靠 (request 的 candidateId 编辑路径忽略,
 * 换人须撤回重签〔自研定案〕)。
 * salaryAmount 以字符串入参 (非数字/负值/越界/超两位小数走业务码 REC-1074, 不吃参数级 400);
 * entryDate / validUntil 严格 yyyy-MM-dd (REC-1073)。
 */
public record RecruitmentOfferSaveRequest(
        String id,
        @NotBlank(message = "候选人 id 为必填") @Size(max = 20, message = "候选人 id 过长")
        String candidateId,
        @NotBlank(message = "薪资文案为必填") @Size(max = 100, message = "薪资文案过长")
        String salaryText,
        @NotBlank(message = "薪资金额为必填") @Size(max = 20, message = "薪资金额过长")
        String salaryAmount,
        @NotBlank(message = "预计入职日为必填") @Size(max = 20, message = "预计入职日过长")
        String entryDate,
        @NotBlank(message = "Offer 有效期为必填") @Size(max = 20, message = "Offer 有效期过长")
        String validUntil,
        @Size(max = 500, message = "备注过长") String remark) {
}
