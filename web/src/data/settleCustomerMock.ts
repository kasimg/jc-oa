// 客户结算 mock 轨 (SETTLE_API_ON=false): 按月唯一内存台账 (保留升级前同月多笔存量) →
// 月度汇总/执行侧派生/周期共用/校验; 与真实 API 同形同义, 从 settleCustomer.ts 拆出以守单文件行数上限。
import { flatRowsOf, stageDetails } from '@/biz/pricing'
import {
  currentMonth,
  customerInputError,
  customerLineAmount,
  customerLineBonus,
  customerLineCoef,
  customerLineFinal,
  customerLineKeyOf,
  cycleDaysOf,
  cycleInputError,
  cycleLabelOf,
  cyclePeriodOf,
  grossInputError,
  isFutureMonth,
  monthConflictMessage,
  monthRangeOf,
  pricingKeyOf,
  round2,
  sameDateRange,
  supplierTotalOf,
} from '@/biz/settleCustomer'
import { lineBonus, lineCoef, lineTotal } from '@/biz/settle'

import { cents, centsAdd, centsSub, centsSum } from '@/biz/money'
import { applyBatchKey } from '@/biz/settleBatch'
import { isPendingApplyState } from '@/biz/settleStats'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, type Project } from '@/data/projects'
import { SETTLE_APPLIES } from '@/data/settleStore'
import {
  MOCK_CYCLES,
  MOCK_PERIODS,
  nextMockLineId,
  nextMockPeriodId,
  type MockCustomerPeriod,
} from '@/data/settleCustomerMemory'
import type {
  MoveCustomerMonthInput,
  SaveCustomerCycleInput,
  SaveCustomerInput,
  SaveCustomerLineInput,
  SettleCustomerApply,
  SettleCustomerCycle,
  SettleCustomerDetail,
  SettleCustomerHistoryChange,
  SettleCustomerHistoryEntry,
  SettleCustomerLine,
  SettleCustomerMonthsView,
  SettleCustomerPeriod,
  SettleCustomerPricingOption,
  SettleCustomerSnapshot,
  SettleCustomerSupplierLine,
  SettleCustomerView,
  SettleCycleType,
  SettleEntryMode,
} from '@/data/settleCustomer'
import type { SettleApply } from '@/data/settles'
import { nowStr } from '@/utils/format'

interface MockTemplateLine extends SettleCustomerLine {
  disabled: boolean
}

/** 项目客户侧计价行全部模板 (含停用项, 供更正补录与选项展示) */
function allTemplateLinesOf(projectId: string): MockTemplateLine[] {
  const p = PROJECTS.find((x: Project) => x.id === projectId)
  if (!p) return []
  const rows = flatRowsOf(p)
  return rows.map((r, i) => {
    const key = pricingKeyOf({
      customerStageId: r.customerStageId, type: r.type, unit: r.unit, queue: r.queue, pricingRemark: r.remark,
    })
    const first = r.stages[0]
    return {
      customerPricingId: r.customerPricingId ?? r.id ?? `cp-${i + 1}`,
      pricingKey: key,
      customerStageId: r.customerStageId,
      customerStageName: r.customerStageName ?? '',
      stage: first?.stage ?? '',
      type: r.type,
      unit: r.unit,
      queue: String(r.queue ?? ''),
      pricingRemark: String(r.remark ?? ''),
      ar: r.ar == null ? '' : r.ar,
      qty: 0,
      amount: 0,
      coef: 100,
      bonus: 0,
      finalAmount: 0,
      remark: '',
      disabled: r.disabled === true,
      details: r.stages.flatMap((st) => stageDetails(r, st).filter((d) => d.disabled !== true).map((d) => ({
        detailId: d.id ?? d.comboId ?? '', comboId: d.comboId ?? d.id ?? '',
        customerPricingId: r.customerPricingId ?? r.id ?? `cp-${i + 1}`,
        stage: st.stage, type: d.type || r.type, unit: d.unit || r.unit,
        queue: d.queue ?? '', pricingRemark: d.remark ?? '', supplierTotal: 0, supplierLines: [],
      }))),
    }
  })
}

/** 新录入/模板候选: 仅启用项 */
function templateLinesOf(projectId: string): SettleCustomerLine[] {
  return allTemplateLinesOf(projectId).flatMap((r) => {
    const { disabled, ...line } = r
    return disabled ? [] : [line]
  })
}

