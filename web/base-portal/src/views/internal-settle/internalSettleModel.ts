// 基地门户内部结算公共网格纯逻辑模型（08 号工单 / ADR 0015 & ADR 0031）
// - 按「项目 × 基地 × 自然月」归入同一张月单
// - 严格区分「基地核准量」与「个人超量值」，核算金额仅使用核准量 approvedQty
// - 带出当月经产量审批通过的参考完成量（approvedYieldRefQty）
// - 严禁进入外部开票池与对外付款池
import type { GridColumn, GridTone } from '../../components/gridModel'
import type { InternalSettleStatus } from '@/data/baseOperatingInternalSettle'

export const INTERNAL_SETTLE_STATUS_LABELS: Record<InternalSettleStatus, string> = {
  SETTLED: '已结算',
  SETTLED_ZERO: '已结算 0 元',
  UNSETTLED: '未结算',
}

export interface InternalSettleGridHeaderRow {
  id: string | null
  projectId: string
  projectCode: string
  projectName: string
  baseId: string
  baseName: string
  attributionMonth: string
  activeLineCount: number
  amountTotal: string
  approvedQtyTotal: number
  approvedYieldRefTotal: number
  personalOverrunTotal: number
  status: InternalSettleStatus
  statusText: string
  mountedCount: number
  canEdit: boolean
  /** 内部结算固定 false，严禁外部开票 */
  externalInvoice: false
  /** 内部结算固定 false，严禁对外付款 */
  externalPayment: false
}

export interface InternalSettleGridLineRow {
  id: string
  settlementId: string
  projectId: string
  projectCode: string
  baseId: string
  attributionMonth: string
  pricingDetailId: string
  comboText: string
  unit: string
  /** 当月经产量审批通过的基地参考完成量（不含个人超量） */
  approvedYieldRefQty: number
  /** 原日报参考量（兼容旧字段） */
  refDailyQty: number
  /** 基地核准量（唯一用于计价核算） */
  approvedQty: number
  /** 个人超量参考值（仅展示，严禁替代核准量） */
  personalOverrunQty: number
  unitPrice: string
  coef: number
  bonus: string
  lineAmount: string
  remark: string
}

export interface ApprovedYieldRefRow {
  projectId: string
  pricingDetailId: string
  ym: string
  approvedYieldQty: number
  approvedEntryCount: number
  employeeCount: number
  personalOverrunExcluded: boolean
}

export interface InternalSettleFilterState {
  baseId: string
  ym: string
  status: 'all' | InternalSettleStatus
  keyword: string
}

export interface InternalSettleFormInput {
  lineId?: string
  baseId: string
  currentBaseId: string
  projectCode: string
  attributionMonth: string
  pricingDetailId: string
  approvedQty: string
  unitPrice: string
  coef: number
  bonus: string
  reason: string
  externalInvoice?: boolean
  externalPayment?: boolean
}

const YM_RE = /^\d{4}-(0[1-9]|1[0-2])$/

/** 生成「项目 × 基地 × 自然月」唯一月单键 */
export function buildSettlementMonthKey(
  projectId: string,
  baseId: string,
  attributionMonth: string,
): string {
  return `${projectId}__${baseId}__${attributionMonth}`
}

/** 将明细行按「项目 × 基地 × 自然月」归组到同一张月单 */
export function groupSettlementLinesByMonth(
  lines: readonly InternalSettleGridLineRow[],
): Map<string, InternalSettleGridLineRow[]> {
  const map = new Map<string, InternalSettleGridLineRow[]>()
  for (const line of lines) {
    const key = buildSettlementMonthKey(line.projectId, line.baseId, line.attributionMonth)
    const bucket = map.get(key)
    if (bucket) bucket.push(line)
    else map.set(key, [line])
  }
  return map
}

function toCents(value: number): number {
  return Math.round(value * 100)
}

function formatCents(cents: number): string {
  return (cents / 100).toFixed(2)
}

function formatQty(value: number): string {
  if (!Number.isFinite(value)) return '0'
  if (Number.isInteger(value)) return String(value)
  return value.toFixed(2).replace(/\.?0+$/, '')
}

