package com.jc.oa.hros.personnel.dto;

/**
 * 员工详情视图 = 主档行视图 + 最近一张离职单 (含待确认) + 在途异动标记与单 id。
 * latestLeave 为 null = 从未办过离职; transferPending = 存在待生效异动单 (原站 transfer_running 口径)。
 * pendingTransferId (personnel 前端轮登记缺口补齐): 待生效异动单 id, 无在途单 = null ——
 * 前端「确认异动单」入口需要挂载点, 只回布尔无处可挂; 布尔列保留不破坏既有消费方。
 */
public record EmployeeDetailView(
        EmployeeView employee,
        LeaveView latestLeave,
        boolean transferPending,
        Long pendingTransferId) {
}
