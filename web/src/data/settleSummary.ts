// 结算聚合数据层 (2026-12-18 刀; 契约 docs/api-contracts/settles.md §6):
// 读 GET /api/settleProjectSummary | /api/settleBizSummary?project=&month= (取 env.data.rows)。
// PM 响应无任何客户字段 (键不出现); 商务响应多客户结算金额/差额/客户明细。mock 轨由 SETTLE_APPLIES
// 同项目同月非草稿非已回退申请 + 本地 mock 客户结算 (未录 = 空) 派生, 两分支同构。
import { get } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'
import { lineTotal } from '@/biz/settle'
import { customerLineFinal } from '@/biz/settleCustomer'
import { cents, centsAdd, centsSub, centsSum } from '@/biz/money'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { isExcludedApplyState, isPendingApplyState, settlePayable } from '@/biz/settleStats'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, type Project } from '@/data/projects'
import { mockCustomerRecord } from '@/data/settleCustomerMock'
import { SETTLE_APPLIES, SETTLE_API_ON } from '@/data/settleStore'

export interface SettleSummarySupplierLine {
  sup: string
  supplierName: string
  applyCode: string
  type: string
  unit: string
  qty: number
  price: number
  amount: number
}

export interface SettleSummaryCustomerLine {
  type: string
  unit: string
  qty: number
  ar: number | ''
  amount: number
  remark: string
}

interface SettleSummaryStage {
  stage: string
  supplierAmount: number
  pendingAmount?: number
  supplierLines: SettleSummarySupplierLine[]
  customerAmount?: number | null
  diff?: number | null
  customerLines?: SettleSummaryCustomerLine[]
  sourceId?: string
  sourceLabel?: string
}

interface SettleSummaryGroup {
  customerStageId: string
  customerStageName: string
  supplierAmount: number
  pendingAmount?: number
  stages: SettleSummaryStage[]
  customerAmount?: number | null
  diff?: number | null
}

export interface SettleProjectSummary {
  project: string
  projectName: string
  month: string
  supplierTotal: number
  supplierPayable?: number
  pendingTotal?: number
  otherPayable?: number
  payable?: number
  groups: SettleSummaryGroup[]
}

export interface SettleSummaryStageBiz extends SettleSummaryStage {
  customerAmount: number | null
  diff: number | null
  customerLines: SettleSummaryCustomerLine[]
}

export interface SettleSummaryGroupBiz extends SettleSummaryGroup {
  customerAmount: number | null
  diff: number | null
  stages: SettleSummaryStageBiz[]
}

export interface SettleBizSummary extends SettleProjectSummary {
  customerEntered: boolean
  customerTotal: number | null
  diff: number | null
  receivable?: number | null
  dualDiff?: number | null
  balance?: number | null
  groups: SettleSummaryGroupBiz[]
}

export type SettleSummary = SettleProjectSummary | SettleBizSummary

interface StageAgg {
  stage: string
  supplierLines: SettleSummarySupplierLine[]
  customerLines: SettleSummaryCustomerLine[]
  pendingAmount: number
  firstSeen: number
}

interface GroupAgg {
  customerStageId: string
  customerStageName: string
  rank: number
  dictStageRank: Map<string, number>
  stageAggs: Map<string, StageAgg>
}

const UNCLASSIFIED = '未归类'

function mockProjectOf(project: string): Project | undefined {
  return PROJECTS.find((x: Project) => x.id === project)
}

