package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/attendance/group/card-points 请求体 (V298 组适用打卡点窄更新)。
 * 只改 card_point_ids 一列, 不触碰成员/scope 快照 —— 复用 group/save 全量回传时
 * 快照不含 member/bind 挂入的人, 差集物化会误摘成员 (本刀根因)。空集 = 跟随全局全量。
 */
public record AttendanceGroupCardPointsSaveRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id,
        List<String> cardPointIds) {
}