/** 「添加计价项」候选: 当前项目全部客户计价行 (停用项标记供显式查看) */
function pricingOptionsOf(projectId: string): SettleCustomerPricingOption[] {
  return allTemplateLinesOf(projectId).map((r) => ({
    customerPricingId: r.customerPricingId ?? '',
    pricingKey: r.pricingKey,
    customerStageId: r.customerStageId,
    customerStageName: r.customerStageName,
    stage: r.stage,
    type: r.type,
    unit: r.unit,
    queue: r.queue,
    pricingRemark: r.pricingRemark,
    ar: r.ar,
    disabled: r.disabled,
    available: !r.disabled,
  }))
}

/** 项目已选客户环节 → 执行环节归属表 (stage → customerStageId, 未归属不入表) */
function stageToCustomerStage(projectId: string): Map<string, string> {
  const p = PROJECTS.find((x: Project) => x.id === projectId)
  const csIds = p?.customerStageIds?.length
    ? p.customerStageIds
    : (p?.customerStageId ? [p.customerStageId] : [])
  const out = new Map<string, string>()
  for (const csId of csIds) {
    const def = PRICING_CONFIG.customerStages.find((s) => s.id === csId)
    for (const stage of def?.stages ?? []) if (!out.has(stage)) out.set(stage, csId)
  }
  return out
}

/** 项目执行计价明细 → 客户计价行归属 (mock 轨按明细 id 精确归属, 不靠类型/单位相等) */
function detailOwnerMap(projectId: string): Map<string, { customerPricingId: string, pricingKey: string, stage: string, type: string, unit: string, queue: string, pricingRemark: string }> {
  const out = new Map<string, { customerPricingId: string, pricingKey: string, stage: string, type: string, unit: string, queue: string, pricingRemark: string }>()
  const p = PROJECTS.find((x: Project) => x.id === projectId)
  if (!p) return out
  for (const r of flatRowsOf(p)) {
    const cpId = r.customerPricingId ?? r.id ?? ''
    const pricingKey = pricingKeyOf({
      customerStageId: r.customerStageId, type: r.type, unit: r.unit,
      queue: r.queue, pricingRemark: r.remark,
    })
    for (const st of r.stages) {
      for (const d of stageDetails(r, st)) {
        const id = d.id ?? d.comboId ?? ''
        if (!id) continue
        out.set(id, {
          customerPricingId: cpId, pricingKey, stage: st.stage,
          type: d.type || r.type, unit: d.unit || r.unit,
          queue: d.queue ?? '', pricingRemark: d.remark ?? '',
        })
      }
    }
  }
  return out
}

/** 执行侧与申请摘要派生 (统一口径): 已结算申请全部计入供应商应付; 审批中单列 pendingTotal;
 *  草稿/已回退不计; apply 仍取同月最新非草稿批供核对 */
function deriveApply(project: string, month: string): {
  apply: SettleCustomerApply | null
  supplierTotal: number
  supplierLines: SettleCustomerSupplierLine[]
  pendingTotal: number
} {
  const candidates = (SETTLE_APPLIES as SettleApply[]).filter((a: SettleApply) => a.proj === project && a.month === month && a.state !== APPLY_STATES.draft)
  if (!candidates.length) return { apply: null, supplierTotal: 0, supplierLines: [], pendingTotal: 0 }
  const top = [...candidates].sort((a: SettleApply, b: SettleApply) => String(b.id).localeCompare(String(a.id)))[0]
  if (!top) return { apply: null, supplierTotal: 0, supplierLines: [], pendingTotal: 0 }
  const batchKey = applyBatchKey(top)
  const rows = candidates
    .filter((a: SettleApply) => applyBatchKey(a) === batchKey)
    .sort((a: SettleApply, b: SettleApply) => String(a.id).localeCompare(String(b.id)))
  const state = rows.every((r: SettleApply) => r.state === rows[0]?.state) ? (rows[0]?.state ?? '') : ''
  const apply: SettleCustomerApply = {
    key: batchKey, state, supplierCount: new Set(rows.map((r: SettleApply) => r.sup)).size, rows,
  }
  const stageToCs = stageToCustomerStage(project)
  const owners = detailOwnerMap(project)
  const cpToCs = new Map<string, string>()
  const pForCs = PROJECTS.find((x: Project) => x.id === project)
  if (pForCs) {
    for (const r of flatRowsOf(pForCs)) cpToCs.set(r.customerPricingId ?? r.id ?? '', r.customerStageId)
  }
  const supplierLines: SettleCustomerSupplierLine[] = []
  let pendingTotal = 0
  const ordered = [...candidates].sort((a: SettleApply, b: SettleApply) => String(a.id).localeCompare(String(b.id)))
  for (const a of ordered) {
    for (const l of a.lines) {
      const amount = round2(lineTotal(l))
      if (a.state === APPLY_STATES.done) {
        const owner = l.comboId ? owners.get(l.comboId) : undefined
        const customerStageId = owner
          ? (cpToCs.get(owner.customerPricingId) ?? stageToCs.get(l.stage) ?? '')
          : (stageToCs.get(l.stage) ?? '')
        const queue = String(owner?.queue ?? l.queue ?? '').trim()
        const pricingRemark = String(owner?.pricingRemark ?? l.pricingRemark ?? '').trim()
        supplierLines.push({
          pricingKey: owner?.pricingKey ?? pricingKeyOf({ customerStageId, type: l.type, unit: l.unit, queue, pricingRemark }),
          customerPricingId: owner?.customerPricingId ?? undefined, detailId: l.comboId ?? undefined,
          customerStageId, stage: owner?.stage ?? l.stage, sup: a.sup, supplierName: a.supplierName || a.sup,
          applyCode: a.id, type: owner?.type ?? l.type, unit: owner?.unit ?? l.unit, queue, pricingRemark,
          qty: Number(l.qty) || 0, price: l.price === '' ? '' : Number(l.price),
          coef: lineCoef(l), bonus: round2(lineBonus(l)), amount,
        })
      } else if (isPendingApplyState(a.state)) {
        pendingTotal += amount
      }
    }
  }
  return { apply, supplierTotal: supplierTotalOf(supplierLines), supplierLines, pendingTotal: round2(pendingTotal) }
}

