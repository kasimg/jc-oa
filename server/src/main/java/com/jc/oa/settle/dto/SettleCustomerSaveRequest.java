package com.jc.oa.settle.dto;

import java.util.List;

/**
 * POST /api/settle/customer-save 请求体: 逐笔保存/更正客户结算期。
 * - month / attributionMonth 二选一 (兼容旧 month): 客户结算归属月 YYYY-MM, 必填 (更正时缺省沿用原归属月);
 * - startOn / endOn: 客户结算期起止日期 (创建必填; 更正缺省沿用原日期, 存量缺日期记录可留空待核实);
 * - recordId: 更正原记录 id; 新建时该项目该归属月已有任一有效记录会被拒 (STL-0063) 并指向原记录;
 * - version: 更正原记录时的乐观锁版本 (必填, 缺省/旧版本一律 STL-0071);
 * - reason: 更正金额/日期/归属月必填 (STL-0054), 同时写入统一业务时间线;
 * - lines: 按客户计价行提交 (customerPricingId 优先, 兼容 pricingKey; 未知 STL-0005);
 *   同一客户计价行可提交多条独立明细, 行 id 标识原明细 (更正时原位更新保留身份, 缺省按同计价项旧行匹配,
 *   不属于本期或重复行 id → STL-0005);
 *   ar null/缺省回落原行或配置 AR, qty null→0, 负数 STL-0023; coef 缺省 100 (0~100 整数, 越界/小数 STL-0011);
 *   bonus 缺省 0 (奖+/罚-); remark trim 空→null; 明细模式只保存主动提交的行, 未选计价项不补零行;
 *   停用客户计价项仅更正原记录时可补录, 新录入或跨项目计价项 → STL-0005。
 * - mode: detail 按明细 / gross 含税总额 (缺省沿用原记录; 新建默认 detail; 其它 STL-0059);
 * - grossTotal: 含税总额模式客户确认的含税总额 (必填非负, 缺省更正时沿用原含税记录金额);
 *   含税总额只计一次 amount_total, 提交的 lines 一律忽略, 不反推量价/不生成明细行。
 * - remark: 选填结算说明, 更正缺省保留原说明, 空串清除, 变化留痕但免原因。
 */
public record SettleCustomerSaveRequest(String project, String month, String attributionMonth,
        String startOn, String endOn, List<Line> lines, Long recordId,
        String reason, String mode, Object grossTotal, Integer version, String remark) {

    /** 提交的客户结算明细行 (id 标识原明细; customerPricingId 新键, pricingKey 兼容键) */
    public record Line(Long id, String customerPricingId, String pricingKey, Object ar, Object qty,
            Object coef, Object bonus, String remark) {
    }
}
