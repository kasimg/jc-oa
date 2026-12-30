// 项目供应商计价居中宽弹窗的纯草稿建模、校验与有序提交计划。
// 将多供应商的执行计价明细挂载、平铺执行参考价与价格区间增/改/删收敛到同一状态模型，
// 便于独立单测与失败保窗后按供应商精准保留未提交改动。
import {
  dayAfter,
  itemApNow,
  PRICE_CHANGE_REASON_MSG,
  pricingItemsOf,
  rangeEntryNeedsReason,
  supplierPricingNeedsReason,
} from '@/biz/pricing'
import { priceInputText } from '@/biz/money'
import { decFieldError } from '@/biz/validators'
import type { PriceRange, ProjItem, ProjParty, Project, SupItemInput } from '@/data/projects'

export interface StagedRange {
  key: string
  /** 服务端原 ranges 下标；新增区间为 null */
  origIdx: number | null
  from: string
  to: string
  ap: string
  ar: string
  note: string
  deleted: boolean
  editing: boolean
  initial?: { from: string; to: string; ap: string; ar: string; note: string }
}

export interface SupplierItemDraft {
  key: string
  comboId?: string
  csId: string
  csName: string
  stage: string
  type: string
  unit: string
  queue: string
  remark: string
  projectAp: number | null
  done: number
  legacy: boolean
  mounted: boolean
  checked: boolean
  ap: string
  initialAp: string
  unmountLocked: boolean
  unmountLockReasons: string[]
  /** 服务端当前是否已有真实价格区间 */
  hadServerRanges: boolean
  serverItem: ProjItem | null
  ranges: StagedRange[]
}

export interface SupplierGroupDraft {
  supId: string
  supName: string
  rows: SupplierItemDraft[]
  reason: string
  error: string
}

export interface RangeOpItemRef {
  comboId?: string
  type: string
  unit: string
  stage: string
}

export interface SupplierSavePlan {
  supId: string
  supName: string
  pricingSave: { items: SupItemInput[]; reason: string } | null
  rangeDels: Array<{ ref: RangeOpItemRef; rgIdx: number; reason: string }>
  rangeEdits: Array<{ ref: RangeOpItemRef; idx: number; range: PriceRange; reason: string }>
  rangeAdds: Array<{ ref: RangeOpItemRef; range: PriceRange; reason: string }>
}

let rangeUid = 0
function nextRangeKey(): string {
  rangeUid += 1
  return `rg-${rangeUid}`
}

export function comboTextOf(t: string, u: string, s: string): string {
  return `${t} · ${u} · ${s || '-'}`
}

export function activeRangesOf(row: SupplierItemDraft): StagedRange[] {
  return row.ranges.filter((r) => !r.deleted)
}

export function rowUsesRanges(row: SupplierItemDraft): boolean {
  return row.hadServerRanges || activeRangesOf(row).length > 0
}

/** 根据草稿区间实时计算当前生效执行参考价（用于有区间条目的只读回显） */
export function effectiveDraftAp(row: SupplierItemDraft, today?: string): number | null {
  const active = activeRangesOf(row)
  if (!active.length) {
    const t = row.ap.trim()
    return t === '' || Number.isNaN(Number(t)) ? null : Number(t)
  }
  const parsed: PriceRange[] = active.map((r) => ({
    from: r.from,
    to: r.to,
    ap: r.ap.trim() === '' || Number.isNaN(Number(r.ap)) ? null : Number(r.ap),
    ar: r.ar.trim() === '' || Number.isNaN(Number(r.ar)) ? null : Number(r.ar),
    note: r.note.trim() || undefined,
  }))
  return itemApNow({
    type: row.type,
    unit: row.unit,
    stage: row.stage,
    done: row.done,
    ap: null,
    ranges: parsed,
  }, today)
}

function makeStagedRange(rg: PriceRange, origIdx: number): StagedRange {
  const snap = {
    from: rg.from ?? '',
    to: rg.to ?? '',
    ap: priceInputText(rg.ap),
    ar: priceInputText(rg.ar),
    note: rg.note ?? '',
  }
  return {
    key: nextRangeKey(),
    origIdx,
    ...snap,
    deleted: false,
    editing: false,
    initial: { ...snap },
  }
}

