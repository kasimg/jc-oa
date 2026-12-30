package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/attendance/monthly/notify 请求体 (月度确认发送/提醒, V149)。
 * action 1发送(全员确认邀请)/2提醒(仅未确认者催); year/month 严闸在 Factory。
 * employeeIds (薪酬批量能力切片 3): 可空, 传 = 只发勾中的这些人 (**hros_employee 档案 id, 非 sys_user id**,
 * 照收件人桥接口径); 不传/空 = 整月全量 (现状)。名单并入短窗幂等键, 同月不同批次互不吞。
 * groupId (V292): 可空, 传 = 收件集只取该考勤组当月月报行 (未传 = 维持全月); 封账锁闸对收窄后的行集生效。
 */
public record AttendanceMonthlyNotifyRequest(
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month,
        @NotNull(message = "动作为必填") Integer action,
        @Size(max = 500, message = "名单至多 500 人") List<@NotNull(message = "员工 id 不可为空") Long> employeeIds,
        @Size(max = 20, message = "考勤组 id 过长") String groupId) {
}
