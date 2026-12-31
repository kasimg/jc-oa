// 结算聚合纯规则 (2026-12-18 刀; 2026-12-30 拆分已结算/待结算/含待结算合计防歧义):
// 组头/执行环节行摊平 + 列模型 (商务/PM 两分支)。只 import data 类型, 不取值 (A1)。
import { centsAdd, centsSum, moneyDiff } from '@/biz/money'
import type {
  SettleBizSummary,
  SettleProjectSummary,
  SettleSummary,
  SettleSummaryCustomerLine,
  SettleSummaryGroupBiz,
  SettleSummaryStageBiz,
  SettleSummarySupplierLine,
} from '@/data/settleSummary'

export interface SettleSummaryRow {
  key: string
  kind: 'group' | 'source' | 'stage'
  groupId: string
  sourceId: string
  sourceLabel: string
  name: string
  stage: string
  supplierAmount: number
  pendingAmount: number
  supplierAllAmount: number
  customerAmount: number | null
  diff: number | null
  customerEntered: boolean
  supplierLines: SettleSummarySupplierLine[]
  customerLines: SettleSummaryCustomerLine[]
}

export type SettleSummaryColKey = 'name' | 'customer' | 'supplier' | 'pending' | 'supplierAll' | 'diff' | 'op'

export interface SettleSummaryCol {
  key: SettleSummaryColKey
  title: string
  num: boolean
}

/** 列模型: 拆开「供应商已结算（应付）」「待结算（审批中）」「含待结算合计」，消除原「供应商合计」只算已结算的歧义 */
export function summaryColumns(biz: boolean): SettleSummaryCol[] {
  const supplierCols: SettleSummaryCol[] = [
    { key: 'supplier', title: '已结算（应付）', num: true },
    { key: 'pending', title: '待结算（审批中）', num: true },
    { key: 'supplierAll', title: '含待结算合计', num: true },
  ]
  return [
    { key: 'name', title: '客户环节 / 执行环节', num: false },
    ...(biz
      ? [
          { key: 'customer' as const, title: '客户结算（应收）', num: true },
          ...supplierCols,
          { key: 'diff' as const, title: '双侧差额（应收−已结算）', num: true },
        ]
      : supplierCols),
    { key: 'op', title: '明细', num: false },
  ]
}

/** 响应是否含客户侧字段 (商务读口) */
export function hasCustomerSide(s: SettleSummary | SettleProjectSummary): s is SettleBizSummary {
  return 'customerEntered' in s
}

/** 聚合响应 → 组头行 + 执行环节行 (组头在前, 组内执行环节按服务端序) */
export function summaryRowsOf(summary: SettleSummary | SettleProjectSummary, biz: boolean): SettleSummaryRow[] {
  const bizData = biz && hasCustomerSide(summary) ? summary : null
  const entered = bizData?.customerEntered === true
  const out: SettleSummaryRow[] = []
  for (const g of summary.groups) {
    const bg = bizData ? (g as SettleSummaryGroupBiz) : null
    const gSupplier = Number(g.supplierAmount) || 0
    const gPending = Number(g.pendingAmount) || 0
    const gCustomer = !bg || !entered ? null : (typeof bg.customerAmount === 'number' ? bg.customerAmount : 0)
    const gDiff = !bg || !entered ? null : (typeof bg.diff === 'number' ? bg.diff : Number(moneyDiff(gCustomer, gSupplier)))
    const gName = g.customerStageName || (g.customerStageId === '' ? '未归类' : g.customerStageId)
    const gKey = `g:${g.customerStageId}`
    out.push({
      key: gKey,
      kind: 'group',
      groupId: g.customerStageId,
      sourceId: '',
      sourceLabel: '',
      name: gName,
      stage: '',
      supplierAmount: gSupplier,
      pendingAmount: gPending,
      supplierAllAmount: centsAdd(gSupplier, gPending),
      customerAmount: gCustomer,
      diff: gDiff,
      customerEntered: entered,
      supplierLines: [],
      customerLines: [],
    })
    // 同组内按来源聚合小计: 同一 sourceId 下有多个执行环节时先输出一行来源小计
    const sourceCounts = new Map<string, number>()
    for (const st of g.stages) {
      if (st.sourceId) sourceCounts.set(st.sourceId, (sourceCounts.get(st.sourceId) ?? 0) + 1)
    }
    const emittedSource = new Set<string>()
    for (const st of g.stages) {
      const sourceId = st.sourceId ?? ''
      const sourceLabel = st.sourceLabel ?? ''
      if (sourceId && (sourceCounts.get(sourceId) ?? 0) > 1 && !emittedSource.has(sourceId)) {
        emittedSource.add(sourceId)
        const peers = g.stages.filter((x) => x.sourceId === sourceId)
        const srcSup = centsSum(peers.map((x) => Number(x.supplierAmount) || 0))
        const srcPend = centsSum(peers.map((x) => Number(x.pendingAmount) || 0))
        const srcCust = !bizData || !entered
          ? null
          : centsSum(peers.map((x) => Number((x as SettleSummaryStageBiz).customerAmount) || 0))
        out.push({
          key: `src:${g.customerStageId}:${sourceId}`,
          kind: 'source',
          groupId: g.customerStageId,
          sourceId,
          sourceLabel,
          name: sourceLabel || sourceId,
          stage: '',
          supplierAmount: srcSup,
          pendingAmount: srcPend,
          supplierAllAmount: centsAdd(srcSup, srcPend),
          customerAmount: srcCust,
          diff: srcCust === null ? null : Number(moneyDiff(srcCust, srcSup)),
          customerEntered: entered,
          supplierLines: [],
          customerLines: [],
        })
      }
      const bst = bizData ? (st as SettleSummaryStageBiz) : null
      const sSupplier = Number(st.supplierAmount) || 0
      const sPending = Number(st.pendingAmount) || 0
      const sCustomer = !bst || !entered ? null : (typeof bst.customerAmount === 'number' ? bst.customerAmount : 0)
      const sDiff = !bst || !entered ? null : (typeof bst.diff === 'number' ? bst.diff : Number(moneyDiff(sCustomer, sSupplier)))
      out.push({
        key: `s:${g.customerStageId}:${sourceId}:${st.stage}`,
        kind: 'stage',
        groupId: g.customerStageId,
        sourceId,
        sourceLabel,
        name: st.stage || '—',
        stage: st.stage,
        supplierAmount: sSupplier,
        pendingAmount: sPending,
        supplierAllAmount: centsAdd(sSupplier, sPending),
        customerAmount: sCustomer,
        diff: sDiff,
        customerEntered: entered,
        supplierLines: Array.isArray(st.supplierLines) ? st.supplierLines : [],
        customerLines: bst && entered && Array.isArray(bst.customerLines) ? bst.customerLines : [],
      })
    }
  }
  return out
}