function mockPeriodsOf(project: string, month: string): MockCustomerPeriod[] {
  return [...MOCK_PERIODS.values()]
    .filter((r) => r.project === project && r.month === month)
    .sort((a, b) => (a.startOn || '9999').localeCompare(b.startOn || '9999') || a.id.localeCompare(b.id))
}

function mockSnapshotOf(p: Project | undefined): SettleCustomerSnapshot {
  const owners = [...(p?.bizOwners ?? [])].filter(Boolean)
  return {
    customerId: p?.customer ?? '',
    customerName: p?.customerShort || p?.customer || '',
    customerShort: p?.customerShort || p?.customer || '',
    projectCode: p?.id ?? '',
    projectName: p?.name ?? '',
    industry: '',
    tags: [...((p?.tags ?? []) as string[])],
    owner: owners[0] ?? p?.bizOwner ?? '',
    owners,
    pm: p?.pm ?? '',
    snapshotAt: nowStr(),
  }
}

function mockPeriodView(rec: MockCustomerPeriod): SettleCustomerPeriod {
  return {
    id: rec.id,
    attributionMonth: rec.month,
    startOn: rec.startOn,
    endOn: rec.endOn,
    mode: rec.mode === 'gross' ? 'gross' : 'detail',
    amount: round2(rec.total),
    lineCount: rec.lines.length,
    legacy: rec.legacy,
    needsVerify: rec.pendingVerify.length > 0,
    pendingVerify: [...rec.pendingVerify],
    snapshot: { ...rec.snapshot },
    lines: rec.lines.map((l) => ({
      id: l.id,
      customerPricingId: l.customerPricingId,
      pricingKey: l.pricingKey,
      customerStageId: l.customerStageId,
      customerStageName: l.customerStageName,
      stage: l.stage,
      type: l.type,
      unit: l.unit,
      queue: l.queue,
      pricingRemark: l.pricingRemark,
      ar: l.ar,
      qty: l.qty,
      amount: l.amount,
      coef: l.coef,
      bonus: l.bonus,
      finalAmount: l.finalAmount,
      remark: l.remark,
      calc: l.calc,
    })),
    version: rec.version,
    createdAt: rec.createdAt ?? rec.updatedAt,
    updatedAt: rec.updatedAt,
    remark: rec.remark ?? '',
    createdByName: rec.createdByName ?? '',
    history: [...(rec.history ?? [])],
  }
}

const MOCK_CREATOR = '模拟用户'

function mockHistory(version: number, occurredOn: string, action: string, actionText: string,
  reason: string, changes: SettleCustomerHistoryChange[]): SettleCustomerHistoryEntry {
  return {
    id: `h-${version}-${action}`, action, actionText, version, actorName: MOCK_CREATOR,
    operatedAt: nowStr(), occurredOn, reason, changes,
  }
}