/** mock 聚合: 项目当前客户环节定义 → 执行环节归组; 未归属落「未归类」; 无客户结算 = 未录入 */
function buildMockSummary(project: string, month: string, biz: boolean): SettleSummary {
  const p = mockProjectOf(project)
  const csIds = p?.customerStageIds?.length
    ? p.customerStageIds
    : (p?.customerStageId ? [p.customerStageId] : [])
  const stageToGroup = new Map<string, { csId: string, csName: string, rank: number, dictStageRank: number }>()
  const groupMeta = new Map<string, { name: string, rank: number, dictStages: string[] }>()
  csIds.forEach((csId, rank) => {
    const def = PRICING_CONFIG.customerStages.find((s) => s.id === csId)
    if (!def) return
    groupMeta.set(csId, { name: def.name, rank, dictStages: def.stages })
    def.stages.forEach((stage, si) => {
      if (!stageToGroup.has(stage)) stageToGroup.set(stage, { csId, csName: def.name, rank, dictStageRank: si })
    })
  })

  const buckets = new Map<string, GroupAgg>()
  let seenSeq = 0
  const bucketOf = (stage: string): GroupAgg => {
    const hit = stageToGroup.get(stage)
    const key = hit ? hit.csId : ''
    let bucket = buckets.get(key)
    if (!bucket) {
      bucket = {
        customerStageId: key,
        customerStageName: hit ? hit.csName : UNCLASSIFIED,
        rank: hit ? hit.rank : 1_000_000,
        dictStageRank: new Map(),
        stageAggs: new Map(),
      }
      buckets.set(key, bucket)
    }
    return bucket
  }
  const stageOf = (stage: string): StageAgg => {
    const bucket = bucketOf(stage)
    let agg = bucket.stageAggs.get(stage)
    if (!agg) {
      const dictRank = stageToGroup.get(stage)?.dictStageRank
      agg = { stage, supplierLines: [], customerLines: [], pendingAmount: 0, firstSeen: seenSeq++ }
      bucket.stageAggs.set(stage, agg)
      if (dictRank !== undefined && !bucket.dictStageRank.has(stage)) bucket.dictStageRank.set(stage, dictRank)
    }
    return agg
  }

  // 供应商应付 = 同项目同月「已结算」申请全部批次; 审批中(待商务/供应商/总经办/财务)单列待结算;
  // 草稿与已回退两边都不计。
  for (const a of SETTLE_APPLIES) {
    if (a.proj !== project || a.month !== month) continue
    if (isExcludedApplyState(a.state)) continue
    const pending = isPendingApplyState(a.state)
    for (const l of a.lines) {
      const agg = stageOf(l.stage)
      const amount = cents(lineTotal(l))
      if (pending) {
        agg.pendingAmount = centsAdd(agg.pendingAmount, amount)
        continue
      }
      if (a.state !== APPLY_STATES.done) continue
      agg.supplierLines.push({
        sup: a.sup,
        supplierName: a.supplierName || a.sup,
        applyCode: a.id,
        type: l.type,
        unit: l.unit,
        qty: Number(l.qty) || 0,
        price: l.price === '' ? 0 : Number(l.price) || 0,
        amount,
      })
    }
  }

  // 客户侧 = 同项目同月已保存快照, 按其明细执行环节归当前项目客户环节
  const record = mockCustomerRecord(project, month)
  const entered = !!record && record.exists
  if (record && record.exists) {
    for (const l of record.lines) {
      const agg = stageOf(l.stage)
      agg.customerLines.push({
        type: l.type,
        unit: l.unit,
        qty: Number(l.qty) || 0,
        ar: l.ar,
        amount: cents(l.finalAmount ?? customerLineFinal(l)),
        remark: l.remark,
      })
    }
  }

  const sortedBuckets = [...buckets.values()].sort((a, b) => a.rank - b.rank || a.customerStageId.localeCompare(b.customerStageId))
  let supplierTotal = 0
  let pendingTotal = 0
  let customerTotal = 0
  const groupRows: Array<{ group: GroupAgg, stages: StageAgg[], supplierAmount: number, pendingAmount: number, customerAmount: number }> = []
  for (const bucket of sortedBuckets) {
    const stages = [...bucket.stageAggs.values()].sort((a, b) => {
      const ra = bucket.dictStageRank.get(a.stage)
      const rb = bucket.dictStageRank.get(b.stage)
      if (ra !== undefined && rb !== undefined) return ra - rb
      if (ra !== undefined) return -1
      if (rb !== undefined) return 1
      return a.firstSeen - b.firstSeen
    })
    if (!stages.length) continue
    let gSupplier = 0
    let gPending = 0
    let gCustomer = 0
    for (const st of stages) {
      gSupplier = centsAdd(gSupplier, centsSum(st.supplierLines.map((l) => l.amount)))
      gPending = centsAdd(gPending, st.pendingAmount)
      gCustomer = centsAdd(gCustomer, centsSum(st.customerLines.map((l) => l.amount)))
    }
    gSupplier = cents(gSupplier)
    gPending = cents(gPending)
    gCustomer = cents(gCustomer)
    supplierTotal = centsAdd(supplierTotal, gSupplier)
    pendingTotal = centsAdd(pendingTotal, gPending)
    if (entered) customerTotal = centsAdd(customerTotal, gCustomer)
    groupRows.push({ group: bucket, stages, supplierAmount: gSupplier, pendingAmount: gPending, customerAmount: gCustomer })
  }

  const projectName = p?.name ?? project
  const otherPayable = 0
  const payable = settlePayable(supplierTotal, otherPayable)
  if (!biz) {
    return {
      project,
      projectName,
      month,
      supplierTotal,
      supplierPayable: supplierTotal,
      pendingTotal,
      otherPayable,
      payable,
      groups: groupRows.map(({ group, stages, supplierAmount, pendingAmount }) => ({
        customerStageId: group.customerStageId,
        customerStageName: group.customerStageName,
        supplierAmount,
        pendingAmount,
        stages: stages.map((st) => ({
          stage: st.stage,
          supplierAmount: centsSum(st.supplierLines.map((l) => l.amount)),
          pendingAmount: st.pendingAmount,
          supplierLines: st.supplierLines,
        })),
      })),
    }
  }

  const receivable = entered ? customerTotal : null
  const dualDiff = receivable === null ? null : centsSub(receivable, supplierTotal)
  const balance = receivable === null ? null : centsSub(receivable, payable)
  return {
    project,
    projectName,
    month,
    supplierTotal,
    supplierPayable: supplierTotal,
    pendingTotal,
    otherPayable,
    payable,
    customerEntered: entered,
    customerTotal: receivable,
    receivable,
    diff: dualDiff,
    dualDiff,
    balance,
    groups: groupRows.map(({ group, stages, supplierAmount, pendingAmount, customerAmount }) => ({
      customerStageId: group.customerStageId,
      customerStageName: group.customerStageName,
      supplierAmount,
      pendingAmount,
      customerAmount: entered ? customerAmount : null,
      diff: entered ? centsSub(customerAmount, supplierAmount) : null,
      stages: stages.map((st) => {
        const sSupplier = centsSum(st.supplierLines.map((l) => l.amount))
        const sCustomer = centsSum(st.customerLines.map((l) => l.amount))
        return {
          stage: st.stage,
          supplierAmount: sSupplier,
          pendingAmount: st.pendingAmount,
          supplierLines: st.supplierLines,
          customerAmount: entered ? sCustomer : null,
          diff: entered ? centsSub(sCustomer, sSupplier) : null,
          customerLines: entered ? st.customerLines : [],
        }
      }),
    })),
  }
}

