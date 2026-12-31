// 项目双侧计价编辑草稿形状与纯构函数 (ProjEditDrawer/ProjNewModal 共用)
// 可选拆分语义: 客户计价行默认零执行明细; 支持手动添加(预设优先+全局字典)与快捷补齐缺失环节;
// 稳定 _uid 保证排序/筛选/重排不改变归属。
import type { ProjPricingBaseMount, ProjPricingDetail, ProjPricingRow, ProjPricingStage, Project } from '@/data/projects'
import { flatRowsOf, pricingRowLocked, stageDetails } from '@/biz/pricing'

/** 执行计价明细草稿 (src = 读侧回填, 取 id/comboId 与后端单源锁定态) */
export interface DetailDraft {
  _uid?: string
  src?: ProjPricingDetail | null
  type: string
  unit: string
  queue: string
  remark: string
  ap: string
  doneManual: string
  initialUnit?: string
  keyLocked?: boolean
  keyLockReasons?: string[]
  deleteLocked?: boolean
  deleteLockReasons?: string[]
  pricedSuppliers?: string[]
  mountedSuppliers?: string[]
  pricedBases?: string[]
  mountedBases?: string[]
  baseMounts?: ProjPricingBaseMount[]
  disabled: boolean
}

/** 执行环节草稿: 实际配置的执行环节及下属执行计价明细 */
export interface StageDraft {
  stage: string
  details: DetailDraft[]
}

/** 客户计价行草稿 (客户侧承接报价 + 执行环节明细 + 后端单源锁定态) */
export interface RowDraft {
  _uid?: string
  src?: ProjPricingRow | null
  locked?: boolean
  keyLocked?: boolean
  keyLockReasons?: string[]
  deleteLocked?: boolean
  deleteLockReasons?: string[]
  disabled: boolean
  type: string
  unit: string
  queue: string
  ar: string
  est: string
  people: string
  remark: string
  stages: StageDraft[]
}

/** 计价配置块草稿 = 一个选中客户环节 + 块内计价行 */
export interface BlockDraft {
  stageId: string
  rows: RowDraft[]
}

let draftSeq = 1
export function nextDraftUid(prefix = 'draft'): string {
  return `${prefix}-${draftSeq++}`
}

export function ensureRowUid(r: RowDraft): string {
  if (!r._uid) r._uid = nextDraftUid('cp')
  return r._uid
}

function ensureDetailUid(d: DetailDraft): string {
  if (!d._uid) d._uid = nextDraftUid('ed')
  return d._uid
}

function buildDetailDraft(d: ProjPricingDetail | null, row: ProjPricingRow | null, sp: ProjPricingStage | null): DetailDraft {
  const unit = d?.unit ?? row?.unit ?? ''
  const doneFallback = d?.done ?? sp?.done ?? 0
  return {
    _uid: nextDraftUid('ed'),
    src: d, type: d?.type ?? row?.type ?? '', unit,
    queue: d?.queue ?? row?.queue ?? '', remark: d?.remark ?? row?.remark ?? '',
    ap: d?.ap == null ? (sp?.ap == null ? '' : String(sp.ap)) : String(d.ap),
    doneManual: d?.doneManual == null ? (sp?.doneManual == null ? '' : String(sp.doneManual)) : String(d.doneManual),
    initialUnit: d ? unit : undefined,
    keyLocked: d?.keyLocked !== undefined ? d.keyLocked : (Number(doneFallback) || 0) > 0,
    keyLockReasons: d?.keyLockReasons ?? ((Number(doneFallback) || 0) > 0 ? ['已有完成量'] : []),
    deleteLocked: d?.deleteLocked !== undefined ? d.deleteLocked : (Number(doneFallback) || 0) > 0,
    deleteLockReasons: d?.deleteLockReasons ?? ((Number(doneFallback) || 0) > 0 ? ['已有完成量'] : []),
    pricedSuppliers: d?.pricedSuppliers ?? [],
    mountedSuppliers: d?.mountedSuppliers ?? [],
    pricedBases: d?.pricedBases ?? [],
    mountedBases: d?.mountedBases ?? [],
    baseMounts: d?.baseMounts ?? [],
    disabled: d?.disabled === true,
  }
}

