// 结算聚合纯规则 (2026-12-18 刀): 组头/执行环节行摊平 + 列模型 (商务/PM 两分支)。
// 只 import data 类型, 不取值 (A1)。
import { moneyDiff } from '@/biz/money'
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
  kind: 'group' | 'stage'
  groupId: string
  name: string
  stage: string
  supplierAmount: number
  customerAmount: number | null
  diff: number | null
  customerEntered: boolean
  supplierLines: SettleSummarySupplierLine[]
  customerLines: SettleSummaryCustomerLine[]
}

type SettleSummaryColKey = 'name' | 'customer' | 'supplier' | 'diff' | 'op'

export interface SettleSummaryCol {
  key: SettleSummaryColKey
  title: string
  num: boolean
}

/** 列模型: 商务 = 客户金额 + 供应商金额 + 差额; PM 无客户列 (客户结算金额/差额不出现) */
export function summaryColumns(biz: boolean): SettleSummaryCol[] {
  return [
    { key: 'name', title: '客户环节 / 执行环节', num: false },
    ...(biz
      ? [
          { key: 'customer' as const, title: '客户结算金额', num: true },
          { key: 'supplier' as const, title: '供应商结算金额', num: true },
          { key: 'diff' as const, title: '差额', num: true },
        ]
      : [{ key: 'supplier' as const, title: '供应商结算金额', num: true }]),
    { key: 'op', title: '操作', num: false },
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
    const gCustomer = !bg || !entered ? null : (typeof bg.customerAmount === 'number' ? bg.customerAmount : 0)
    const gDiff = !bg || !entered ? null : (typeof bg.diff === 'number' ? bg.diff : Number(moneyDiff(gCustomer, g.supplierAmount)))
    const gName = g.customerStageName || (g.customerStageId === '' ? '未归类' : g.customerStageId)
    const gKey = `g:${g.customerStageId}`
    out.push({
      key: gKey,
      kind: 'group',
      groupId: g.customerStageId,
      name: gName,
      stage: '',
      supplierAmount: Number(g.supplierAmount) || 0,
      customerAmount: gCustomer,
      diff: gDiff,
      customerEntered: entered,
      supplierLines: [],
      customerLines: [],
    })
    for (const st of g.stages) {
      const bst = bizData ? (st as SettleSummaryStageBiz) : null
      const sCustomer = !bst || !entered ? null : (typeof bst.customerAmount === 'number' ? bst.customerAmount : 0)
      const sDiff = !bst || !entered ? null : (typeof bst.diff === 'number' ? bst.diff : Number(moneyDiff(sCustomer, st.supplierAmount)))
      out.push({
        key: `s:${g.customerStageId}:${st.stage}`,
        kind: 'stage',
        groupId: g.customerStageId,
        name: st.stage || '—',
        stage: st.stage,
        supplierAmount: Number(st.supplierAmount) || 0,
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
