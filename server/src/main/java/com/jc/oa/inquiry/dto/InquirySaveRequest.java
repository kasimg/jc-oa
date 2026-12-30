package com.jc.oa.inquiry.dto;

import java.util.List;

/**
 * POST /api/inquiry/save 请求体: id 缺省 = 新建, 有值 = 编辑 (全量覆盖表单面).
 * 数值字段 Object 承接 number/数字字符串/空; 变更价格或业务时间时 reason 必填 (前后值留痕).
 */
public record InquirySaveRequest(String id, String customerId, String customerName, String bizDate,
        String stage, String dataType, String unit, String queue, Object quotePrice, Object quoteAmount,
        List<Condition> conditions, String rawNote, List<Attach> attachments, String source, String reason) {

    /** 结构化计价条件项 */
    public record Condition(String name, String value) {
    }

    /** 凭证附件入参 (FileController biz=inquiry 上传回执同族) */
    public record Attach(String id, String name, Long size, String type, String path) {
    }
}
