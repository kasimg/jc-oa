// 项目全期预估与经营核算展示口径 (ticket 07):
// 经营核算状态词面引 state-texts.gen (ACCOUNTING_STATES, C1 单源);
// 未知/缺失显示「未知」不用 0.00 补齐; 已确认零元正常显示 0.00; 收入侧字段按 hiddenColumns 隐藏.
import { ACCOUNTING_STATES } from '@/biz/state-texts.gen'
import type { ProjectForecastRow } from '@/data/projectForecast'
import { moneyText } from '@/utils/format'

export const FORECAST_KIND_OPTIONS = [
  { value: 'revenue', label: '收入' },
  { value: 'expense', label: '支出' },
] as const

export const FORECAST_ITEM_OPTIONS = [
  { value: 'revenue', label: '收入' },
  { value: 'supplier_cost', label: '供应商成本' },
  { value: 'other_expense', label: '其他费用' },
] as const

export function accountingStateTone(state: string): string {
  if (state === 'completed') return 'up'
  if (state === 'pending') return 'warn'
  if (state === 'running') return 'info'
  return ''
}

export function resultStateTone(state: string): string {
  if (state === 'profit') return 'up'
  if (state === 'loss') return 'down'
  if (state === 'settlement_missing') return 'warn'
  return 'mute'
}

/** 金额展示: 未确认/未知/缺失 → 指定空态词 (绝不显示 0.00); 已确认零元照常显示 0.00 */
export function forecastMoney(value: string, known: boolean, empty = '未知'): string {
  if (!known || value === '') return empty
  return moneyText(value)
}

interface ForecastKvRow {
  k: string
  v: string
  hint?: string
}

function confirmText(confirmed: boolean): string {
  return confirmed ? '已确认' : '待确认'
}

/** 概览信息卡行: 收入侧被 hiddenColumns 隐藏时整项不渲染; 支出侧始终可见 */
export function buildForecastKv(
  row: ProjectForecastRow, hidden: ReadonlySet<string>,
): ForecastKvRow[] {
  const show = (field: string): boolean => !hidden.has(field)
  const items: ForecastKvRow[] = []
  const stateText = row.accountingStateText
    || (ACCOUNTING_STATES as Record<string, string | undefined>)[row.accountingState]
    || '—'
  items.push({ k: '经营核算状态', v: stateText })
  items.push({
    k: '确认进度',
    v: `收入${confirmText(row.revenueConfirmed)} / 供应商成本${confirmText(row.supplierCostConfirmed)} / 其他费用${confirmText(row.otherExpenseConfirmed)}`,
  })
  const missing = row.missingSettlementMonths.join('、')
  if (row.settlementMissing) {
    items.push({
      k: '结算缺失',
      v: missing ? `缺口期间 ${missing}` : '尚未录入客户结算',
      hint: row.customerSettled ? '部分期间缺少客户结算，不按零元判作亏损' : '已保留已发生成本，不按零元判作亏损',
    })
  } else if (!row.customerSettled) {
    items.push({ k: '客户结算', v: '未结算' })
  }
  if (show('revenueOriginalAmount')) {
    items.push({
      k: '原始预估收入',
      v: forecastMoney(row.revenueOriginalAmount, row.revenueOriginalKnown),
      hint: row.revenueOriginalKnown && row.revenueOriginalBasis ? row.revenueOriginalBasis : undefined,
    })
  }
  if (show('revenueConfirmedAmount')) {
    items.push({
      k: '已确认收入',
      v: forecastMoney(row.revenueConfirmedAmount, row.revenueConfirmedKnown, '未结算'),
    })
  }
  if (show('revenueRemainingAmount')) {
    items.push({
      k: '剩余预估收入',
      v: forecastMoney(row.revenueRemainingAmount, row.revenueRemainingKnown),
      hint: row.revenueRemainingBasis || undefined,
    })
  }
  if (show('revenueLatestAmount')) {
    items.push({ k: '最新预估收入', v: forecastMoney(row.revenueLatestAmount, row.revenueLatestKnown) })
  }
  if (show('revenueDeviationAmount')) {
    items.push({
      k: '收入偏差',
      v: forecastMoney(row.revenueDeviationAmount, row.revenueDeviationKnown),
      hint: '最新预估 − 原始预估',
    })
  }
  items.push({
    k: '支出合计',
    v: forecastMoney(row.expenseConfirmedAmount, true, '0.00'),
    hint: `供应商成本 ${moneyText(row.supplierCostAmount)} / 其他费用 ${moneyText(row.otherExpenseAmount)} / 内部基地成本 ${moneyText(row.internalBaseCostAmount)}`,
  })
  items.push({
    k: '内部基地成本',
    v: forecastMoney(row.internalBaseCostAmount, true, '0.00'),
  })
  items.push({
    k: '原始预估支出',
    v: forecastMoney(row.expenseOriginalAmount, row.expenseOriginalKnown),
    hint: row.expenseOriginalKnown && row.expenseOriginalBasis ? row.expenseOriginalBasis : undefined,
  })
  items.push({
    k: '剩余预估支出',
    v: forecastMoney(row.expenseRemainingAmount, row.expenseRemainingKnown),
    hint: row.expenseRemainingBasis || undefined,
  })
  items.push({ k: '最新预估支出', v: forecastMoney(row.expenseLatestAmount, row.expenseLatestKnown) })
  items.push({
    k: '支出偏差',
    v: forecastMoney(row.expenseDeviationAmount, row.expenseDeviationKnown),
    hint: '最新预估 − 原始预估',
  })
  if (show('expectedBalanceAmount')) {
    items.push({
      k: '预计结余',
      v: forecastMoney(row.expectedBalanceAmount, row.expectedBalanceKnown),
      hint: '最新预计收入 − 最新预计支出',
    })
  }
  if (show('confirmedBalanceAmount')) {
    items.push({
      k: '已确认结余',
      v: forecastMoney(row.confirmedBalanceAmount, row.confirmedBalanceKnown, '待确认'),
    })
  }
  if (show('resultStateText')) {
    items.push({
      k: '经营结果判定',
      v: row.resultStateText || '待确认',
      hint: row.resultState === 'settlement_missing' ? '结算缺失，不作确定亏损判定' : undefined,
    })
  }
  return items
}
