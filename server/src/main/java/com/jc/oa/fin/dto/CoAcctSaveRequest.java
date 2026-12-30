package com.jc.oa.fin.dto;

/**
 * POST /api/coacct/save 请求体 (新增/编辑合一, id 空 = 新增) —— 前端「新增/编辑公司账户」抽屉。
 *
 * <p>键名对齐本仓前端 {@code src/data/coaccts.ts} 的 CoAcct (payer 公司主体 / bank 开户银行 /
 * acctNo 银行账号原样带空格 / kind 账户类型中文)。行上的 logs 留痕数组与 id (CA1 形态) 属库侧
 * 事实, 本 DTO 不收; 操作人取会话昵称。校验在 service (四句人话与前端 coAcctSave 逐字同)。</p>
 *
 * @param id 前端行编号 CA1 形态 (尾段数字即 co_account.id); 空 = 新增
 * @param payer 公司主体 (DICT payer)
 * @param bank 开户银行 (DICT bankList)
 * @param acctNo 银行账号 (原样存, 比对时才归一化去空格横线)
 * @param kind 账户类型: 普通账户 | 还款账户 (库侧 1/2, FinMapping 互转)
 */
public record CoAcctSaveRequest(String id, String payer, String bank, String acctNo, String kind) {
}
