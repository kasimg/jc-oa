// 基地门户「基地支出」与「经营台账」纯逻辑与校验模型（09 号工单，承接 ADR-0015 / ADR-0031）：
// - 支出分类严格固定 10 项（门户不支持自定义审批链或分类）
// - 「发起支出审批」严格排除「自营工资支出」（仅由月度计薪单/发薪批自动归集），保留其余 9 项（含「常规工资支出」）
// - 「第二条线微调」开放全部 10 项分类，按「基地 × 归属月 × 支出分类」追加带符号金额与必填原因
// - 严格双线隔离：经营最终统计口径 = 财务审批/归集原值 + 第二条线微调合计，绝不改写原单审批金额或实付流水
import type { GridColumn, GridTone } from '../../components/gridModel'

export const SELF_OPERATED_PAYROLL_CATEGORY = '自营工资支出'
export const REGULAR_PAYROLL_CATEGORY = '常规工资支出'

export const FIXED_EXPENSE_CATEGORIES = [
  '自营工资支出',
  '常规工资支出',
  '社保费用',
  '人力服务费',
  '办公消耗品',
  '水电费',
  '房租',
  '其他',
  '税费',
  '技术服务费',
] as const

export type FixedExpenseCategory = (typeof FIXED_EXPENSE_CATEGORIES)[number]

/** 「发起支出审批」允许选择的 9 项分类（严格排除自营工资支出，包含常规工资支出） */
export const APPROVAL_ALLOWED_CATEGORIES: readonly FixedExpenseCategory[] =
  FIXED_EXPENSE_CATEGORIES.filter((c) => c !== SELF_OPERATED_PAYROLL_CATEGORY)

/** 「第二条线微调」允许选择的全部 10 项分类 */
export const ADJUSTMENT_ALLOWED_CATEGORIES: readonly FixedExpenseCategory[] =
  FIXED_EXPENSE_CATEGORIES

const FIXED_CATEGORY_SET = new Set<string>(FIXED_EXPENSE_CATEGORIES)
const MONTH_REGEX = /^\d{4}-(0[1-9]|1[0-2])$/
const DATE_REGEX = /^\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/

export function isSelfOperatedPayrollCategory(categoryName: string): boolean {
  return categoryName.trim() === SELF_OPERATED_PAYROLL_CATEGORY
}

export function isFixedExpenseCategory(categoryName: string): boolean {
  return FIXED_CATEGORY_SET.has(categoryName.trim())
}

export interface ExpenseApprovalSubmitDraft {
  baseId: string
  categoryName: string
  amount: string
  occurredOn: string
  attributionMonth: string
  reason: string
  payerEntity?: string
  payeeName?: string
  payeeBank?: string
  payeeAccount?: string
}

export interface AdjustmentDraft {
  baseId: string
  attributionMonth: string
  categoryName: string
  amount: string
  reason: string
}

export interface ValidationResult {
  ok: boolean
  errors: string[]
}

function roundMoney(value: number): number {
  if (!Number.isFinite(value)) return 0
  return Math.round(value * 100) / 100
}