/** 从已保存的客户计价行按原样还原执行环节 (绝不按预设自动补齐) */
export function buildSavedStageDrafts(r: ProjPricingRow): StageDraft[] {
  return r.stages
    .map((sp) => {
      const details = stageDetails(r, sp).map((d) => buildDetailDraft(d, r, sp))
      return { stage: sp.stage, details }
    })
    .filter((s) => s.details.length > 0)
}

export function buildRowDraft(project: Project | null, r: ProjPricingRow): RowDraft {
  const fallbackLocked = project ? pricingRowLocked(project, r) : false
  return {
    _uid: nextDraftUid('cp'),
    src: r, locked: fallbackLocked,
    keyLocked: r.keyLocked !== undefined ? r.keyLocked : false,
    keyLockReasons: r.keyLockReasons ?? [],
    deleteLocked: r.deleteLocked !== undefined ? r.deleteLocked : fallbackLocked,
    deleteLockReasons: r.deleteLockReasons ?? (fallbackLocked ? ['下属执行计价明细已有完成量或已被供应商挂载'] : []),
    disabled: r.disabled === true,
    type: r.type, unit: r.unit, queue: r.queue ?? '', ar: r.ar == null ? '' : String(r.ar),
    est: r.est === '' ? '' : String(r.est), people: String(r.people), remark: r.remark ?? '',
    stages: buildSavedStageDrafts(r),
  }
}

/** 新建客户计价行: 默认零条执行明细 (可选拆分) */
export function buildBlankRow(): RowDraft {
  return {
    _uid: nextDraftUid('cp'),
    src: null, locked: false, keyLocked: false, keyLockReasons: [], deleteLocked: false, deleteLockReasons: [],
    disabled: false,
    type: '', unit: '', queue: '', ar: '', est: '', people: '', remark: '',
    stages: [],
  }
}

export function buildBlankDetail(): DetailDraft {
  return {
    _uid: nextDraftUid('ed'),
    src: null, type: '', unit: '', queue: '', remark: '', ap: '', doneManual: '', disabled: false,
  }
}

/** 从来源客户计价行继承维度生成一条待填参考价的执行明细 */
export function buildInheritedDetail(row: RowDraft): DetailDraft {
  return {
    _uid: nextDraftUid('ed'),
    src: null,
    type: row.type,
    unit: row.unit,
    queue: row.queue,
    remark: row.remark,
    ap: '',
    doneManual: '',
    disabled: false,
  }
}

/** 客户计价行展示标签 (行号仅用于显示, 归属由 _uid/src.id 保证) */
export function rowDisplayLabel(row: RowDraft, rowNo: number, stageName: string): string {
  const dims = [row.type, row.unit, row.queue.trim()].filter(Boolean).join(' / ')
  return dims ? `#${rowNo} · ${stageName} · ${dims}` : `#${rowNo} · ${stageName}`
}

/** 手动添加执行环节: 同一来源下不重复建阶段, 重复时提示改用「＋明细」 */
export function addManualStage(row: RowDraft, stage: string): { ok: boolean; message?: string } {
  const name = stage.trim()
  if (!name) return { ok: false, message: '请选择要添加的执行环节' }
  if (row.stages.some((s) => s.stage === name)) {
    return { ok: false, message: `该来源行下已存在执行环节「${name}」，如需增加请点击「＋明细」` }
  }
  row.stages.push({ stage: name, details: [buildInheritedDetail(row)] })
  return { ok: true }
}

