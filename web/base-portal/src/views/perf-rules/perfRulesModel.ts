// 基地门户「绩效规则列表」纯逻辑模型（07 号工单 / ADR 0031）：
// - 挂在「基地 × 执行计价明细」维度，支持推迟补入与批量维护；
// - 零产量不计绩效；有产量计基础绩效 + 超保底超额单价；
// - 保存后仅自动重算未封账月份，历史已封账月份保持只读快照。
import type { GridColumn, GridTone } from '../../components/gridModel'

export type PerfRuleCycleType = 'DAILY' | 'MONTHLY'

export interface PerfRuleItem {
  id: string
  pricingDetailId: string
  projectId: string
  projectCode: string
  projectName: string
  pricingDetailLabel: string
  unit: string
  cycleType: PerfRuleCycleType
  floorQty: number
  basePerf: number
  overUnitPrice: number
  configured: boolean
  deferred: boolean
  version: number
  updatedByName: string
  updatedAt: string
}

export interface PerfRuleDraft {
  pricingDetailId: string
  cycleType: PerfRuleCycleType
  floorQty: number
  basePerf: number
  overUnitPrice: number
  reason?: string
}

export interface PerfRuleFilter {
  status?: 'all' | 'configured' | 'deferred'
  cycleType?: 'all' | PerfRuleCycleType
  projectId?: string
  kw?: string
}

function round2(n: number): number {
  return Math.round((n + Number.EPSILON) * 100) / 100
}

/**
 * 计算单条「基地 × 执行计价明细」下的绩效金额：
 * - 未配置或推迟补入：0
 * - 零产量（<= 0）：不计绩效（0）
 * - 有产量（> 0）：基础绩效 + max(0, yieldQty - floorQty) * overUnitPrice
 */
export function calcPerfAmount(rule: PerfRuleItem | undefined, yieldQty: number): number {
  if (!rule || !rule.configured) return 0
  if (!Number.isFinite(yieldQty) || yieldQty <= 0) return 0
  const overQty = Math.max(0, yieldQty - Math.max(0, rule.floorQty))
  const total = Math.max(0, rule.basePerf) + overQty * Math.max(0, rule.overUnitPrice)
  return round2(total)
}

/** 校验单条绩效规则草稿参数 */
export function validatePerfRuleDraft(draft: PerfRuleDraft): string {
  if (!draft.pricingDetailId || !draft.pricingDetailId.trim()) {
    return '缺少执行计价明细标识'
  }
  if (draft.cycleType !== 'DAILY' && draft.cycleType !== 'MONTHLY') {
    return '核算周期仅支持按日（DAILY）或按月（MONTHLY）'
  }
  if (!Number.isFinite(draft.floorQty) || draft.floorQty < 0) {
    return '保底产量须为大于等于 0 的数值'
  }
  if (!Number.isFinite(draft.basePerf) || draft.basePerf < 0) {
    return '基础绩效须为大于等于 0 的数值'
  }
  if (!Number.isFinite(draft.overUnitPrice) || draft.overUnitPrice < 0) {
    return '超额单价须为大于等于 0 的数值'
  }
  return ''
}

/** 批量应用绩效规则更新（含推迟补入项补配，自动递增版本号） */
export function applyBatchPerfRuleUpdates(
  rules: readonly PerfRuleItem[],
  drafts: readonly PerfRuleDraft[],
  operatorName = '当前管理员',
  nowIso = new Date().toISOString().slice(0, 19),
): PerfRuleItem[] {
  const draftMap = new Map<string, PerfRuleDraft>()
  for (const d of drafts) {
    const err = validatePerfRuleDraft(d)
    if (err) throw new Error(err)
    draftMap.set(d.pricingDetailId, d)
  }

  return rules.map((rule) => {
    const draft = draftMap.get(rule.pricingDetailId)
    if (!draft) return rule
    return {
      ...rule,
      cycleType: draft.cycleType,
      floorQty: draft.floorQty,
      basePerf: draft.basePerf,
      overUnitPrice: draft.overUnitPrice,
      configured: true,
      deferred: false,
      version: rule.version + 1,
      updatedByName: operatorName,
      updatedAt: nowIso,
    }
  })
}

export interface RecalcPayrollTarget {
  userId: string
  baseSalary: number
  perfAmount: number
  attendanceDeduct: number
  subsidyOrPenalty: number
  grossPay: number
  netPay: number
  approvedYieldQty: number
}

export interface YieldMonthlyRecordRef {
  userId: string
  pricingDetailId: string
  approvedYieldQty: number
}

/**
 * 绩效规则更新后自动重算：
 * - 仅重算未封账月份（isSealed === false）；
 * - 历史已封账月份（isSealed === true）严格保持原快照只读不重算。
 */