export function formatMoney(value: number): string {
  const n = roundMoney(value)
  return n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

export function formatSignedMoney(value: number): string {
  const n = roundMoney(value)
  if (n > 0) return `+${formatMoney(n)}`
  return formatMoney(n)
}

/** 校验「发起支出审批」提交草稿 */
export function validateExpenseApprovalSubmit(draft: ExpenseApprovalSubmitDraft): ValidationResult {
  const errors: string[] = []
  const category = draft.categoryName.trim()
  const month = draft.attributionMonth.trim()
  const occurredOn = draft.occurredOn.trim()
  const reason = draft.reason.trim()
  const amountNum = Number(draft.amount)

  if (!draft.baseId.trim()) {
    errors.push('请先选择所属基地')
  }
  if (!category) {
    errors.push('请选择支出分类')
  } else if (isSelfOperatedPayrollCategory(category)) {
    errors.push('「自营工资支出」仅由月度计薪单/发薪批自动归集，禁止手动发起审批')
  } else if (!isFixedExpenseCategory(category)) {
    errors.push('支出分类必须属于固定 10 项范围，门户不支持自定义支出分类')
  }
  if (!Number.isFinite(amountNum) || amountNum <= 0) {
    errors.push('审批金额必须大于 0')
  }
  if (!DATE_REGEX.test(occurredOn)) {
    errors.push('发生日期格式须为 yyyy-MM-dd')
  }
  if (!MONTH_REGEX.test(month)) {
    errors.push('归属月格式须为 yyyy-MM')
  }
  if (!reason) {
    errors.push('请填写支出事由')
  }
  return { ok: errors.length === 0, errors }
}

/** 校验「第二条线微调」提交草稿 */
export function validateAdjustmentDraft(draft: AdjustmentDraft): ValidationResult {
  const errors: string[] = []
  const category = draft.categoryName.trim()
  const month = draft.attributionMonth.trim()
  const reason = draft.reason.trim()
  const amountNum = Number(draft.amount)

  if (!draft.baseId.trim()) {
    errors.push('请先选择所属基地')
  }
  if (!MONTH_REGEX.test(month)) {
    errors.push('归属月格式须为 yyyy-MM')
  }
  if (!category || !isFixedExpenseCategory(category)) {
    errors.push('微调分类必须属于固定 10 项支出分类')
  }
  if (!Number.isFinite(amountNum) || amountNum === 0) {
    errors.push('微调金额须为非 0 的正数或负数')
  }
  if (!reason) {
    errors.push('请填写第二条线微调原因（必填）')
  }
  return { ok: errors.length === 0, errors }
}

export interface PortalExpenseItem {
  id: string
  code: string
  baseId: string
  baseName: string
  categoryName: string
  needPayment: boolean
  modeText: string
  amount: number
  netPaid: number
  diffAmount: number
  attributionMonth: string
  occurredOn: string
  reason: string
  statusText: string
  voided: boolean
  adjustmentSum: number
  operatingFinalAmount: number
}

export interface PortalAdjustmentItem {
  id: string
  baseId: string
  baseName: string
  attributionMonth: string
  categoryName: string
  amount: number
  reason: string
  operatorName: string
  createdAt: string
}

export type ExpenseSourceLine = 'PAYROLL_AUTO' | 'APPROVAL_OR_FILING'

export interface DualLineSummaryRow {
  categoryName: FixedExpenseCategory
  sourceLine: ExpenseSourceLine
  sourceLineText: string
  recordCount: number
  financialTotal: number
  actualPaidTotal: number
  adjustmentCount: number
  adjustmentTotal: number
  operatingFinalTotal: number
  canSubmitApproval: boolean
}

export interface DualLineSummaryTotals {
  recordCount: number
  financialTotal: number
  actualPaidTotal: number
  adjustmentCount: number
  adjustmentTotal: number
  operatingFinalTotal: number
}

export interface DualLineSummaryResult {
  rows: DualLineSummaryRow[]
  totals: DualLineSummaryTotals
}

/**
 * 按固定 10 项支出分类聚合双线口径：
 * - 自营工资支出：财务归集值取月度计薪单/发薪批汇总值 payrollAggregatedTotal
 * - 其余 9 项：财务审批/实付原值取未作废支出单金额合计（绝不被微调层修改）
 * - 第二条线微调合计：按分类累加 append-only 微调记录
 * - 经营最终统计口径 = 财务原值/归集值 + 第二条线微调合计
 */
export function summarizeExpenseDualLine(
  expenses: readonly PortalExpenseItem[],
  adjustments: readonly PortalAdjustmentItem[],
  payrollAggregatedTotal = 0,
): DualLineSummaryResult {
  const rows: DualLineSummaryRow[] = FIXED_EXPENSE_CATEGORIES.map((categoryName) => {
    const isSelfPayroll = isSelfOperatedPayrollCategory(categoryName)
    const activeExps = expenses.filter((e) => !e.voided && e.categoryName === categoryName)
    const catAdjs = adjustments.filter((a) => a.categoryName === categoryName)

    const financialTotal = isSelfPayroll
      ? roundMoney(payrollAggregatedTotal)
      : roundMoney(activeExps.reduce((sum, e) => sum + e.amount, 0))
    const actualPaidTotal = isSelfPayroll
      ? roundMoney(payrollAggregatedTotal)
      : roundMoney(activeExps.reduce((sum, e) => sum + e.netPaid, 0))
    const adjustmentTotal = roundMoney(catAdjs.reduce((sum, a) => sum + a.amount, 0))
    const operatingFinalTotal = roundMoney(financialTotal + adjustmentTotal)

    return {
      categoryName,
      sourceLine: isSelfPayroll ? 'PAYROLL_AUTO' : 'APPROVAL_OR_FILING',
      sourceLineText: isSelfPayroll ? '计薪单自动归集' : '审批/备案线',
      recordCount: isSelfPayroll ? (financialTotal > 0 ? 1 : 0) : activeExps.length,
      financialTotal,
      actualPaidTotal,
      adjustmentCount: catAdjs.length,
      adjustmentTotal,
      operatingFinalTotal,
      canSubmitApproval: !isSelfPayroll,
    }
  })

  const totals: DualLineSummaryTotals = rows.reduce<DualLineSummaryTotals>(
    (acc, row) => ({
      recordCount: acc.recordCount + row.recordCount,
      financialTotal: roundMoney(acc.financialTotal + row.financialTotal),
      actualPaidTotal: roundMoney(acc.actualPaidTotal + row.actualPaidTotal),
      adjustmentCount: acc.adjustmentCount + row.adjustmentCount,
      adjustmentTotal: roundMoney(acc.adjustmentTotal + row.adjustmentTotal),
      operatingFinalTotal: roundMoney(acc.operatingFinalTotal + row.operatingFinalTotal),
    }),
    {
      recordCount: 0,
      financialTotal: 0,
      actualPaidTotal: 0,
      adjustmentCount: 0,
      adjustmentTotal: 0,
      operatingFinalTotal: 0,
    },
  )

  return { rows, totals }
}

export interface ExpenseListFilter {
  categoryName?: string
  kw?: string
  onlyActive?: boolean
}

export function filterExpenseRows(
  rows: readonly PortalExpenseItem[],
  filter: ExpenseListFilter,
): PortalExpenseItem[] {
  const kw = (filter.kw ?? '').trim().toLowerCase()
  const cat = (filter.categoryName ?? '').trim()
  return rows.filter((row) => {
    if (filter.onlyActive && row.voided) return false
    if (cat && cat !== 'all' && row.categoryName !== cat) return false
    if (kw) {
      const hay = `${row.code} ${row.categoryName} ${row.reason} ${row.statusText}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
}

export interface LedgerSummaryFilter {
  categoryName?: string
  kw?: string
  onlyAdjusted?: boolean
  sourceLine?: 'all' | ExpenseSourceLine
}

export function filterLedgerSummaryRows(
  rows: readonly DualLineSummaryRow[],
  filter: LedgerSummaryFilter,
): DualLineSummaryRow[] {
  const kw = (filter.kw ?? '').trim().toLowerCase()
  const cat = (filter.categoryName ?? '').trim()
  const sourceLine = filter.sourceLine ?? 'all'
  return rows.filter((row) => {
    if (cat && cat !== 'all' && row.categoryName !== cat) return false
    if (sourceLine !== 'all' && row.sourceLine !== sourceLine) return false
    if (filter.onlyAdjusted && row.adjustmentCount === 0) return false
    if (kw) {
      const hay = `${row.categoryName} ${row.sourceLineText}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
}

function moneyTone(value: number): GridTone {
  if (value > 0) return 'ok'
  if (value < 0) return 'warn'
  return 'none'
}

/** 「基地支出」公共网格列定义（多级表头、底部合计、纯底色无胶囊） */
export function buildExpenseGridColumns(): GridColumn<PortalExpenseItem>[] {
  return [
    {
      key: 'code',
      label: '单号',
      width: 132,
      sticky: 'left',
      stickyOffset: 0,
      mono: true,
      totalLabel: '合计',
    },
    {
      key: 'categoryName',
      label: '支出分类',
      width: 120,
      sticky: 'left',
      stickyOffset: 132,
    },
    {
      key: 'attributionMonth',
      label: '归属月',
      width: 96,
      align: 'center',
      mono: true,
    },
    {
      key: 'modeText',
      label: '录入线',
      width: 108,
      align: 'center',
    },
    {
      key: 'financialGroup',
      label: '财务审批 / 实付口径（原值冻结）',
      children: [
        {
          key: 'amount',
          label: '审批/登记额',
          width: 120,
          align: 'right',
          mono: true,
          sumTotal: true,
          valueGetter: (r) => (r.voided ? 0 : r.amount),
        },
        {
          key: 'netPaid',
          label: '累计净实付',
          width: 120,
          align: 'right',
          mono: true,
          sumTotal: true,
          valueGetter: (r) => (r.voided ? 0 : r.netPaid),
        },
      ],
    },
    {
      key: 'statusText',
      label: '状态',
      width: 92,
      align: 'center',
      cellTone: (r) => (r.voided ? 'muted' : r.statusText === '已对平' ? 'ok' : r.statusText === '少付' || r.statusText === '多付' ? 'warn' : 'info'),
    },
    {
      key: 'occurredOn',
      label: '发生日期',
      width: 108,
      align: 'center',
      mono: true,
    },
    {
      key: 'reason',
      label: '事由说明',
      minWidth: 200,
    },
  ]
}

/** 「经营台账」10 项分类双线汇总公共网格列定义（并列财务原值/微调层/经营最终口径，底部合计） */
export function buildOperatingLedgerGridColumns(): GridColumn<DualLineSummaryRow>[] {
  return [
    {
      key: 'categoryName',
      label: '固定支出分类（10项）',
      width: 140,
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计',
    },
    {
      key: 'sourceLineText',
      label: '归集来源',
      width: 124,
      align: 'center',
      cellTone: (r) => (r.sourceLine === 'PAYROLL_AUTO' ? 'info' : 'none'),
    },
    {
      key: 'line1',
      label: '财务线（原值 / 计薪归集）',
      children: [
        {
          key: 'financialTotal',
          label: '审批/归集口径',
          width: 136,
          align: 'right',
          mono: true,
          sumTotal: true,
        },
        {
          key: 'actualPaidTotal',
          label: '累计实付',
          width: 128,
          align: 'right',
          mono: true,
          sumTotal: true,
        },
      ],
    },
    {
      key: 'line2',
      label: '第二条线（微调层，append-only）',
      children: [
        {
          key: 'adjustmentCount',
          label: '微调笔数',
          width: 88,
          align: 'right',
          mono: true,
          sumTotal: true,
        },
        {
          key: 'adjustmentTotal',
          label: '微调合计',
          width: 128,
          align: 'right',
          mono: true,
          sumTotal: true,
          cellTone: (r) => moneyTone(r.adjustmentTotal),
        },
      ],
    },
    {
      key: 'operatingFinalTotal',
      label: '经营最终统计口径',
      width: 152,
      align: 'right',
      mono: true,
      sticky: 'right',
      stickyOffset: 0,
      sumTotal: true,
      cellTone: (r) => (r.operatingFinalTotal > 0 ? 'accent' : 'none'),
    },
  ]
}

/** 微调记录追溯网格列定义 */
export function buildAdjustmentTraceGridColumns(): GridColumn<PortalAdjustmentItem>[] {
  return [
    {
      key: 'attributionMonth',
      label: '归属月',
      width: 96,
      align: 'center',
      mono: true,
      totalLabel: '合计',
    },
    {
      key: 'categoryName',
      label: '支出分类',
      width: 124,
    },
    {
      key: 'amount',
      label: '微调金额（±）',
      width: 128,
      align: 'right',
      mono: true,
      sumTotal: true,
      cellTone: (r) => moneyTone(r.amount),
    },
    {
      key: 'reason',
      label: '调整原因（必填留痕）',
      minWidth: 220,
    },
    {
      key: 'operatorName',
      label: '操作人',
      width: 100,
      align: 'center',
    },
    {
      key: 'createdAt',
      label: '录入时间',
      width: 164,
      align: 'center',
      mono: true,
    },
  ]
}