export function createNewStagedRange(row: SupplierItemDraft, today = new Date().toISOString().slice(0, 10)): StagedRange {
  const active = activeRangesOf(row)
  const last = active[active.length - 1]
  const from = last?.to ? dayAfter(last.to) : today
  const ap = last ? last.ap : row.ap
  const ar = last ? last.ar : ''
  return {
    key: nextRangeKey(),
    origIdx: null,
    from,
    to: '2099-12-31',
    ap,
    ar,
    note: '',
    deleted: false,
    editing: true,
  }
}

function hasComboInLines(project: Project, comboId?: string): boolean {
  if (!comboId) return false
  return (project.lines ?? []).some((l) => l.combos.some((c) => c.id === comboId))
}

/** 从项目单家已挂载供应商构造草稿组 */
export function buildSupplierGroupDraft(
  project: Project,
  party: ProjParty,
  supName: string,
  templateCodes: (templateId?: string) => string[],
): SupplierGroupDraft {
  const items = party.items ?? []
  const comboRows: SupplierItemDraft[] = pricingItemsOf(project, templateCodes)
    .filter((r) => !!r.comboId)
    .map((r) => {
      const hit = items.find((x) => x.comboId === r.comboId)
      const realRanges = hit?.ranges ?? []
      return {
        key: r.comboId,
        comboId: r.comboId,
        csId: r.customerStageId,
        csName: r.customerStageName,
        stage: r.stage,
        type: r.type,
        unit: r.unit,
        queue: r.queue,
        remark: r.remark,
        projectAp: r.ap,
        done: hit?.done ?? 0,
        legacy: false,
        mounted: !!hit,
        checked: !!hit,
        ap: hit ? priceInputText(hit.ap) : '',
        initialAp: hit ? priceInputText(hit.ap) : '',
        unmountLocked: hit?.unmountLocked === true,
        unmountLockReasons: hit?.unmountLockReasons ?? [],
        hadServerRanges: realRanges.length > 0,
        serverItem: hit ?? null,
        ranges: realRanges.map((rg, idx) => makeStagedRange(rg, idx)),
      }
    })

  const seen = new Set(comboRows.flatMap((r) => [r.key, comboTextOf(r.type, r.unit, r.stage)]))
  const legacyRows: SupplierItemDraft[] = []
  for (const item of items) {
    if (hasComboInLines(project, item.comboId)) continue
    const key = comboTextOf(item.type, item.unit, item.stage)
    if (seen.has(key)) continue
    seen.add(key)
    const realRanges = item.ranges ?? []
    legacyRows.push({
      key,
      csId: '',
      csName: '历史条目',
      stage: item.stage,
      type: item.type,
      unit: item.unit,
      queue: '',
      remark: '',
      projectAp: null,
      done: item.done,
      legacy: true,
      mounted: true,
      checked: true,
      ap: priceInputText(item.ap),
      initialAp: priceInputText(item.ap),
      unmountLocked: item.unmountLocked === true,
      unmountLockReasons: item.unmountLockReasons ?? [],
      hadServerRanges: realRanges.length > 0,
      serverItem: item,
      ranges: realRanges.map((rg, idx) => makeStagedRange(rg, idx)),
    })
  }

  return {
    supId: party.sup,
    supName,
    rows: [...comboRows, ...legacyRows],
    reason: '',
    error: '',
  }
}

export function buildAllSupplierDrafts(
  project: Project,
  supNameOf: (supId: string) => string,
  templateCodes: (templateId?: string) => string[],
): SupplierGroupDraft[] {
  return project.parties.map((party) =>
    buildSupplierGroupDraft(project, party, supNameOf(party.sup), templateCodes))
}

export function isRangeModified(r: StagedRange): boolean {
  if (r.origIdx === null) return !r.deleted
  if (r.deleted) return true
  const init = r.initial
  if (!init) return true
  return r.from !== init.from
    || r.to !== init.to
    || r.ap.trim() !== init.ap.trim()
    || r.ar.trim() !== init.ar.trim()
    || r.note.trim() !== init.note.trim()
}

