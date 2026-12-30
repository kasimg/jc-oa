package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地薪酬算薪依据与封账不可变快照 (V465 base_payroll_perf_snapshot):
 * 每次 calculate 刷新 CALCULATED 快照; 封账 confirm 时只冻结该次算薪快照与金额为 SEALED,
 * 绝不重读实时量结版本或绩效规则.
 */
@Getter
@Setter
@TableName("base_payroll_perf_snapshot")
public class BasePayrollPerfSnapshotEntity extends BaseEntity {

    /** 所属基地 ID */
    private Long baseId;

    /** 薪资配置行 ID (hros_sal_group.id) */
    private Long groupId;

    /** 归属年 */
    private Integer statYear;

    /** 归属月 */
    private Integer statMonth;

    /** 年月串 yyyy-MM */
    private String ym;

    /** 状态: CALCULATED 已计算 / SEALED 已封账冻结 */
    private String status;

    /** 封账版本号 (未封账 0, 封账后取 hros_sal_group_month.seal_version) */
    private Integer sealVersion;

    /** 本快照对应的算薪时间 */
    private LocalDateTime calculatedAt;

    /** 封账时间 */
    private LocalDateTime sealedAt;

    /** 封账操作人 ID */
    private Long sealedBy;

    /** 封账操作人姓名快照 */
    private String sealedByName;

    /** 结构化计算依据与封账结果 JSONB */
    private String snapshotJson;
}