function mockCycleOf(projectId: string): SettleCustomerCycle {
  const p = PROJECTS.find((x: Project) => x.id === projectId)
  const hit = MOCK_CYCLES.get(projectId)
  const type = (hit?.type ?? 'monthly') as SettleCycleType
  const days = cycleDaysOf(type, hit?.startDay, hit?.endDay)
  return {
    projectId,
    projectName: p?.name ?? projectId,
    type,
    label: cycleLabelOf(type, days.startDay, days.endDay),
    startDay: days.startDay,
    endDay: days.endDay,
  }
}

/** 存量同月多期明细按客户计价行合并 (数量/金额相加; 备注取首条非空) */
function aggregateMockLines(recs: MockCustomerPeriod[], template: SettleCustomerLine[]): SettleCustomerLine[] {
  if (!recs.length) return template.map((l) => ({ ...l }))
  const out = new Map<string, SettleCustomerLine>()
  for (const rec of recs) {
    for (const l of rec.lines) {
      const key = customerLineKeyOf(l)
      const hit = out.get(key)
      if (hit) {
        hit.qty = Number(hit.qty) + Number(l.qty)
        hit.amount = centsAdd(hit.amount, l.amount)
        const hitCoef = hit.coef == null || hit.coef === '' ? null : Number(hit.coef)
        const nextCoef = l.coef == null || l.coef === '' ? 100 : Number(l.coef)
        if (hitCoef !== nextCoef) hit.coef = null
        hit.bonus = centsAdd(hit.bonus ?? 0, l.bonus ?? 0)
        hit.finalAmount = centsAdd(hit.finalAmount ?? customerLineFinal(hit),
          l.finalAmount ?? customerLineFinal(l))
        if (!hit.remark && l.remark) hit.remark = l.remark
      } else {
        out.set(key, { ...l, id: undefined, coef: l.coef ?? 100, bonus: l.bonus ?? 0, finalAmount: l.finalAmount ?? customerLineFinal(l) })
      }
    }
  }
  const ordered: SettleCustomerLine[] = []
  const used = new Set<string>()
  for (const tpl of template) {
    const key = customerLineKeyOf(tpl)
    const hit = out.get(key)
    if (hit) {
      ordered.push(hit)
      used.add(key)
    }
  }
  for (const [key, val] of out) if (!used.has(key)) ordered.push(val)
  return ordered.map((l) => ({ ...l, id: undefined }))
}

/** mock 轨读单月视图: 已存多期汇总优先, 未存按当前配置铺模板; 执行侧始终由申请台账现算 */
export function buildMockView(projectId: string, month: string): SettleCustomerView {
  const p = PROJECTS.find((x: Project) => x.id === projectId)
  const recs = mockPeriodsOf(projectId, month)
  const exists = recs.length > 0
  const derived = deriveApply(projectId, month)
  const rows = p ? flatRowsOf(p) : []
  const detailByRow = new Map<string, Array<{ detailId: string, comboId: string, stage: string, type: string, unit: string, queue: string, pricingRemark: string }>>()
  const rowByCp = new Map<string, { customerPricingId: string, pricingKey: string }>()
  for (const r of rows) {
    const cpId = r.customerPricingId ?? r.id ?? ''
    rowByCp.set(cpId, {
      customerPricingId: cpId,
      pricingKey: pricingKeyOf({ customerStageId: r.customerStageId, type: r.type, unit: r.unit, queue: r.queue, pricingRemark: r.remark }),
    })
    detailByRow.set(cpId, r.stages.flatMap((st) => stageDetails(r, st)
      .filter((d) => r.disabled !== true && d.disabled !== true).map((d) => ({
        detailId: d.id ?? d.comboId ?? '', comboId: d.comboId ?? d.id ?? '', stage: st.stage,
        type: d.type || r.type, unit: d.unit || r.unit, queue: d.queue ?? '', pricingRemark: d.remark ?? '',
      }))))
  }
  const template = templateLinesOf(projectId)
  const rawLines = aggregateMockLines(recs, template)
  const lines: SettleCustomerLine[] = rawLines.map((l) => {
    const key = customerLineKeyOf(l)
    const linked = derived.supplierLines.filter((s) => {
      if (s.customerPricingId) return customerLineKeyOf(s) === key
      return String(s.pricingKey) === String(l.pricingKey)
    })
    const detailMeta = detailByRow.get(l.customerPricingId ?? '') ?? []
    const details: SettleCustomerDetail[] = detailMeta.map((d) => {
      const sl = linked.filter((x) => (x.detailId ?? '') === d.detailId)
      return {
        detailId: d.detailId, comboId: d.comboId, customerPricingId: l.customerPricingId,
        stage: d.stage, type: d.type, unit: d.unit, queue: d.queue, pricingRemark: d.pricingRemark,
        supplierTotal: supplierTotalOf(sl), supplierLines: sl,
      }
    })
    for (const s of linked) {
      if (s.detailId && details.some((d) => d.detailId === s.detailId)) continue
      const stage = details.find((d) => d.stage === s.stage)
      if (stage) {
        stage.supplierLines = [...(stage.supplierLines ?? []), s]
        stage.supplierTotal = supplierTotalOf(stage.supplierLines)
        continue
      }
      details.push({
        detailId: s.detailId ?? '', comboId: s.detailId ?? '', customerPricingId: l.customerPricingId,
        stage: s.stage, type: s.type, unit: s.unit, queue: s.queue, pricingRemark: s.pricingRemark,
        supplierTotal: round2(Number(s.amount) || 0), supplierLines: [s],
      })
    }
    const supplierTotal = supplierTotalOf(linked)
    const finalAmount = l.finalAmount ?? customerLineFinal(l)
    return {
      ...l,
      finalAmount,
      supplierTotal,
      diff: exists ? centsSub(finalAmount, supplierTotal) : null,
      details,
    }
  })
  const total = exists ? centsSum(recs.map((r) => r.total)) : 0
  return {
    project: projectId,
    projectName: p?.name ?? projectId,
    month,
    exists,
    entered: exists,
    total,
    lines,
    apply: derived.apply,
    supplierTotal: derived.supplierTotal,
    supplierLines: derived.supplierLines,
    pendingTotal: derived.pendingTotal,
    customerCycle: mockCycleOf(projectId),
    periods: recs.map(mockPeriodView),
    needsVerify: recs.some((r) => r.pendingVerify.length > 0),
    pricingOptions: pricingOptionsOf(projectId),
  }
}