/** 快捷补齐: 仅追加目标行尚未添加的预设环节, 不覆盖/不重复/不影响其他来源行 */
export function quickFillMissingStages(row: RowDraft, presetStages: readonly string[]): number {
  const existing = new Set(row.stages.map((s) => s.stage))
  let added = 0
  for (const raw of presetStages) {
    const st = raw.trim()
    if (!st || existing.has(st)) continue
    row.stages.push({ stage: st, details: [buildInheritedDetail(row)] })
    existing.add(st)
    added++
  }
  return added
}

/** 删除一条执行明细: 删空该执行环节时一并移除该环节, 允许客户计价行最终零明细 */
export function removeDetailFromStage(row: RowDraft, stage: StageDraft, index: number): void {
  const detail = stage.details[index]
  if (!detail || detail.deleteLocked === true) return
  stage.details.splice(index, 1)
  if (!stage.details.length) {
    const si = row.stages.indexOf(stage)
    if (si >= 0) row.stages.splice(si, 1)
  }
}

/** 执行环节下拉候选: 本来源行预设优先, 其余全局字典环节在后 */
export function executionStageOptions(
  presetStages: readonly string[],
  dictStages: readonly string[],
): Array<{ v: string; t: string }> {
  const out: Array<{ v: string; t: string }> = []
  const seen = new Set<string>()
  for (const s of presetStages) {
    const name = s.trim()
    if (!name || seen.has(name)) continue
    seen.add(name)
    out.push({ v: name, t: `${name}（预设）` })
  }
  for (const s of dictStages) {
    const name = s.trim()
    if (!name || seen.has(name)) continue
    seen.add(name)
    out.push({ v: name, t: name })
  }
  return out
}

/** 实际配置的执行环节并集 (去重保序; 保存时传给后端/mock 轨的 stages) */
export function configuredStagesOf(blocks: readonly BlockDraft[]): string[] {
  const out: string[] = []
  for (const b of blocks) {
    for (const r of b.rows) {
      for (const s of r.stages) {
        if (s.details.length && !out.includes(s.stage)) out.push(s.stage)
      }
    }
  }
  return out
}

/** 收集因修改「计价单位」将被清空执行参考价或价格区间的供应商与基地名称 */
export function collectUnitResetTargets(blocks: BlockDraft[]): { suppliers: string[]; bases: string[] } {
  const suppliers = new Set<string>()
  const bases = new Set<string>()
  for (const b of blocks) {
    for (const r of b.rows) {
      for (const s of r.stages) {
        for (const d of s.details) {
          if (d.src && d.initialUnit && d.unit !== d.initialUnit && d.keyLocked !== true) {
            const sups = d.mountedSuppliers?.length ? d.mountedSuppliers : (d.pricedSuppliers ?? [])
            for (const sup of sups) suppliers.add(sup)
            const bs = d.mountedBases?.length ? d.mountedBases : (d.pricedBases ?? [])
            for (const base of bs) bases.add(base)
          }
        }
      }
    }
  }
  return { suppliers: Array.from(suppliers), bases: Array.from(bases) }
}

/** 收集因修改「计价单位」将被清空执行参考价或价格区间的供应商/基地名称 */
export function collectUnitResetSuppliers(blocks: BlockDraft[]): string[] {
  const t = collectUnitResetTargets(blocks)
  return Array.from(new Set([...t.suppliers, ...t.bases]))
}

export function unitResetTitle(t: { suppliers: string[]; bases: string[] }): string {
  if (t.suppliers.length && t.bases.length) return '修改计价单位将清空供应商与基地参考价'
  if (t.bases.length) return '修改计价单位将清空基地参考价'
  return '修改计价单位将清空供应商参考价'
}

export function unitResetConsequence(t: { suppliers: string[]; bases: string[] }): string {
  const parts: string[] = []
  if (t.suppliers.length) parts.push(`供应商：${t.suppliers.join('、')}`)
  if (t.bases.length) parts.push(`基地：${t.bases.join('、')}`)
  return `以下挂载方已配置执行参考价或价格区间，确认保存后将同步更新单位并清空其参考价与价格区间：${parts.join('；')}`
}