/** 按「核准量 × 单价 × (系数/100) + 奖惩」核算行金额（精确到分，绝不使用个人超量） */
export function calcInternalSettleLineAmount(input: {
  approvedQty: string | number
  unitPrice: string | number
  coef: number
  bonus: string | number
}): string {
  const qty = Number(input.approvedQty)
  const price = Number(input.unitPrice)
  const coef = Number(input.coef)
  const bonus = Number(input.bonus || 0)
  if (!Number.isFinite(qty) || !Number.isFinite(price) || !Number.isFinite(coef) || !Number.isFinite(bonus)) {
    return '0.00'
  }
  const rawCents = toCents((qty * price * coef) / 100 + bonus)
  return formatCents(rawCents)
}

/** 将当月经产量审批通过的参考完成量合并到结算明细（不覆盖 approvedQty 与 personalOverrunQty） */
export function mergeApprovedYieldRef(
  lines: readonly InternalSettleGridLineRow[],
  refs: readonly ApprovedYieldRefRow[],
): InternalSettleGridLineRow[] {
  const refMap = new Map<string, ApprovedYieldRefRow>()
  for (const ref of refs) {
    refMap.set(`${ref.projectId}__${ref.pricingDetailId}__${ref.ym}`, ref)
  }
  return lines.map((line) => {
    const hit = refMap.get(`${line.projectId}__${line.pricingDetailId}__${line.attributionMonth}`)
    if (!hit) return line
    return {
      ...line,
      approvedYieldRefQty: hit.approvedYieldQty,
    }
  })
}

/** 纯底色状态映射（严格无胶囊标签） */
export function resolveInternalSettleTone(status: InternalSettleStatus): GridTone {
  if (status === 'SETTLED') return 'ok'
  if (status === 'SETTLED_ZERO') return 'warn'
  return 'muted'
}

