package com.jc.oa.customer.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * POST /api/contracts/save 请求体 (新增/编辑合一, id 缺省 = 新增) —— 本仓自定义, 抓包零写样本。
 *
 * <p>字段名与本仓前端 {@code src/data/contracts.ts} 的 ContractDraft 逐键对齐 (含 {@code from}/{@code to}
 * 两个非常规键); 操作人不在 body 内, 一律从 session 取 (与 CustomerSaveRequest 同口径)。</p>
 *
 * <p>状态键 (endedOn/endedWhy) 前端表单不给手改入口 (「状态由日期算」), 但编辑既有档时必须原样回传,
 * 否则更新会把已终止的合同的终止日清空 —— 故它是入参、不是服务端推算值。</p>
 *
 * @param terms 收款节点 JSONB 原文直透 (前端形状 {@code [{node,due,plan,got}]}), null → {@code []}
 * @param files 附件元数据 JSONB 原文直透 ({@code [{name,size,url}]}); 文件本体见 E5 附件单元
 * @param projectIds 关联项目编号数组 (前端 {@code PRJ-xxx} 形态, 与 bootstrap 读侧同串)
 */
public record ContractSaveRequest(
        String id,
        @NotBlank(message = "合同编号为必填") String no,
        @NotBlank(message = "合同名称为必填") String name,
        @NotBlank(message = "客户为必填") String customer,
        String kind,
        String amount,
        String taxRate,
        String from,
        String to,
        String signedOn,
        String owner,
        String note,
        JsonNode terms,
        JsonNode files,
        List<String> projectIds,
        String endedOn,
        String endedWhy) {
}
