package com.jc.oa.asset.dto;

import java.math.BigDecimal;

/**
 * 台账 xlsx 导出行 (AssetQueryService.ledgerRows 出参): 与前端 exportLedgerCsv 的 18 列逐列同构
 * (15 可填列 + 「当前持有人/起提日期」可导 + 只读「状态」—— 三者由流转日志现算, 状态只导出不导入)。
 * 显示名已解: org/cat 落字典中文名 (对不上回退原值, 前端 orgNameOf/catNameOf 同判据)、
 * project 落项目名 (悬空/公共设备回退原值)、holder 空回「在库」、
 * firstOn = 最早一条领用/调拨日志日 (持有人为空回空串; 2026-10-21 起随台账可导, 回导自洽)。
 * price 保持 BigDecimal (红线⑤金额禁 double); buyOn/due/firstOn 出 'YYYY-MM-DD' 文本 (与 CSV 轨同形,
 * 导入解析器零改动吃导出的表)。
 */
public record AssetLedgerView(String code, String org, String name, String cat, String model, String sn,
        String buyOn, BigDecimal price, String lease, String consumable, String isPublic, String due,
        String place, String dept, String project, String note, String holder, String firstOn, String status) {
}