/** 内部结算月单列表筛选（强制按 baseId 隔离） */
export function filterInternalSettleHeaders(
  rows: readonly InternalSettleGridHeaderRow[],
  filter: InternalSettleFilterState,
): InternalSettleGridHeaderRow[] {
  const kw = filter.keyword.trim().toLowerCase()
  return rows.filter((row) => {
    if (filter.baseId && row.baseId !== filter.baseId) return false
    if (filter.ym && row.attributionMonth !== filter.ym) return false
    if (filter.status !== 'all' && row.status !== filter.status) return false
    if (kw) {
      const hay = `${row.projectCode} ${row.projectName} ${row.baseName}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
}

/** 居中新建/编辑月单弹窗校验（强制 baseId 隔离、禁止外部开票/付款、编辑必填原因） */
export function validateInternalSettleForm(
  input: InternalSettleFormInput,
  currentYm: string,
): string[] {
  const errors: string[] = []
  if (!input.baseId.trim()) {
    errors.push('请先选择基地')
  } else if (input.currentBaseId.trim() && input.baseId.trim() !== input.currentBaseId.trim()) {
    errors.push('禁止跨基地提交内部结算')
  }
  if (input.externalInvoice) {
    errors.push('内部结算禁止进入外部开票池')
  }
  if (input.externalPayment) {
    errors.push('内部结算禁止进入对外付款池')
  }
  if (!input.projectCode.trim()) {
    errors.push('请选择所属项目')
  }
  if (!YM_RE.test(input.attributionMonth.trim())) {
    errors.push('归属月格式须为 yyyy-MM')
  } else if (currentYm && input.attributionMonth.trim() > currentYm) {
    errors.push('不能录入未来月份的内部结算')
  }
  if (!input.pricingDetailId.trim()) {
    errors.push('请选择执行计价明细')
  }
  const qty = Number(input.approvedQty)
  if (!Number.isFinite(qty) || qty < 0) {
    errors.push('核准完成量须大于等于 0')
  }
  const price = Number(input.unitPrice)
  if (!Number.isFinite(price) || price < 0) {
    errors.push('执行结算单价须大于等于 0')
  }
  if (!Number.isInteger(input.coef) || input.coef < 0 || input.coef > 100) {
    errors.push('系数须为 0 至 100 的整数')
  }
  const bonus = Number(input.bonus || 0)
  if (!Number.isFinite(bonus)) {
    errors.push('奖惩金额须为合法数字')
  }
  if (input.lineId && !input.reason.trim()) {
    errors.push('编辑内部结算明细须填写原因')
  }
  return errors
}

function sumCentsBy<T>(rows: readonly T[], getter: (row: T) => string | number): string {
  const cents = rows.reduce((acc, row) => {
    const n = Number(getter(row))
    return Number.isFinite(n) ? acc + toCents(n) : acc
  }, 0)
  return formatCents(cents)
}

/** 内部结算月单主网格列定义（BasePortalGrid，支持底部合计行与纯底色无胶囊） */
export function buildInternalSettleHeaderColumns(): GridColumn<InternalSettleGridHeaderRow>[] {
  return [
    {
      key: 'projectName',
      label: '项目',
      minWidth: 180,
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计',
      valueGetter: (row) => (row.projectCode ? `${row.projectCode} · ${row.projectName}` : row.projectName),
    },
    {
      key: 'attributionMonth',
      label: '自然月',
      width: 96,
      align: 'center',
      mono: true,
    },
    {
      key: 'activeLineCount',
      label: '有效明细',
      width: 84,
      align: 'right',
      mono: true,
      sumTotal: true,
    },
    {
      key: 'approvedYieldRefTotal',
      label: '审批参考量',
      width: 100,
      align: 'right',
      mono: true,
      sumTotal: true,
      totalFormatter: (rows) => formatQty(rows.reduce((acc, r) => acc + r.approvedYieldRefTotal, 0)),
      titleGetter: () => '当月经产量审批通过的基地完成量（仅供参考，不含个人超量）',
    },
    {
      key: 'approvedQtyTotal',
      label: '基地核准量',
      width: 100,
      align: 'right',
      mono: true,
      sumTotal: true,
      totalFormatter: (rows) => formatQty(rows.reduce((acc, r) => acc + r.approvedQtyTotal, 0)),
      titleGetter: () => '实际用于内部结算核算的基地核准量',
    },
    {
      key: 'personalOverrunTotal',
      label: '个人超量值',
      width: 100,
      align: 'right',
      mono: true,
      sumTotal: true,
      totalFormatter: (rows) => formatQty(rows.reduce((acc, r) => acc + r.personalOverrunTotal, 0)),
      titleGetter: () => '个人超量仅作展示对比，不替代基地核准量',
    },
    {
      key: 'amountTotal',
      label: '内部基地成本(元)',
      width: 132,
      align: 'right',
      mono: true,
      sumTotal: true,
      totalFormatter: (rows) => sumCentsBy(rows, (r) => r.amountTotal),
      titleGetter: () => '保存即计入基地收入与项目内部基地成本，不进入外部开票与对外付款池',
    },
    {
      key: 'statusText',
      label: '状态',
      width: 104,
      align: 'center',
      sticky: 'right',
      stickyOffset: 0,
      cellTone: (row) => resolveInternalSettleTone(row.status),
    },
  ]
}

/** 内部结算明细子网格列定义（BasePortalGrid，支持底部合计行） */
export function buildInternalSettleLineColumns(): GridColumn<InternalSettleGridLineRow>[] {
  return [
    {
      key: 'comboText',
      label: '执行计价明细',
      minWidth: 180,
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计',
    },
    {
      key: 'unit',
      label: '单位',
      width: 68,
      align: 'center',
    },
    {
      key: 'approvedYieldRefQty',
      label: '审批参考量',
      width: 100,
      align: 'right',
      mono: true,
      sumTotal: true,
      totalFormatter: (rows) => formatQty(rows.reduce((acc, r) => acc + r.approvedYieldRefQty, 0)),
    },
    {
      key: 'approvedQty',
      label: '基地核准量',
      width: 100,
      align: 'right',
      mono: true,
      sumTotal: true,
      totalFormatter: (rows) => formatQty(rows.reduce((acc, r) => acc + r.approvedQty, 0)),
    },
    {
      key: 'personalOverrunQty',
      label: '个人超量',
      width: 90,
      align: 'right',
      mono: true,
      sumTotal: true,
      totalFormatter: (rows) => formatQty(rows.reduce((acc, r) => acc + r.personalOverrunQty, 0)),
    },
    {
      key: 'unitPrice',
      label: '单价(元)',
      width: 88,
      align: 'right',
      mono: true,
    },
    {
      key: 'coef',
      label: '系数(%)',
      width: 80,
      align: 'right',
      mono: true,
    },
    {
      key: 'bonus',
      label: '奖惩(元)',
      width: 90,
      align: 'right',
      mono: true,
      totalFormatter: (rows) => sumCentsBy(rows, (r) => r.bonus),
    },
    {
      key: 'lineAmount',
      label: '结算金额(元)',
      width: 112,
      align: 'right',
      mono: true,
      sticky: 'right',
      stickyOffset: 0,
      totalFormatter: (rows) => sumCentsBy(rows, (r) => r.lineAmount),
    },
  ]
}
