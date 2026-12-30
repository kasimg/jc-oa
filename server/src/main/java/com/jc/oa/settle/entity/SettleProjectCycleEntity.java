package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目结算周期 (V432 settle_project_cycle): 以项目为界的默认周期规则
 * (自然月/跨月区间/手动指定), 互不影响同客户其他项目与历史结算期间。
 */
@Getter
@Setter
@TableName("settle_project_cycle")
public class SettleProjectCycleEntity extends BaseEntity {

    /** 项目 (prj_project.id) */
    private Long projectId;

    /** monthly 自然月 / custom 跨月区间 / manual 手动指定 */
    private String cycleType;

    /** 自定义区间起始日 (1~31) */
    private Integer startDay;

    /** 自定义区间结束日 (1~31; 小于起始日表示跨月到次月) */
    private Integer endDay;
}
