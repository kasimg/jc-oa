package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地经营微调层实体（V473 base_operating_adjustment；append-only 禁 UPDATE/DELETE，无支出原单外键）。
 */
@Getter
@Setter
@TableName("base_operating_adjustment")
public class BaseOperatingAdjustmentEntity extends AppendOnlyEntity {

    private Long baseId;
    private String baseName;
    private String attributionMonth;
    private Long categoryId;
    private String categoryName;
    private BigDecimal amount;
    private String reason;
    private Long operatorId;
    private String operatorName;

    /** 构造后立即固定创建时间语义（复用 createdAt 列） */
    public void stamp(LocalDateTime now) {
        setCreatedAt(now);
    }
}