export function isRowRangeDirty(row: SupplierItemDraft): boolean {
  return row.ranges.some(isRangeModified)
}

function isRowFlatDirty(row: SupplierItemDraft): boolean {
  if (!row.checked || !row.mounted) return false
  if (rowUsesRanges(row)) return false
  return row.ap.trim() !== row.initialAp.trim()
}

export function isSupplierGroupDirty(group: SupplierGroupDraft): boolean {
  return group.rows.some((row) =>
    row.checked !== row.mounted || isRowFlatDirty(row) || (row.checked && isRowRangeDirty(row)))
}

function toSupItemInput(row: SupplierItemDraft): SupItemInput {
  const apStr = row.ap.trim()
  const val = apStr === '' ? null : Number(apStr)
  const base = row.legacy
    ? { type: row.type, unit: row.unit, stage: row.stage, ap: val }
    : { comboId: row.comboId, type: row.type, unit: row.unit, stage: row.stage, ap: val }
  return row.hadServerRanges ? { ...base, preserveRanges: true } : base
}

/** 该供应商本次草稿改动是否需要填写调价原因 */
export function supplierGroupNeedsReason(group: SupplierGroupDraft, party: ProjParty | undefined): boolean {
  const serverItems = party?.items ?? []
  const mountOrFlatChanged = group.rows.some((r) => r.checked !== r.mounted || isRowFlatDirty(r))
  if (mountOrFlatChanged) {
    const checkedInputs = group.rows.filter((r) => r.checked).map(toSupItemInput)
    if (supplierPricingNeedsReason(serverItems, checkedInputs)) return true
  }
  for (const row of group.rows) {
    if (!row.checked || !isRowRangeDirty(row)) continue
    if (rangeEntryNeedsReason(row.serverItem)) return true
  }
  return false
}

export function rangesOverlap(a: { from: string; to: string }, b: { from: string; to: string }): boolean {
  return Boolean(a.from && a.to && b.from && b.to && a.from <= b.to && b.from <= a.to)
}

/** 校验单家供应商草稿；无误返回空串 */
export function validateSupplierGroup(group: SupplierGroupDraft, party: ProjParty | undefined): string {
  if (!isSupplierGroupDirty(group)) return ''
  const checked = group.rows.filter((r) => r.checked)
  if (!checked.length) return `${group.supName}：至少保留一条计价明细`

  for (const row of checked) {
    const label = comboTextOf(row.type, row.unit, row.stage)
    if (!rowUsesRanges(row)) {
      const e = decFieldError(row.ap, '需为非负数字', '不能为负数')
      if (e) return `${group.supName} · 「${label}」执行价${e}`
    }
    const active = activeRangesOf(row)
    for (let i = 0; i < active.length; i += 1) {
      const rg = active[i]!
      if (!rg.from || !rg.to) {
        return `${group.supName} · 「${label}」第 ${i + 1} 条区间的起始日期与结束日期为必填`
      }
      if (rg.from > rg.to) {
        return `${group.supName} · 「${label}」第 ${i + 1} 条区间的起始日晚于结束日（${rg.from} ~ ${rg.to}）`
      }
      const apErr = decFieldError(rg.ap, '执行价 AP 需为非负数字', '执行价 AP 不能为负数')
      if (apErr) return `${group.supName} · 「${label}」第 ${i + 1} 条区间${apErr}`
      const arErr = decFieldError(rg.ar, '承接价 AR 需为非负数字', '承接价 AR 不能为负数')
      if (arErr) return `${group.supName} · 「${label}」第 ${i + 1} 条区间${arErr}`
      for (let j = i + 1; j < active.length; j += 1) {
        const other = active[j]!
        if (other.from && other.to && other.from <= other.to && rangesOverlap(rg, other)) {
          return `${group.supName} · 「${label}」第 ${i + 1} 条区间与第 ${j + 1} 条重叠（${other.from} ~ ${other.to}）—— 同条目内区间不重叠，首尾相接合法`
        }
      }
    }
  }

  if (supplierGroupNeedsReason(group, party) && !group.reason.trim()) {
    return `${group.supName}：${PRICE_CHANGE_REASON_MSG}`
  }
  return ''
}

