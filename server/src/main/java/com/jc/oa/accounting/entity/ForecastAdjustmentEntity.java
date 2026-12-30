package com.jc.oa.accounting.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 剩余预估调整历史 (V387 prj_forecast_adjustment, append-only): 每次记录调整后的剩余预估金额
 * (只覆盖尚未确认部分)/unknown/依据/操作人/时间; 最新一条即当前剩余预估。
 */
@Getter
@Setter
@TableName("prj_forecast_adjustment")
public class ForecastAdjustmentEntity extends AppendOnlyEntity {

    private Long projectId;
    private String kind;
    private BigDecimal amount;
    private Boolean unknown;
    private String basis;
    private String operatorName;
}
