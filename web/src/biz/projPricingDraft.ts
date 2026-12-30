// 项目双侧计价编辑草稿形状与纯构函数 (ProjEditDrawer/ProjNewModal 共用)
import type { ProjPricingBaseMount, ProjPricingDetail, ProjPricingRow, ProjPricingStage, Project } from '@/data/projects'
import { pricingRowLocked, stageDetails } from '@/biz/pricing'

/** 执行计价明细草稿 (src = 读侧回填, 取 id/comboId 与后端单源锁定态) */
export interface DetailDraft {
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

/** 执行环节草稿: 每个执行环节默认一条空明细, 可多条 */
export interface StageDraft {
  stage: string
  details: DetailDraft[]
}

/** 客户计价行草稿 (客户侧承接报价 + 执行环节明细 + 后端单源锁定态) */
export interface RowDraft {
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

/** 计价配置块草稿 = 一个选中客户环节 + 块内计价行 (至少一条) */
export interface BlockDraft {
  stageId: string
  rows: RowDraft[]
}

function buildDetailDraft(d: ProjPricingDetail | null, row: ProjPricingRow | null, sp: ProjPricingStage | null): DetailDraft {
  const unit = d?.unit ?? row?.unit ?? ''
  const doneFallback = d?.done ?? sp?.done ?? 0
  return {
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

export function buildStageDrafts(r: ProjPricingRow | null, sts: string[]): StageDraft[] {
  return sts.map((st) => {
    const sp = r?.stages.find((x) => x.stage === st) ?? null
    const details = sp ? stageDetails(r!, sp).map((d) => buildDetailDraft(d, r, sp)) : [buildDetailDraft(null, r, null)]
    return { stage: st, details: details.length ? details : [buildDetailDraft(null, r, sp)] }
  })
}

export function buildRowDraft(project: Project | null, r: ProjPricingRow, sts: string[]): RowDraft {
  const fallbackLocked = project ? pricingRowLocked(project, r) : false
  return {
    src: r, locked: fallbackLocked,
    keyLocked: r.keyLocked !== undefined ? r.keyLocked : false,
    keyLockReasons: r.keyLockReasons ?? [],
    deleteLocked: r.deleteLocked !== undefined ? r.deleteLocked : fallbackLocked,
    deleteLockReasons: r.deleteLockReasons ?? (fallbackLocked ? ['下属执行计价明细已有完成量或已被供应商挂载'] : []),
    disabled: r.disabled === true,
    type: r.type, unit: r.unit, queue: r.queue ?? '', ar: r.ar == null ? '' : String(r.ar),
    est: r.est === '' ? '' : String(r.est), people: String(r.people), remark: r.remark ?? '',
    stages: buildStageDrafts(r, sts),
  }
}

export function buildBlankRow(sts: string[]): RowDraft {
  return {
    src: null, locked: false, keyLocked: false, keyLockReasons: [], deleteLocked: false, deleteLockReasons: [],
    disabled: false,
    type: '', unit: '', queue: '', ar: '', est: '', people: '', remark: '',
    stages: buildStageDrafts(null, sts),
  }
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

export function blocksToPricingRows(blocks: BlockDraft[], nameOf: (id: string) => string): ProjPricingRow[] {
  return blocks.flatMap((b) => b.rows.map((r) => ({
    id: r.src?.customerPricingId ?? r.src?.id, customerPricingId: r.src?.customerPricingId ?? r.src?.id,
    customerStageId: b.stageId, customerStageName: nameOf(b.stageId),
    type: r.type, unit: r.unit, queue: r.queue.trim() || undefined, ar: parseDraftNum(r.ar), est: parseDraftNum(r.est) ?? '',
    people: parseDraftNum(r.people) ?? 0, remark: r.remark.trim() || undefined,
    disabled: r.disabled,
    stages: r.stages.map((s) => ({
      stage: s.stage,
      details: s.details.map((d) => ({
        id: d.src?.id ?? d.src?.comboId ?? undefined, comboId: d.src?.comboId ?? d.src?.id ?? undefined,
        type: d.type, unit: d.unit, queue: d.queue.trim() || undefined, remark: d.remark.trim() || undefined,
        ap: parseDraftNum(d.ap), doneManual: parseDraftNum(d.doneManual) ?? 0,
        disabled: d.disabled,
      })),
    })),
  })))
}
