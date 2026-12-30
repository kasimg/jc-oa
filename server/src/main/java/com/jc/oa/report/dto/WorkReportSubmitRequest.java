package com.jc.oa.report.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 提交工作汇报请求 (POST /api/work-report/submit)。
 * <b>没有日期参数</b>: 只能交当前开放周期, 周期由服务端按当下时刻解析 (交错周期暗道不留);
 * 重复提交 = 覆盖当期那份, 旧版进留痕表。
 */
public record WorkReportSubmitRequest(
        /** 今日工作 (必填) */
        @NotNull String today,
        /** 明日计划 (选填) */
        String plan,
        /** 其他事项 (选填) */
        String others,
        /** 附件 (元数据, 先走 /api/file/upload-report 拿 path; ≤10) */
        List<AttachItemRequest> attachments,
        /** 汇报对象 user id (≥1, ≤50; 记住配置由前端提交后另调 receiver-cfg) */
        List<String> receiverIds) {

    /** 附件元数据项 (与 FileController 上传回执同形状; at/by 由服务端落库时盖章) */
    public record AttachItemRequest(String name, Long size, String type, String path) {
    }
}
