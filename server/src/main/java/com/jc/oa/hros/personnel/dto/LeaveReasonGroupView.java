package com.jc.oa.hros.personnel.dto;

import java.util.List;

/** 离职原因字典组 (原站 leave_reason/list 分组嵌套口径)。 */
public record LeaveReasonGroupView(
        String name,
        boolean isEnable,
        List<LeaveReasonItemView> reasons) {

    /** 组内条目: 原站条目 is_enable 观测恒 false (不拦写入, 复刻展示位)。 */
    public record LeaveReasonItemView(int reasonId, String reasonName, boolean isEnable) {
    }
}
