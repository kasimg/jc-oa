package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 考勤组×月封账态 (V292 方案 v2 第二刀 D8/D9/D13; hros_att_group_month)。
 * 不存在行 = 未封账; sealed=true 即整组封账, 锁该组全员该月补录/日结重算/月报重算/调整/确认/通知。
 * 解封只置 sealed=false 并留 unsealed_* 三列, 不删封账名单快照 (重封重建)。
 * 历史手写 archive_status 列 (hros_att_monthly) V292 起停用, 本表是封账态唯一业务载体。
 */
@Getter
@Setter
@TableName("hros_att_group_month")
public class AttendanceGroupMonthEntity extends BaseEntity {

    /** 考勤组 id (hros_att_group) */
    private Long groupId;

    /** 归属年 (1970~2100) */
    private Integer statYear;

    /** 归属月 1~12 */
    private Integer statMonth;

    /** 已封账 (未删行内 (group,year,month) 唯一; 解封置 false, 不存在行 = 未封账) */
    private Boolean sealed;

    /** 封账时刻 (当前封账态; 解封后保留供审计, 重封覆盖) */
    private LocalDateTime sealedAt;

    /** 封账人 sys_user id */
    private Long sealedBy;

    /** 解封时刻 */
    private LocalDateTime unsealedAt;

    /** 解封人 sys_user id */
    private Long unsealedBy;

    /** 解封理由 (必填, 解封时写入) */
    private String unsealReason;

    /** 封账时刻固化的基地归属 id (V453 ticket 02; NULL=总部/保密区; 历史查询与导出按此固化归属鉴权) */
    private Long baseId;
}