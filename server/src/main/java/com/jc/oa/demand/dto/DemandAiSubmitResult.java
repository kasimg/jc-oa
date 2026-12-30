package com.jc.oa.demand.dto;

/**
 * AI 需求正式提交结果: demand 非空 = 已创建需求单并已通知受理人; 否则 preview 携带
 * 可纠正的问题清单 (未落单、未通知)。
 */
public record DemandAiSubmitResult(DemandView demand, DemandAiPreviewResult preview) {

    /** 是否成功建单 */
    public boolean created() {
        return demand != null;
    }
}