/** 本地 mock 客户结算记录 (仅供同域聚合 mock 派生; 未录返回 null) */
export function mockCustomerRecord(project: string, month: string): SettleCustomerView | null {
  if (!mockPeriodsOf(project, month).length) return null
  return buildMockView(project, month)
}

function optionKeyOf(t: Pick<SettleCustomerLine, 'customerPricingId' | 'pricingKey'>): string {
  return String(t.customerPricingId ?? '').trim() || t.pricingKey
}

function canonicalOf(template: MockTemplateLine[], origin: string): string {
  const hit = template.find((t) => t.customerPricingId && t.customerPricingId === origin)
    ?? template.find((t) => t.pricingKey === origin)
  return hit ? optionKeyOf(hit) : origin
}

/** 保存体提交行 → 明细快照: 只保存主动提交的行 (未选计价项不补零行); 带 id 保身份与原条件,
 * 无 id 一律新建取当前配置; 停用项仅更正原记录时可补录; 跨项目/未知计价项拒。 */
function mockLinesFrom(template: MockTemplateLine[], inputLines: SaveCustomerLineInput[],
  existingLines: SettleCustomerLine[] = [], correction = false): SettleCustomerLine[] {
  const usedIds = new Set<string>()
  const out: SettleCustomerLine[] = []
  for (const input of inputLines) {
    const inputOrigin = String(input.customerPricingId ?? '').trim() || input.pricingKey.trim()
    let existing: SettleCustomerLine | undefined
    let tpl: MockTemplateLine | undefined
    if (input.id) {
      existing = existingLines.find((l) => l.id === input.id && !usedIds.has(l.id!))
      if (!existing) throw new Error('表单校验失败：客户结算明细行不存在')
      usedIds.add(existing.id!)
      if (inputOrigin) {
        const existingCanonical = canonicalOf(template, optionKeyOf(existing))
        if (canonicalOf(template, inputOrigin) !== existingCanonical) {
          throw new Error('表单校验失败：客户结算明细与项目计价配置不一致')
        }
      }
      const existingCanonical = canonicalOf(template, optionKeyOf(existing))
      tpl = template.find((t) => optionKeyOf(t) === existingCanonical)
    } else {
      if (!inputOrigin) throw new Error('表单校验失败：客户结算明细与项目计价配置不一致')
      tpl = input.customerPricingId
        ? template.find((t) => t.customerPricingId === input.customerPricingId)
        : template.find((t) => t.pricingKey === input.pricingKey)
      if (!tpl) throw new Error('表单校验失败：客户结算明细与项目计价配置不一致')
      if (tpl.disabled && !correction) {
        throw new Error('表单校验失败：客户结算明细与项目计价配置不一致')
      }
    }
    const fallbackTpl: MockTemplateLine = tpl ?? {
      ...(existing as SettleCustomerLine),
      disabled: false,
    }
    const cond = fallbackTpl
    const base: SettleCustomerLine = existing ?? {
      customerPricingId: cond.customerPricingId,
      pricingKey: cond.pricingKey,
      customerStageId: cond.customerStageId,
      customerStageName: cond.customerStageName,
      stage: cond.stage,
      type: cond.type,
      unit: cond.unit,
      queue: cond.queue,
      pricingRemark: cond.pricingRemark,
      ar: cond.ar,
      qty: 0,
      amount: 0,
      coef: 100,
      bonus: 0,
      finalAmount: 0,
      remark: '',
      details: cond.details,
      diff: null,
    }
    const ar = input.ar !== null
      ? Number(input.ar)
      : (existing && existing.ar !== '' ? existing.ar : cond.ar)
    const qty = Number(input.qty) || 0
    const coef = customerLineCoef(input.coef)
    const bonus = customerLineBonus(input.bonus)
    const remark = input.remark.trim()
    out.push({
      ...base,
      id: existing?.id ?? nextMockLineId(),
      pricingKey: existing?.pricingKey || fallbackTpl.pricingKey,
      ar: ar === '' || !Number.isFinite(Number(ar)) ? '' : Number(ar),
      qty,
      amount: customerLineAmount(qty, ar),
      coef,
      bonus,
      finalAmount: customerLineFinal({ qty, ar, coef, bonus }),
      remark,
    })
  }
  return out
}