function toPriceRange(r: StagedRange): PriceRange {
  return {
    from: r.from,
    to: r.to,
    ap: r.ap.trim() === '' ? null : Number(r.ap),
    ar: r.ar.trim() === '' ? null : Number(r.ar),
    note: r.note.trim() || undefined,
  }
}

/** 拓扑排序区间编辑，避免相邻边界同批平移（如区间 0 缩短且区间 1 前移）出现瞬时重叠 */
function orderRangeEdits(
  edits: Array<{ idx: number; range: PriceRange; oldRange: { from: string; to: string } }>,
): Array<{ idx: number; range: PriceRange }> {
  const remaining = [...edits]
  const ordered: Array<{ idx: number; range: PriceRange }> = []
  while (remaining.length) {
    const safePos = remaining.findIndex((cand) =>
      remaining.every((other) => other === cand || !rangesOverlap(cand.range, other.oldRange)))
    const pick = remaining.splice(safePos >= 0 ? safePos : 0, 1)[0]!
    ordered.push({ idx: pick.idx, range: pick.range })
  }
  return ordered
}

/** 为一家脏供应商生成有序提交计划：先 pricing-save（保留既有区间），再删区间（降序），再改区间，再增区间 */
export function planSupplierSave(group: SupplierGroupDraft): SupplierSavePlan | null {
  if (!isSupplierGroupDirty(group)) return null
  const reason = group.reason.trim()
  const mountOrFlatChanged = group.rows.some((r) => r.checked !== r.mounted || isRowFlatDirty(r))
  const pricingSave = mountOrFlatChanged
    ? { items: group.rows.filter((r) => r.checked).map(toSupItemInput), reason }
    : null

  const rangeDels: SupplierSavePlan['rangeDels'] = []
  const rangeEdits: SupplierSavePlan['rangeEdits'] = []
  const rangeAdds: SupplierSavePlan['rangeAdds'] = []

  for (const row of group.rows) {
    if (!row.checked) continue
    const ref: RangeOpItemRef = { comboId: row.comboId, type: row.type, unit: row.unit, stage: row.stage }
    const deletedOrigs = row.ranges
      .filter((r) => r.origIdx !== null && r.deleted)
      .map((r) => r.origIdx as number)
      .sort((a, b) => b - a)
    for (const rgIdx of deletedOrigs) {
      rangeDels.push({ ref, rgIdx, reason })
    }

    const editCandidates: Array<{ idx: number; range: PriceRange; oldRange: { from: string; to: string } }> = []
    for (const r of row.ranges) {
      if (r.origIdx === null || r.deleted || !isRangeModified(r)) continue
      const shiftedIdx = r.origIdx - deletedOrigs.filter((d) => d < r.origIdx!).length
      editCandidates.push({
        idx: shiftedIdx,
        range: toPriceRange(r),
        oldRange: { from: r.initial?.from ?? r.from, to: r.initial?.to ?? r.to },
      })
    }
    for (const ed of orderRangeEdits(editCandidates)) {
      rangeEdits.push({ ref, idx: ed.idx, range: ed.range, reason })
    }

    for (const r of row.ranges) {
      if (r.origIdx !== null || r.deleted) continue
      rangeAdds.push({ ref, range: toPriceRange(r), reason })
    }
  }

  return {
    supId: group.supId,
    supName: group.supName,
    pricingSave,
    rangeDels,
    rangeEdits,
    rangeAdds,
  }
}

/** 在刷新后的 project.parties 中定位目标条目下标（供 saveRange / deleteRange 使用） */
export function findPartyItemIndex(party: ProjParty | undefined, ref: RangeOpItemRef): number {
  if (!party) return -1
  if (ref.comboId) {
    const byId = party.items.findIndex((x) => x.comboId === ref.comboId)
    if (byId >= 0) return byId
  }
  const key = comboTextOf(ref.type, ref.unit, ref.stage)
  return party.items.findIndex((x) => comboTextOf(x.type, x.unit, x.stage) === key)
}
