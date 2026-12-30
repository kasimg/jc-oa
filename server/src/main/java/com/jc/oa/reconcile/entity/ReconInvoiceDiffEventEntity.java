package com.jc.oa.reconcile.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 结算开票差异处理历史 (V359 recon_invoice_diff_event; append-only): 创建/重核/说明/确认各一行,
 * 历史只插入不更新删除; 说明文本、状态前后值与确认原因供异常中心与时间线追溯。
 */
@Getter
@Setter
@TableName("recon_invoice_diff_event")
public class ReconInvoiceDiffEventEntity extends AppendOnlyEntity {

    private Long diffId;

    private Long invoiceId;

    /** CREATED / RECHECK / EXPLAIN / CONFIRM */
    private String eventType;

    private String fromCheckState;

    private String toCheckState;

    private String fromProgressState;

    private String toProgressState;

    private BigDecimal diffAmount;

    private BigDecimal linkedAmount;

    private BigDecimal invoiceAmount;

    private Integer basisVersion;

    /** 说明文本或确认原因 */
    private String note;

    private String actorName;
}
