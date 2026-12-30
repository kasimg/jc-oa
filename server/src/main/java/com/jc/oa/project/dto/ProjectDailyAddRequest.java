package com.jc.oa.project.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;

/**
 * POST /api/project/daily-add 请求体 (汇总单轨, 2026-10-18 定案): 无 sup 字段 —— 新行恒
 * supplier_id=null, 供应商信息进 remark (自由文本, 不强制); 旧前端多传的 sup 被 Jackson 忽略。
 * heads (投产人力, 键=验收环节) 契约未列但前端 DailyEntry 需要回显, 作为可选字段接收
 * (qty JSONB 的 quality/remark 同理, 见服务注释)。
 */
public record ProjectDailyAddRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        @NotBlank(message = "日报日期为必填") String date,
        Object quality,
        @Valid List<Entry> items,
        Map<String, Object> heads,
        String remark) {

    /** 产量条目 (type 命中计价条目即累计 done, 读侧现算); stage = 项目环节 (2026-10-29 刀加,
     *  可选 —— 旧前端不传即无键, JSONB 老数据天然兼容; 值域由前端组合池管住, 服务端不另设闸) */
    public record Entry(String type, String unit, String stage, Object qty) {
    }
}
