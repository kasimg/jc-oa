// AR 超期口径 (纯判定) —— 2026-10 自 data/receivables 上提 (拷问 Q21-②: 规则归 biz,
// data 层留痕行消费同一份; 输入由调用方传入, 不读 reactive)。
import { todayText } from '@/utils/format'
import type { Receivable } from '@/data/receivables'
import { AR_STATES } from '@/biz/state-texts.gen'
import { decAdd, moneyFixed, parseDec, type Dec } from '@/biz/decimal'

/** 超期判定: 有约定回款日、回款日已过、且未回款 (已回款过了回款日不算超期) */
export function arIsOverdue(r: Receivable, today = todayText()): boolean {
  return !!r.due && r.due < today && r.state !== AR_STATES.paid
}

/** 批量确认选中应收单合计 (十进制精确相加, 入账到分) */
export function receiptBatchTotal(rows: Pick<Receivable, 'amount'>[]): string {
  let sum: Dec = { int: 0n, scale: 0 }
  for (const row of rows) sum = decAdd(sum, parseDec(row.amount) ?? { int: 0n, scale: 0 })
  return moneyFixed(sum)
}

/**
 * 批量确认收款前置校验 (与后端 ArReceiptValidator 同口径): 返回错误文案, 空串=可提交。
 * 同客户/待收/实际到账日必填/选中合计=本笔转账金额。
 */
export function receiptBatchIssue(rows: Receivable[], receivedOn: string, transferAmount: string | number): string {
  if (!rows.length) return '请选择要批量确认的待收应收单'
  if (!receivedOn) return '实际到账日必填'
  if (rows.some((r) => r.state === AR_STATES.paid)) return '已回款不可重复确认'
  const customer = rows[0]?.customer ?? ''
  if (rows.some((r) => r.customer !== customer)) return '批量确认收款只能选择同一客户的应收单'
  const transfer = parseDec(transferAmount)
  if (!transfer || transfer.int <= 0n) return '请填写正确的转账金额'
  if (moneyFixed(transfer) !== receiptBatchTotal(rows)) return '所选应收单合计与本笔转账金额不一致'
  return ''
}