export function recalculateUnsealedMonthPerf<T extends RecalcPayrollTarget>(
  rows: readonly T[],
  rules: readonly PerfRuleItem[],
  yieldRecords: readonly YieldMonthlyRecordRef[],
  isSealed: boolean,
): T[] {
  if (isSealed) {
    return rows.map((row) => ({ ...row }))
  }

  const ruleMap = new Map<string, PerfRuleItem>()
  for (const rule of rules) {
    ruleMap.set(rule.pricingDetailId, rule)
  }

  const byUser = new Map<string, YieldMonthlyRecordRef[]>()
  for (const rec of yieldRecords) {
    const list = byUser.get(rec.userId) ?? []
    list.push(rec)
    byUser.set(rec.userId, list)
  }

  return rows.map((row) => {
    const userYields = byUser.get(row.userId) ?? []
    if (userYields.length === 0) return { ...row }

    let totalQty = 0
    let totalPerf = 0
    for (const rec of userYields) {
      if (rec.approvedYieldQty > 0) {
        totalQty += rec.approvedYieldQty
      }
      totalPerf += calcPerfAmount(ruleMap.get(rec.pricingDetailId), rec.approvedYieldQty)
    }
    const perfAmount = round2(totalPerf)
    const grossPay = round2(row.baseSalary + perfAmount + row.subsidyOrPenalty)
    const netPay = round2(Math.max(0, grossPay - row.attendanceDeduct))
    return {
      ...row,
      approvedYieldQty: round2(totalQty),
      perfAmount,
      grossPay,
      netPay,
    }
  })
}

export function ruleStatusText(rule: PerfRuleItem): string {
  if (rule.configured) return '已配置'
  return rule.deferred ? '推迟补入' : '未配置'
}

export function ruleStatusTone(rule: PerfRuleItem): GridTone {
  if (rule.configured) return 'ok'
  return 'warn'
}

export function filterPerfRules(
  rules: readonly PerfRuleItem[],
  filter: PerfRuleFilter,
): PerfRuleItem[] {
  const kw = (filter.kw ?? '').trim().toLowerCase()
  return rules.filter((r) => {
    if (filter.status === 'configured' && !r.configured) return false
    if (filter.status === 'deferred' && r.configured) return false
    if (filter.cycleType && filter.cycleType !== 'all' && r.cycleType !== filter.cycleType) {
      return false
    }
    if (filter.projectId && filter.projectId !== 'all' && r.projectId !== filter.projectId) {
      return false
    }
    if (kw) {
      const hay = `${r.projectCode} ${r.projectName} ${r.pricingDetailLabel} ${r.unit}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
}

export function buildPerfRulesColumns(): GridColumn<PerfRuleItem>[] {
  return [
    {
      key: 'projectName',
      label: '所属项目',
      width: 190,
      sticky: 'left',
      stickyOffset: 0,
      valueGetter: (r) => `${r.projectName}`,
      titleGetter: (r) => `${r.projectCode} · ${r.projectName}`,
    },
    {
      key: 'pricingDetailLabel',
      label: '执行计价明细',
      minWidth: 160,
    },
    {
      key: 'unit',
      label: '单位',
      width: 68,
      align: 'center',
    },
    {
      key: 'cycleType',
      label: '核算周期',
      width: 88,
      align: 'center',
      valueGetter: (r) => (r.cycleType === 'DAILY' ? '按日' : '按月'),
    },
    {
      key: 'floorQty',
      label: '保底产量 (t)',
      width: 110,
      align: 'right',
      mono: true,
    },
    {
      key: 'basePerf',
      label: '基础绩效 (元)',
      width: 120,
      align: 'right',
      mono: true,
      valueGetter: (r) => r.basePerf.toFixed(2),
    },
    {
      key: 'overUnitPrice',
      label: '超额单价 (元)',
      width: 120,
      align: 'right',
      mono: true,
      valueGetter: (r) => r.overUnitPrice.toFixed(4).replace(/\.?0+$/, '') || '0',
    },
    {
      key: 'version',
      label: '版本',
      width: 68,
      align: 'center',
      mono: true,
      valueGetter: (r) => `v${r.version}`,
    },
    {
      key: 'updatedByName',
      label: '最近维护人',
      width: 100,
      valueGetter: (r) => r.updatedByName || '—',
    },
    {
      key: 'statusText',
      label: '配置状态',
      width: 100,
      align: 'center',
      sticky: 'right',
      stickyOffset: 0,
      valueGetter: (r) => ruleStatusText(r),
      cellTone: (r) => ruleStatusTone(r),
    },
  ]
}
