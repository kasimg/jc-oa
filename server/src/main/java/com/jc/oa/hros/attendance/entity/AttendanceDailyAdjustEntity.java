package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 日级调整事实行 (V244 hros_att_daily_adjust, 刀 E 设计定案 22)。
 * append-only 最新一条生效: 撤销 = 追加新行 (首期不做 revert 特殊语义, 原始判定漂移由
 * 重放 + 矩阵 ▲ 标记可见兜底); 永不 UPDATE/DELETE, 无台账外键、无 should_days、无月报
 * 概念 —— 台账行永远由日结重算引擎产出, adjust 是喂给引擎的第五类事实 (恒最高优先输入)。
 * derived_status = 落行时的原派生值快照 (当日 hros_att_daily.status, 可空 = 当日无日结行),
 * 只作留痕展示不参与重算 (重算时快照由引擎现算)。
 */
@Getter
@Setter
@TableName("hros_att_daily_adjust")
public class AttendanceDailyAdjustEntity extends AppendOnlyEntity {

    private Long employeeId;

    /** 归属日 (人×日一格; 重算引擎按 emp+date 取最新一条) */
    private LocalDate workDate;

    /** 调整值 (AttendanceAdjustValueEnum: 1出差/2公出/3免计正常/4缺勤; 请假类不进值域) */
    private Integer adjustValue;

    /** 原派生值快照 (落行时 hros_att_daily.status; NULL = 当日无日结行) */
    private Integer derivedStatus;

    /** 理由 (必填; 审批回写 = 单据事由) */
    private String reason;

    /** 来源 (1矩阵手改 manual / 2审批回写 approval) */
    private Integer source;
}
