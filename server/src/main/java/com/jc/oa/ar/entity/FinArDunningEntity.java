package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 应收催收留痕 (V16 fin_ar_dunning, append-only; 前端 dunLogs[])。
 * 无 updated/deleted 列 → 脱 BaseEntity 继承 AppendOnlyEntity (reim ReimLogEntity 同款注意)。
 * dunning 计次不由主表存列 (V16 注释「计次由明细表」), 读侧 = 本表按 receivable_id 计数。
 */
@Getter
@Setter
@TableName("fin_ar_dunning")
public class FinArDunningEntity extends AppendOnlyEntity {

    /** 应收单 id (fin_receivable.id) */
    private Long receivableId;

    /** 方式: 1 电话 2 邮件 3 企微 4 上门 → 前端 way 中文 (「企业微信」对 3) */
    private Integer method;

    /** 催收内容 → 前端 note */
    private String content;

    /** 承诺回款日 (V16, 本域弹窗无此入参, 恒 null) */
    private LocalDate promisedOn;

    /** 操作人显示名快照 → 前端 dunLogs[].who */
    private String operatorName;
}