function optNum(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function numOr(v: unknown, fallback = 0): number {
  return optNum(v) ?? fallback
}
function normSupplierLine(l: SettleSummarySupplierLine): SettleSummarySupplierLine {
  return { ...l, qty: numOr(l.qty), price: numOr(l.price), amount: numOr(l.amount) }
}
function normCustomerLine(l: SettleSummaryCustomerLine): SettleSummaryCustomerLine {
  const ar = l.ar as unknown
  return {
    ...l,
    qty: numOr(l.qty),
    ar: ar === '' || ar === null || ar === undefined ? '' : numOr(ar),
    amount: numOr(l.amount),
  }
}
function normStage<T extends SettleSummaryStage>(st: T): T {
  const out: SettleSummaryStage = {
    ...st,
    supplierAmount: numOr(st.supplierAmount),
    supplierLines: (Array.isArray(st.supplierLines) ? st.supplierLines : []).map(normSupplierLine),
  }
  if ('pendingAmount' in st) out.pendingAmount = numOr(st.pendingAmount)
  if ('customerAmount' in st) out.customerAmount = optNum(st.customerAmount)
  if ('diff' in st) out.diff = optNum(st.diff)
  if (Array.isArray(st.customerLines)) out.customerLines = st.customerLines.map(normCustomerLine)
  return out as T
}
function normalizeSummary<T extends SettleSummary>(raw: T): T {
  const groups = (Array.isArray(raw.groups) ? raw.groups : []).map((g) => {
    const out: SettleSummaryGroup = {
      ...g,
      supplierAmount: numOr(g.supplierAmount),
      stages: (Array.isArray(g.stages) ? g.stages : []).map(normStage),
    }
    if ('pendingAmount' in g) out.pendingAmount = numOr(g.pendingAmount)
    if ('customerAmount' in g) out.customerAmount = optNum(g.customerAmount)
    if ('diff' in g) out.diff = optNum(g.diff)
    return out
  })
  const out: SettleSummary = {
    ...raw,
    supplierTotal: numOr(raw.supplierTotal),
    supplierPayable: numOr(raw.supplierPayable ?? raw.supplierTotal),
    pendingTotal: numOr(raw.pendingTotal),
    otherPayable: numOr(raw.otherPayable),
    payable: numOr(raw.payable ?? raw.supplierTotal),
    groups,
  }
  if ('customerEntered' in raw) {
    const biz = out as SettleBizSummary
    const src = raw as SettleBizSummary
    biz.customerEntered = src.customerEntered === true
    biz.customerTotal = optNum(src.customerTotal)
    if ('receivable' in src) biz.receivable = optNum(src.receivable)
    biz.diff = optNum(src.diff)
    if ('dualDiff' in src) biz.dualDiff = optNum(src.dualDiff)
    if ('balance' in src) biz.balance = optNum(src.balance)
  }
  return out as T
}

/** 读聚合: 商务走 /settleBizSummary, PM 走 /settleProjectSummary; mock 轨本地派生 */
export async function readSettleSummary(
  project: string,
  month: string,
  biz: boolean,
): Promise<SettleSummary> {
  if (!SETTLE_API_ON) return buildMockSummary(project, month, biz)
  const path = biz ? '/settleBizSummary' : '/settleProjectSummary'
  const env = await get<Envelope<{ rows?: SettleSummary | null }>>(
    `${path}?project=${encodeURIComponent(project)}&month=${encodeURIComponent(month)}`,
  )
  const shell = unwrap(env, '读取结算聚合')
  if (!shell.rows) throw new Error('读取结算聚合失败')
  return normalizeSummary(shell.rows)
}