/** 检查待移除客户环节块中是否存在不可删的计价行/执行明细; 无则回 null */
export function blockedUncheckReason(blocks: BlockDraft[], nextStageIds: string[], nameOf: (id: string) => string): string | null {
  const locked = blocks.filter((b) => !nextStageIds.includes(b.stageId)
    && b.rows.some((r) => r.deleteLocked === true || r.stages.some((s) => s.details.some((d) => d.deleteLocked === true))))
  if (!locked.length) return null
  const reasons = Array.from(new Set(locked.flatMap((b) => b.rows.flatMap((r) => [
    ...(r.deleteLockReasons ?? []),
    ...r.stages.flatMap((s) => s.details.flatMap((d) => d.deleteLockReasons ?? [])),
  ]))))
  return `客户环节「${locked.map((b) => nameOf(b.stageId)).join('、')}」${reasons.length ? reasons.join('、') : '含不可删除的计价行'}，不能移除`
}

export function parseDraftNum(v: string): number | null {
  const n = Number(v)
  return v.trim() === '' || Number.isNaN(n) ? null : n
}

export function selectedStageIdsOf(p: Project): string[] {
  if (p.customerStageIds?.length) return [...p.customerStageIds]
  return p.customerStageId ? [p.customerStageId] : []
}

/** 维护弹窗初始化: 既有项目按原样还原 (零明细就保持零明细, 不按预设补齐) */
export function initEditBlocks(p: Project, ids: string[]): BlockDraft[] {
  const rows = flatRowsOf(p)
  return ids.map((id) => {
    const mine = rows.filter((r) => r.customerStageId === id).map((r) => buildRowDraft(p, r))
    return { stageId: id, rows: mine.length ? mine : [buildBlankRow()] }
  })
}

export function blocksToNewPricingRows(blocks: BlockDraft[], nameOf: (id: string) => string): ProjPricingRow[] {
  return blocks.flatMap((b) => b.rows.map((r) => ({
    customerStageId: b.stageId, customerStageName: nameOf(b.stageId),
    type: r.type, unit: r.unit, queue: r.queue.trim() || undefined, ar: parseDraftNum(r.ar), est: parseDraftNum(r.est) ?? '',
    people: parseDraftNum(r.people) ?? 0, remark: r.remark.trim() || undefined,
    stages: r.stages
      .filter((s) => s.details.length > 0)
      .map((s) => ({
        stage: s.stage,
        details: s.details.map((d) => ({
          type: d.type, unit: d.unit, queue: d.queue.trim() || null, remark: d.remark.trim() || null,
          ap: parseDraftNum(d.ap), doneManual: parseDraftNum(d.doneManual) ?? 0,
        })),
      })),
  })))
}

export function blocksToPricingRows(blocks: BlockDraft[], nameOf: (id: string) => string): ProjPricingRow[] {
  return blocks.flatMap((b) => b.rows.map((r) => ({
    id: r.src?.customerPricingId ?? r.src?.id, customerPricingId: r.src?.customerPricingId ?? r.src?.id,
    customerStageId: b.stageId, customerStageName: nameOf(b.stageId),
    type: r.type, unit: r.unit, queue: r.queue.trim() || undefined, ar: parseDraftNum(r.ar), est: parseDraftNum(r.est) ?? '',
    people: parseDraftNum(r.people) ?? 0, remark: r.remark.trim() || undefined,
    disabled: r.disabled,
    stages: r.stages
      .filter((s) => s.details.length > 0)
      .map((s) => ({
        stage: s.stage,
        details: s.details.map((d) => {
          ensureDetailUid(d)
          return {
            id: d.src?.id ?? d.src?.comboId ?? undefined, comboId: d.src?.comboId ?? d.src?.id ?? undefined,
            type: d.type, unit: d.unit, queue: d.queue.trim() || undefined, remark: d.remark.trim() || undefined,
            ap: parseDraftNum(d.ap), doneManual: parseDraftNum(d.doneManual) ?? 0,
            disabled: d.disabled,
          }
        }),
      })),
  })))
}
