package com.jc.oa.asset.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 资产维修记录 (V50, 批次8 AB1 建表; oa-src 10-16 同步): 一台资产多次送修各一行。
 * 资产关联口径 = asset_code (对齐 asset_log.asset_code, 非 id); 状态两档 维修中/已完成
 * (库级 CHECK 钉死), 费用只登记不对账。
 *
 * <p>唯一写入口 = 维修申请单批完的钩子落账 (AB6, 裁决①不开放手工登记; 表 COMMENT 钉)。
 * 本域唯一 UPDATE 点 = {@code AssetWriteService} 登记流转「修复」的同事务完成闭环 (AB2):
 * 该资产全部在修行置 已完成+done_on, 无在修记录静默幂等。表带审计四列+deleted,
 * 照红线 18b 继承 {@link BaseEntity} (asset_log 走 AppendOnly, 两表口径不同别互相抄)。</p>
 */
@Getter
@Setter
@TableName("asset_repair")
public class AssetRepairEntity extends BaseEntity {

    /** 资产编码 (asset_item.code, 对齐 asset_log.asset_code) */
    private String assetCode;

    /** 送修日 (维修申请单单据填的日期, 非审批时刻) */
    private LocalDate sentAt;

    /** 维修商 */
    private String vendor;

    /** 费用 (元); 只登记不对账, 不进财务链 */
    private BigDecimal fee;

    /** 状态两档: 维修中/已完成 (AssetConstants.REPAIR_STATE_*) */
    private String state;

    /** 完成日; state=已完成 时必非空 (库级 CHECK); 完成闭环写「修复」流转的登记日 */
    private LocalDate doneOn;

    /** 备注 */
    private String note;

    /** 来源审批单 code (flow_instance.code); 唯一写入口=维修申请单钩子, 恒非空 */
    private String srcInst;

    // files 附件 JSONB 本实体暂不映射: 只读面不出键 (前端无展示面), 库默认 '[]' 兜底;
    // AB6 钩子落账要写附件时再加 (JsonbTypeHandler 现成), 不预造没人读写的字段。
}
