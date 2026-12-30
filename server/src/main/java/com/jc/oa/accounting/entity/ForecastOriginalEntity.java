package com.jc.oa.accounting.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目全期原始预估 (V387 prj_forecast_original): 收入/支出各一行, 录入后不可覆盖;
 * amount 空且 unknown=true 表示依据缺失明确标为未知 (不用零补齐)。
 */
@Getter
@Setter
@TableName("prj_forecast_original")
public class ForecastOriginalEntity extends AppendOnlyEntity {

    private Long projectId;
    private String kind;
    private BigDecimal amount;
    private Boolean unknown;
    private String basis;
    private String operatorName;
}