export function mockSave(input: SaveCustomerInput): SettleCustomerView {
  const p = PROJECTS.find((x: Project) => x.id === input.project)
  if (!p) throw new Error('项目不存在')
  const existing = input.recordId ? MOCK_PERIODS.get(input.recordId) : undefined
  if (input.recordId && (!existing || existing.project !== input.project)) {
    throw new Error('客户结算记录不存在或不属于该项目')
  }
  if (existing && (input.version == null || input.version !== existing.version)) {
    throw new Error('客户结算记录已被修改，请刷新后重试')
  }
  const mode = input.mode === 'gross' ? 'gross' : 'detail'
  const template = allTemplateLinesOf(input.project)
  let lines: SettleCustomerLine[] = []
  let total = 0
  if (mode === 'gross') {
    const err = grossInputError(input.grossTotal)
    if (err) throw new Error(err)
    total = cents(input.grossTotal ?? 0)
  } else {
    const err = customerInputError(input.lines)
    if (err) throw new Error(err)
    lines = mockLinesFrom(template, input.lines, existing?.lines ?? [], !!existing)
    total = centsSum(lines.map((l) => l.finalAmount ?? customerLineFinal(l)))
  }
  const startOn = input.startOn.trim()
  const endOn = input.endOn.trim()
  if (!startOn || !endOn) {
    if (!existing || existing.startOn || existing.endOn) throw new Error('请填写客户结算起止日期')
  }
  if (startOn && endOn && endOn < startOn) throw new Error('结束日期不能早于开始日期')
  if (isFutureMonth(input.month)) throw new Error('客户结算月份不得晚于当月')
  const effectiveSig = (rows: readonly {
    pricingKey: string
    ar: number | '' | null
    qty: number
    coef?: number | '' | null
    bonus?: number | '' | null
    remark?: string | null
  }[]): string => rows.map((l) => [
    l.pricingKey, Number(l.qty) || 0, l.ar === '' || l.ar == null ? '' : Number(l.ar),
    customerLineCoef(l.coef), customerLineBonus(l.bonus), String(l.remark ?? '').trim(),
  ].join('|')).join('\n')
  const sensitive = !!existing && (
    existing.month !== input.month
    || !sameDateRange(existing.startOn, existing.endOn, startOn, endOn)
    || existing.mode !== mode
    || existing.total !== total
    || (mode === 'detail' && effectiveSig(existing.lines) !== effectiveSig(lines))
  )
  if (sensitive && !String(input.reason ?? '').trim()) {
    throw new Error('更正金额、日期或归属月必须填写原因')
  }
  const monthRecords = [...MOCK_PERIODS.values()]
    .filter((r) => r.project === input.project && r.month === input.month)
  const conflict = !existing
    ? monthRecords[0]
    : existing.month !== input.month ? monthRecords.find((r) => r.id !== existing.id) : undefined
  if (conflict) throw new Error(monthConflictMessage(conflict, input.month))
  const updatedAt = nowStr()
  const remark = input.remark === undefined ? (existing?.remark ?? '') : input.remark.trim()
  const changes: SettleCustomerHistoryChange[] = existing ? correctionChanges(existing, {
    month: input.month, startOn, endOn, mode, total, lines, remark,
  }) : []
  if (existing) {
    existing.month = input.month
    existing.startOn = startOn
    existing.endOn = endOn
    existing.mode = mode
    existing.lines = lines
    existing.total = total
    existing.remark = remark
    existing.updatedAt = updatedAt
    existing.version += 1
    existing.history = [...(existing.history ?? []), mockHistory(existing.version, endOn,
      'CORRECT', '更正', String(input.reason ?? '').trim(), changes)]
  } else {
    const id = nextMockPeriodId()
    const createChanges: SettleCustomerHistoryChange[] = [
      { field: 'attribution_month', label: '归属月', before: '', after: input.month },
      { field: 'amount', label: '金额', before: '0.00', after: String(total) },
      ...(remark ? [{ field: 'remark', label: '结算说明', before: '', after: remark }] : []),
    ]
    MOCK_PERIODS.set(id, {
      id, project: input.project, month: input.month, startOn, endOn, mode, lines, total, updatedAt,
      version: 1, legacy: false, pendingVerify: [], snapshot: mockSnapshotOf(p),
      remark, createdByName: MOCK_CREATOR, createdAt: updatedAt,
      history: [mockHistory(1, endOn, 'CREATE', '新建客户结算期',
        String(input.reason ?? '').trim() || '新建客户结算期', createChanges)],
    })
  }
  return buildMockView(input.project, input.month)
}

