package com.jc.oa.report.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 工作汇报行视图 (mine/received/today/dept/all 共用行形状)。 */
public record WorkReportRowView(
        Long id,
        /** 周期归属开始日 (yyyy-MM-dd) */
        String periodDate,
        String reporterName,
        /** 今日工作 (必填) */
        String today,
        /** 明日计划 */
        String plan,
        /** 其他事项 */
        String others,
        /** 汇报对象快照 */
        List<ReceiverRefView> receivers,
        /** 附件元数据快照 */
        List<AttachItemView> attachments,
        /** 最后更新时刻 (覆盖语义下 = 最近一次提交) */
        LocalDateTime updatedAt,
        /** 提交人当前员工档案所属部门 (部门/全员视图用于部门列; 无档案/无部门为空串) */
        String departmentName) {
}
