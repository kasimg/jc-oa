package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 打卡流水 (V108 建表, V144 扩列)。source 1管理端补录/2门户自助/3地点/4WiFi
 * (AttendancePunchSourceEnum; 硬件考勤机/企微/钉钉三族仍复刻排除, attendance.md §6)。
 * work_date 为 punched_at 按 OaTime 东八区归属日物化列 (跨零点归属只认业务时区, 红线 8b);
 * group_id 打卡时刻所属组快照 (未挂组 = NULL); stage_no 班段 1~3 (多段班消费, 单段班恒 1);
 * card_point_id/card_wifi_id 地点/WiFi 卡引用 (source=3/4 时落)。
 * 同员工同刻重复卡写侧显式拒 (ATT-1020, 不做静默幂等忽略)。
 */
@Getter
@Setter
@TableName("hros_att_punch")
public class AttendancePunchEntity extends BaseEntity {

    private Long employeeId;

    /** 打卡时刻所属考勤组快照 (可空 = 打时未挂组; 日结不消费此列, 只认重算时现组) */
    private Long groupId;

    /** 归属日 (写侧由 punched_at 换算物化, 禁前端传) */
    private LocalDate workDate;

    /** 卡类型 (AttendancePunchTypeEnum: 1上班/2下班) */
    private Integer punchType;

    /** 打卡时刻 (timestamptz 经 TimestamptzTypeHandler 折东八区墙钟) */
    private LocalDateTime punchedAt;

    /** 来源 (AttendancePunchSourceEnum: 1管理端补录/2门户自助/3地点/4WiFi) */
    private Integer source;

    /** 班段 (1~3; 多段班第几段上下班) */
    private Integer stageNo;

    /** 地点卡引用 (hros_att_card_point.id; source=3 时落) */
    private Long cardPointId;

    /** WiFi 卡引用 (hros_att_card_wifi.id; source=4 时落) */
    private Long cardWifiId;
}