function correctionChanges(existing: MockCustomerPeriod, next: {
  month: string
  startOn: string
  endOn: string
  mode: SettleEntryMode
  total: number
  lines: SettleCustomerLine[]
  remark: string
}): SettleCustomerHistoryChange[] {
  const out: SettleCustomerHistoryChange[] = []
  if (existing.month !== next.month) {
    out.push({ field: 'attribution_month', label: '归属月', before: existing.month, after: next.month })
  }
  if (existing.startOn !== next.startOn) {
    out.push({ field: 'start_on', label: '开始日期', before: existing.startOn, after: next.startOn })
  }
  if (existing.endOn !== next.endOn) {
    out.push({ field: 'end_on', label: '结束日期', before: existing.endOn, after: next.endOn })
  }
  const oldMode = existing.mode === 'gross' ? 'gross' : 'detail'
  if (oldMode !== next.mode) {
    out.push({
      field: 'settlement_mode', label: '录入方式',
      before: oldMode === 'gross' ? '含税总额' : '明细',
      after: next.mode === 'gross' ? '含税总额' : '明细',
    })
  }
  if (existing.total !== next.total) {
    out.push({ field: 'amount', label: '金额', before: String(existing.total), after: String(next.total) })
  }
  if ((existing.remark ?? '') !== next.remark) {
    out.push({ field: 'remark', label: '结算说明', before: existing.remark ?? '', after: next.remark })
  }
  if (next.mode === 'detail') {
    const lineSig = (rows: readonly SettleCustomerLine[]): string => rows.map((l) => [
      l.pricingKey, l.qty, l.ar, l.amount, l.coef ?? 100, l.bonus ?? 0, l.finalAmount ?? 0, l.remark,
    ].join('|')).join('\n')
    const before = lineSig(existing.lines)
    const after = lineSig(next.lines)
    if (before !== after) out.push({ field: 'lines', label: '计价明细', before, after })
  }
  return out
}

/** 独立「调整归属月」mock: 仅迁至未录入月, 保留原实际期间/明细/说明/创建信息; 冲突/过期版本同服务端拒绝 */
export function mockMoveMonth(input: MoveCustomerMonthInput): SettleCustomerView {
  const p = PROJECTS.find((x: Project) => x.id === input.project)
  if (!p) throw new Error('项目不存在')
  const rec = MOCK_PERIODS.get(input.recordId)
  if (!rec || rec.project !== input.project) throw new Error('客户结算记录不存在或不属于该项目')
  if (input.version !== rec.version) throw new Error('客户结算记录已被修改，请刷新后重试')
  const target = input.month.trim()
  if (!/^\d{4}-\d{2}$/.test(target)) throw new Error('请选择目标归属月')
  if (isFutureMonth(target)) throw new Error('客户结算月份不得晚于当月')
  if (!input.reason.trim()) throw new Error('更正金额、日期或归属月必须填写原因')
  const conflict = [...MOCK_PERIODS.values()]
    .find((r) => r.project === input.project && r.month === target && r.id !== rec.id)
  if (conflict) throw new Error(monthConflictMessage(conflict, target))
  if (rec.month === target) return buildMockView(input.project, target)
  const before = rec.month
  rec.month = target
  rec.version += 1
  rec.updatedAt = nowStr()
  rec.history = [...(rec.history ?? []), mockHistory(rec.version, rec.endOn, 'CORRECT', '更正',
    input.reason.trim(), [{ field: 'attribution_month', label: '归属月', before, after: target }])]
  return buildMockView(input.project, target)
}

