package com.jc.oa.report.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** 保存默认汇报对象请求 (POST /api/work-report/receiver-cfg; 自己的行, 业务闸判本人)。 */
public record ReceiverCfgSaveRequest(
        /** 汇报对象 user id (≥1, ≤50) */
        @NotNull List<String> receiverIds) {
}
