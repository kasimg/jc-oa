package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 考勤组×月计薪批记录 (V292 方案 v2 第二刀 D20; hros_sal_group_month)。
 * group_id = 薪资配置行 id (同 hros_sal_monthly.group_id), 未删行内 (group,year,month) 唯一。
 * last_calc_at 只在整批计算成功落库时刷新 (补建/手填不刷新) —— 计薪封账复核的「先封后算」比较对象;
 * 无记录 = 视为早于任何考勤封账。
 */
@Getter
@Setter
@TableName("hros_sal_group_month")
public class PayrollGroupMonthEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 薪资配置行 id (hros_sal_group) */
    private Long groupId;

    /** 归属年 (1970~2100) */
    private Integer statYear;

    /** 归属月 1~12 */
    private Integer statMonth;

    /** 最近一次整批计算成功落库时间 */
    private LocalDateTime lastCalcAt;

    /** 封账版本号 (V465): 每次封账递增 1, 供工资条批按封账版本防重 */
    private Integer sealVersion;

    /** 封账时间 */
    private LocalDateTime sealedAt;

    /** 封账操作人 id */
    private Long sealedBy;

    /** 封账操作人姓名 */
    private String sealedByName;
}