export function mockSaveCycle(input: SaveCustomerCycleInput): SettleCustomerCycle {
  const p = PROJECTS.find((x: Project) => x.id === input.project)
  if (!p) throw new Error('项目不存在')
  const err = cycleInputError(input.type, input.startDay, input.endDay)
  if (err) throw new Error(err)
  const days = cycleDaysOf(input.type, input.startDay, input.endDay)
  MOCK_CYCLES.set(input.project, { type: input.type, ...days })
  return mockCycleOf(input.project)
}

/** 项目累计供应商应付: 全部已结算申请行有效金额 (含系数与奖惩; 草稿/已回退/审批中不计) */
function settledSupplierTotal(projectId: string): number {
  let total = 0
  for (const a of SETTLE_APPLIES as SettleApply[]) {
    if (a.proj !== projectId || a.state !== APPLY_STATES.done) continue
    for (const l of a.lines) total = centsAdd(total, round2(lineTotal(l)))
  }
  return total
}

/** 项目累计待结算 (待供应商确认/审批中, 单列; 草稿/已回退/已结算不计) */
function pendingSupplierTotal(projectId: string): number {
  let total = 0
  for (const a of SETTLE_APPLIES as SettleApply[]) {
    if (a.proj !== projectId || !isPendingApplyState(a.state)) continue
    for (const l of a.lines) total = centsAdd(total, round2(lineTotal(l)))
  }
  return total
}

export function mockMonthsOf(projectId: string): SettleCustomerMonthsView {
  const p = PROJECTS.find((x: Project) => x.id === projectId)
  const stored = new Map<string, {
    total: number, updatedAt: string, count: number, needsVerify: boolean, startOn: string, endOn: string
  }>()
  for (const rec of MOCK_PERIODS.values()) {
    if (rec.project !== projectId) continue
    const hit = stored.get(rec.month)
    if (hit) {
      hit.total = centsAdd(hit.total, rec.total)
      hit.count += 1
      hit.needsVerify = hit.needsVerify || rec.pendingVerify.length > 0
      if (rec.updatedAt > hit.updatedAt) hit.updatedAt = rec.updatedAt
      if (rec.startOn && (!hit.startOn || rec.startOn < hit.startOn)) hit.startOn = rec.startOn
      if (rec.endOn && rec.endOn > hit.endOn) hit.endOn = rec.endOn
    } else {
      stored.set(rec.month, {
        total: round2(rec.total), updatedAt: rec.updatedAt, count: 1,
        needsVerify: rec.pendingVerify.length > 0, startOn: rec.startOn, endOn: rec.endOn,
      })
    }
  }
  const cycle = mockCycleOf(projectId)
  const range = monthRangeOf(p?.started ?? '', currentMonth())
  const all = new Set<string>([...range, ...stored.keys()])
  const months = [...all].sort((a, b) => b.localeCompare(a)).map((month) => {
    const derived = deriveApply(projectId, month)
    const apply = derived.apply
    const hit = stored.get(month)
    if (!hit) {
      const preview = cyclePeriodOf(cycle.type, cycle.startDay, cycle.endDay, month)
      return {
        month, exists: false, entered: false, total: 0, updatedAt: '',
        applyState: apply ? apply.state : null, periodCount: 0, needsVerify: false,
        startOn: preview?.startOn ?? '', endOn: preview?.endOn ?? '',
        supplierPayable: derived.supplierTotal, pendingTotal: derived.pendingTotal, diff: null,
      }
    }
    return {
      month, exists: true, entered: true, total: hit.total, updatedAt: hit.updatedAt,
      applyState: apply ? apply.state : null, periodCount: hit.count, needsVerify: hit.needsVerify,
      startOn: hit.startOn, endOn: hit.endOn,
      supplierPayable: derived.supplierTotal, pendingTotal: derived.pendingTotal,
      diff: centsSub(hit.total, derived.supplierTotal),
    }
  })
  const customerTotal = centsSum([...stored.values()].map((hit) => hit.total))
  const supplierPayable = settledSupplierTotal(projectId)
  const pendingTotal = pendingSupplierTotal(projectId)
  return {
    project: projectId, projectName: p?.name ?? projectId,
    customerTotal, supplierPayable, pendingTotal, diff: centsSub(customerTotal, supplierPayable),
    customerCycle: cycle, months,
  }
}

