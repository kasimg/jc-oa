// 项目计价与应付口径 (OPT-13, 借 SRC/web/src/biz/project.js 的分层: 「口径的家在 biz」)。
//
// 数据一律由调用方传进来 —— 本文件不 import 任何 reactive 数组, 因此能脱离全局 mock 单测,
// 也绝不会出现「看板上和在项目详情里算出两个数」的情况 (SRC/biz/board.js:67-70 的戒律)。
// src/data/projects.ts 原样再导出这几个函数, 既有引用方 (视图 / boards / 测试) 不动 import 路径。
import type { PriceRange, PricingRow, ProjCombo, ProjItem, ProjLine, ProjLineInput, ProjPricingBaseMount, ProjPricingDetail, ProjPricingRow, ProjPricingStage, Project } from '@/data/projects'
import { parseDec } from '@/biz/decimal'
import { dailyAllQty, isDailyAll } from '@/biz/daily'
import { todayText } from '@/utils/format'
import { effectiveText } from '@/biz/money'

/** 区间为闭区间、日粒度; 命中判定按「自然月与区间有重叠」—— 实测原站 2026-08-06~ 的区间对周期月 2026-08 判命中 */
export function rangeAtMonth(item: ProjItem, ym: string): PriceRange | null {
  const parts = ym.split('-').map(Number)
  const y = parts[0] || 0
  const m = parts[1] || 0
  if (!y || !m) return null
  const first = `${ym}-01`
  const last = `${ym}-${String(new Date(y, m, 0).getDate()).padStart(2, '0')}`
  return item.ranges?.find((rg) => rg.from <= last && rg.to >= first) ?? null
}

/** 结算周期月取价: 区间是唯一价格源; 无区间的条目按 legacy 单一价(长期有效)读; 有区间未命中 = 无价格(不是 0) */
export function priceAtMonth(item: ProjItem, ym: string): number | null {
  if (!item.ranges?.length) return item.ap
  return rangeAtMonth(item, ym)?.ap ?? null
}

/** 某月的末日 (照 SRC biz/price.js `monthEndDay`: 用 `new Date(y, m, 0)` 的本地分量, 不走 UTC) */
export function monthLastDay(ym: string): string {
  const parts = ym.split('-').map(Number)
  const y = parts[0] || 0
  const m = parts[1] || 0
  if (!y || !m) return ''
  return `${ym}-${String(new Date(y, m, 0).getDate()).padStart(2, '0')}`
}

/** 条目全部生效区间按起始日升序; 无 ranges 的 legacy 条目合成一条覆盖全时段的档 (SRC biz/price.js `itemRanges`) */
function itemRangesSorted(item: ProjItem): PriceRange[] {
  const rs = (item.ranges ?? []).filter(Boolean).slice()
  if (rs.length) return rs.sort((a, b) => String(a.from).localeCompare(String(b.from)))
  if (item.ap == null) return []
  return [{ ap: item.ap, ar: null, from: '1970-01-01', to: '2099-12-31', note: '迁移前的单一价' }]
}

/** 与某自然月重叠的全部档位 (照 SRC biz/price.js `rangesOfMonth`: 重叠即命中) */
export function rangesOfMonth(item: ProjItem, ym: string): PriceRange[] {
  if (!/^\d{4}-\d{2}$/.test(ym)) return []
  const first = `${ym}-01`
  const last = monthLastDay(ym)
  return itemRangesSorted(item).filter((rg) => rg.from <= last && rg.to >= first)
}

/** 区间与该月重叠的天数 (月区间被裁到月首月末; 非法日期记 0) */
export function rangeDaysInMonth(rg: PriceRange, ym: string): number {
  const first = `${ym}-01`
  const last = monthLastDay(ym)
  if (!first || !last || !rg.from || !rg.to) return 0
  const start = rg.from > first ? rg.from : first
  const end = rg.to < last ? rg.to : last
  const a = Date.parse(`${start}T00:00:00`)
  const b = Date.parse(`${end}T00:00:00`)
  if (Number.isNaN(a) || Number.isNaN(b) || b < a) return 0
  return Math.floor((b - a) / 86_400_000) + 1
}

/** 该月跨了两档及以上价格区间 (调价落在这个月里 → 弹窗要说清按哪档带的价) */
export function splitMonthRange(item: ProjItem, ym: string): boolean {
  return rangesOfMonth(item, ym).length > 1
}

/** 该月生效价所在的那一档 (照 SRC biz/price.js `priceAt`: 跨档取覆盖天数最多者, 不取第一条命中) */
export function priceAtMonthRange(item: ProjItem, ym: string): PriceRange | null {
  const rs = rangesOfMonth(item, ym)
  const head = rs[0]
  if (!head) return null
  return rs.reduce((a, b) => (rangeDaysInMonth(b, ym) > rangeDaysInMonth(a, ym) ? b : a), head)
}

/** 现金口径现价: 今天落在区间的执行价; 未命中回退条目 flat ap (两者皆空 = 非零价不计) */
export function itemApNow(item: ProjItem, today = todayText()): number | null {
  const hit = item.ranges?.find((rg) => rg.from <= today && today <= rg.to)
  return hit ? hit.ap : item.ap
}

/** 日期加一天 (照 SRC biz/price.js:26)。用本地日期分量, 不走 toISOString —— UTC+8 下它会把日期回退一天 */
export function dayAfter(day: string): string {
  const d = new Date(`${day}T00:00:00`)
  if (Number.isNaN(d.getTime())) return ''
  d.setDate(d.getDate() + 1)
  const p = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

/** 首尾相接 (前一条止 +1 天 = 后一条起) —— 合法且是最常见的调价写法, 时间线上给一个「接续」小标 */
export function rangesAdjacent(a?: PriceRange | null, b?: PriceRange | null): boolean {
  return !!a && !!b && dayAfter(a.to) === b.from
}

/** 时间线展示用区间: 无 ranges 的 legacy 条目渲染伪区间 1970-01-01 ~ 2099-12-31 (原站按「长期有效」读, 不挂生效中 badge) */
export function displayRanges(item: ProjItem): PriceRange[] {
  if (item.ranges?.length) return item.ranges
  if (item.ap == null) return []
  return [{ ap: item.ap, ar: null, from: '1970-01-01', to: '2099-12-31', note: '迁移前的单一价' }]
}

/** 项目完成量 = 各供应商条目 done 之和 + 「汇总填写」的日报量 (后者不属于任何供应商,
 *  各供应商那边记 0, 项目这边不加就凭空少一块 —— SRC biz/project.js projDone 同口径, F73) */
export function projectDone(p: Project): number {
  return p.parties.reduce((sum, q) => sum + q.items.reduce((s, i) => s + i.done, 0), 0) + dailyAllQty(p)
}

/** 分单位执行完成量 (不混加不同单位): 供应商条目 done + 汇总日报量, 按执行单位分别求和 */
export function projectDoneByUnit(p: Project): Array<{ unit: string, done: number }> {
  const m = new Map<string, number>()
  const add = (unit: string, n: number): void => {
    if (!unit) return
    m.set(unit, (m.get(unit) ?? 0) + (Number(n) || 0))
  }
  for (const q of p.parties) for (const i of q.items) add(i.unit, i.done)
  for (const d of p.daily ?? []) {
    if (!isDailyAll(d.sup)) continue
    for (const i of d.items) add(i.unit, i.qty)
  }
  return [...m].map(([unit, done]) => ({ unit, done })).sort((a, b) => a.unit.localeCompare(b.unit))
}

/** 客户预估量 = 计价配置行 est 之和 (平铺 pricingRows 按逻辑行只算一次, 不因环节数翻倍; 老行回退组合行/平铺 pricing[]) */
export function projectEst(p: Project): number {
  if (p.pricingRows?.length) return p.pricingRows.reduce((s, r) => s + (typeof r.est === 'number' ? r.est : 0), 0)
  const combos = (p.lines ?? []).flatMap((l) => l.combos)
  if (combos.length) return combos.reduce((s, c) => s + (typeof c.est === 'number' ? c.est : 0), 0)
  return p.pricing.reduce((s, r) => s + (typeof r.est === 'number' ? r.est : 0), 0)
}

/** 组合行完成量 = baseDone + doneManual (后端 done 同口径, 缺键按 0) */
export function comboDone(c: ProjCombo): number {
  return (Number(c.baseDone) || 0) + (Number(c.doneManual) || 0)
}

/** 一级明细完成量 = Σ 组合行 done (只读 rollup 守恒, 禁一级独立写量) */
export function lineDone(l: ProjLine): number {
  return l.combos.reduce((s, c) => s + comboDone(c), 0)
}

/** 组合行因子值显示: 按模板因子序拼值 (无模板时按 vals 原序), 空值不占位; 一个值都没有 = '—' */
export function comboValsText(vals: Record<string, string>, factorCodes: string[] = []): string {
  const codes = factorCodes.length ? factorCodes : Object.keys(vals)
  const parts = codes.map((code) => vals[code] ?? '').filter((v) => v !== '')
  return parts.length ? parts.join(' · ') : '—'
}

/** 提交形状 → 行形状归一 (mock 轨与后端 upsert 同义: 已有 id 的行/组合行保留 baseDone, 新行给合成 id;
 *  一级 done = Σ 组合行 done 只读 rollup —— 冻累计不得被前端回传抹平, 故 baseDone 只读不回写) */
export function linesFromInputs(inputs: ProjLineInput[], prev: ProjLine[] = []): ProjLine[] {
  const oldCombos = prev.flatMap((l) => l.combos)
  return inputs.map((l, i) => {
    const combos = l.combos.map((c, j): ProjCombo => {
      const baseDone = oldCombos.find((x) => x.id && x.id === c.id)?.baseDone ?? 0
      const doneManual = Number(c.doneManual) || 0
      const ap = c.ap === '' || c.ap == null ? null : c.ap
      return {
        id: c.id ?? `combo-${i + 1}-${j + 1}`, vals: { ...c.vals }, est: c.est, ap, baseDone, doneManual,
        done: baseDone + doneManual, sortNo: j, remark: c.remark ?? null, queue: c.queue ?? null,
        ar: c.ar ?? null, people: c.people ?? 0,
      }
    })
    return { id: l.id ?? `line-${i + 1}`, stage: l.stage, templateId: l.templateId, sortNo: i, done: combos.reduce((s, c) => s + (c.done ?? 0), 0), combos }
  })
}

/** 三层组合行签名 (计价调整留痕判据): 因子取值/预估/执行价/手填完成量有变即变 (完成量随日报动, 不入签名) */
export function linesSig(lines: ProjLine[] = []): string {
  return lines.map((l) => `${l.stage}|${l.templateId ?? ''}|${l.combos.map((c) => `${Object.values(c.vals).join('/')}|${c.est}|${c.ap ?? ''}|${c.doneManual ?? ''}`).join(',')}`).join(';')
}

/** 应付 = Σ 各供应商条目 done × 当前生效价 (价格区间上线后的本仓自定口径, 原站 done 全 0 无从实测) */
export function projectAp(p: Project, today?: string): number {
  return p.parties.reduce((sum, q) => sum + q.items.reduce((s, i) => s + i.done * (itemApNow(i, today) ?? 0), 0), 0)
}

/** 供应商人数 = 各计价行 people 之和 (平铺 pricingRows 按逻辑行只算一次; 0924 起成员页签改成现算, 不再显 0) */
export function projSupplierPeople(p: Project): number {
  if (p.pricingRows?.length) return p.pricingRows.reduce((s, r) => s + (Number(r.people) || 0), 0)
  return p.pricing.reduce((s, r) => s + (Number(r.people) || 0), 0)
}

/** 总人力 = 内部成员 + 各计价组合的供应商人数 (SRC biz/settle.js:267 projPeople 同口径) */
export function projPeople(p: Project): number {
  return (Number(p.insiders) || 0) + projSupplierPeople(p)
}

// ──── 平铺计价表单 (2026-12-16 回旧版): 顶部客户环节多选 → 每块多条计价行 → 按执行环节拆价/完成量 ────
/** 后端自动挂的默认组合模板 (mock 轨同口径, 常量单源) */
const PROJ_DEFAULT_TEMPLATE_ID = '1'
const PROJ_DEFAULT_TEMPLATE_NAME = '数据类型×单位'
/** 固定两因子 code; 组合行 vals 含其它键 = 自定义维度 (旧表单暂不支持, PRJ-0062) */
const PROJ_FIXED_FACTORS = ['data_type', 'unit']
export const QUEUE_MAX = 100
export const REMARK_MAX = 500

export interface CustomerStageDef { id: string; name: string; stages: string[] }

/** 所选客户环节执行环节并集, 去重保序 (项目 stages 回写口径) */
export function unionStages(ids: string[], defs: CustomerStageDef[]): string[] {
  const out: string[] = []
  for (const id of ids) {
    for (const s of defs.find((d) => d.id === id)?.stages ?? []) if (!out.includes(s)) out.push(s)
  }
  return out
}

/** 客户环节执行环节重叠查重 (全局唯一约束, PRJ-0063 前端同口径): 返回首个共享环节的两项, null = 无冲突 */
export function stageOverlap(ids: string[], defs: CustomerStageDef[]): { aId: string; aName: string; bId: string; bName: string; stage: string } | null {
  const seen = new Map<string, { id: string; name: string }>()
  for (const id of ids) {
    const def = defs.find((d) => d.id === id)
    for (const s of def?.stages ?? []) {
      const hit = seen.get(s)
      if (hit && hit.id !== id) return { aId: hit.id, aName: hit.name, bId: id, bName: def?.name ?? id, stage: s }
      seen.set(s, { id, name: def?.name ?? id })
    }
  }
  return null
}

/** 文本去首尾空白 (判重/展示同口径) */
function trimText(v: string | null | undefined): string {
  return (v ?? '').trim()
}

/** 阶段下执行计价明细 (新读形状 details 优先; 兼容旧单格回退一条明细) */
export function stageDetails(r: ProjPricingRow, s: ProjPricingStage): ProjPricingDetail[] {
  if (s.details && s.details.length) return s.details
  if (s.details) return []
  return [{
    id: s.comboId, comboId: s.comboId, customerPricingId: r.customerPricingId ?? r.id,
    type: r.type, unit: r.unit, queue: r.queue ?? '', remark: r.remark ?? '',
    ap: s.ap ?? null, baseDone: s.baseDone ?? 0, doneManual: s.doneManual ?? 0, done: s.done ?? 0,
  }]
}

/** 执行计价明细维度组键 (类型 + 单位 + 队列 + 备注; 去首尾空白后逐字比较) */
function detailDimKey(d: Pick<ProjPricingDetail, 'type' | 'unit' | 'queue' | 'remark'>): string {
  return JSON.stringify([d.type.trim(), d.unit.trim(), trimText(d.queue), trimText(d.remark)])
}

/** 平铺入参必填/重复/超长校验单源 (客户行 + 执行环节明细); 空数组 = 通过 */
export function flatPricingMissing(rows: ReadonlyArray<ProjPricingRow>, stageName: (id: string) => string): string[] {
  const out: string[] = []
  const seen = new Map<string, Set<string>>()
  rows.forEach((r, i) => {
    if (!r.type) out.push(`第 ${i + 1} 条计价行未填写数据类型`)
    if (!r.unit) out.push(`第 ${i + 1} 条计价行未填写计价单位`)
    if ((r.queue ?? '').length > QUEUE_MAX) out.push('队列过长')
    if ((r.remark ?? '').length > REMARK_MAX) out.push('备注过长')
    if (r.type && r.unit) {
      const set = seen.get(r.customerStageId) ?? new Set<string>()
      const key = detailDimKey(r)
      if (set.has(key)) {
        const dims = [r.type, r.unit, trimText(r.queue) && `队列：${trimText(r.queue)}`, trimText(r.remark) && `备注：${trimText(r.remark)}`]
          .filter(Boolean).join(' · ')
        out.push(`客户环节「${stageName(r.customerStageId)}」中「${dims}」重复`)
      }
      set.add(key)
      seen.set(r.customerStageId, set)
    }
    r.stages.forEach((s) => {
      const details = stageDetails(r, s)
      if (!details.length) {
        out.push(`第 ${i + 1} 条计价行的执行环节「${s.stage}」至少需要一条执行计价明细`)
        return
      }
      const seenDetail = new Set<string>()
      details.forEach((d, di) => {
        if (!d.type) out.push(`第 ${i + 1} 条计价行执行环节「${s.stage}」第 ${di + 1} 条明细未填写数据类型`)
        if (!d.unit) out.push(`第 ${i + 1} 条计价行执行环节「${s.stage}」第 ${di + 1} 条明细未填写计价单位`)
        if ((d.queue ?? '').length > QUEUE_MAX) out.push('队列过长')
        if ((d.remark ?? '').length > REMARK_MAX) out.push('备注过长')
        if (!d.type || !d.unit) return
        const key = detailDimKey(d)
        if (seenDetail.has(key)) {
          out.push(`第 ${i + 1} 条计价行执行环节「${s.stage}」中执行计价明细重复`)
        }
        seenDetail.add(key)
      })
    })
  })
  return out
}

/** 项目含自定义维度组合行 (固定两因子之外的因子值) → 旧表单暂不支持, 禁保存 (PRJ-0062) */
export function isCustomDimProject(p: Project): boolean {
  return (p.lines ?? []).some((l) => l.combos.some((c) => Object.keys(c.vals).some((k) => !PROJ_FIXED_FACTORS.includes(k))))
}

/** 平铺行锁 (PRJ-0044 同口径): 任一执行计价明细有完成量或已被供应商挂载 → 行锁 */
export function pricingRowLocked(p: Project, row: ProjPricingRow): boolean {
  const mounted = new Set(p.parties.flatMap((q) => q.items.map((i) => i.comboId)).filter(Boolean))
  const legacyMounted = (stage: string, d: ProjPricingDetail): boolean =>
    p.parties.some((q) => q.items.some((i) => i.stage === stage
      && i.type === (d.type || row.type) && i.unit === (d.unit || row.unit)))
  return row.stages.some((s) => stageDetails(row, s).some((d) => {
    const id = d.comboId || d.id
    return (Number(d.done) || 0) > 0 || (!!id && mounted.has(id))
      || (!id && legacyMounted(s.stage, d))
  }))
}

/** 执行计价明细有效可用性 (ADR 0013): 父客户计价行未停用 AND 明细自身未停用; 未在 pricingRows 中命中的老项目视为可用 */
export function comboAvailable(p: Pick<Project, 'pricingRows'>, comboId?: string): boolean {
  if (!comboId) return true
  for (const r of p.pricingRows ?? []) {
    for (const s of r.stages) {
      const d = stageDetails(r, s).find((x) => x.id === comboId || x.comboId === comboId)
      if (d) return r.disabled !== true && d.disabled !== true && d.available !== false
    }
  }
  return true
}

/** 组合行队列 / 计价备注 (V307 发起结算明细展示用): 优先执行计价明细本身 */
export function comboMetaOf(p: Pick<Project, 'pricingRows' | 'lines'>, comboId: string): { queue: string, pricingRemark: string } {
  if (!comboId) return { queue: '', pricingRemark: '' }
  for (const l of p.lines ?? []) {
    const c = l.combos.find((x) => x.id === comboId)
    if (c) return { queue: c.queue ?? '', pricingRemark: c.remark ?? '' }
  }
  for (const r of p.pricingRows ?? []) {
    for (const s of r.stages) {
      const d = stageDetails(r, s).find((x) => x.id === comboId || x.comboId === comboId)
      if (d) return { queue: d.queue ?? '', pricingRemark: d.remark ?? '' }
    }
  }
  return { queue: '', pricingRemark: '' }
}

/** 执行计价明细的项目执行参考价 (供应商无当期价时的第二预填源) */
export function projectRefPriceOf(p: Pick<Project, 'pricingRows' | 'lines'>, comboId: string): number | null {
  if (!comboId) return null
  for (const r of p.pricingRows ?? []) {
    for (const s of r.stages) {
      const d = stageDetails(r, s).find((x) => x.id === comboId || x.comboId === comboId)
      if (d) return d.ap == null || d.ap === '' ? null : Number(d.ap)
    }
  }
  for (const l of p.lines ?? []) {
    const c = l.combos.find((x) => x.id === comboId)
    if (c && c.ap != null && c.ap !== '') return Number(c.ap)
  }
  return null
}

/** 条目维度文案: 执行环节 · 因子值 · 队列：… · 备注：… (队列/备注为空省略) */
export function comboDimLabel(stage: string, valsText: string, queue?: string | null, remark?: string | null): string {
  const parts = [stage, valsText].filter(Boolean)
  const q = trimText(queue)
  const r = trimText(remark)
  if (q) parts.push(`队列：${q}`)
  if (r) parts.push(`备注：${r}`)
  return parts.join(' · ')
}

/** 执行价文案: effectiveText 口径 (≤2 位补足两位, >2 位保留完整精度), 空 = 价未定 */
export function comboApText(ap?: number | string | '' | null): string {
  return ap == null || ap === '' ? '价未定' : effectiveText(ap, '价未定')
}

/** 供应商下拉条目文案 (统一口径): 维度 + 执行价 (始终展示) */
export function comboOptionLabel(stage: string, valsText: string, queue: string | null | undefined,
  remark: string | null | undefined, ap?: number | '' | null): string {
  return `${comboDimLabel(stage, valsText, queue, remark)} · 执行价：${comboApText(ap)}`
}

/** 计价配置展示条目 (一条 = 一条执行计价明细); 列表与表格统一吃这一份 */
export interface PricingItem {
  key: string
  comboId: string
  customerStageId: string
  customerStageName: string
  customerType: string
  customerUnit: string
  customerQueue: string
  customerRemark: string
  customerFirst: boolean
  stage: string
  type: string
  unit: string
  queue: string
  remark: string
  ar: number | null
  est: number | ''
  people: number
  ap: number | null
  done: number
  valsText: string
  keyLocked: boolean
  keyLockReasons: string[]
  deleteLocked: boolean
  deleteLockReasons: string[]
  mountedBases: string[]
  pricedBases: string[]
  baseMounts: ProjPricingBaseMount[]
}

/** 项目计价条目展开: 每条执行计价明细一条 (独立类型/单位/队列/备注/执行参考价/完成量);
 *  排序 = 客户环节块序 → 执行环节序 → 明细原序; 无 lines 老项目回退平铺/旧 pricing[] */
export function pricingItemsOf(p: Project, templateCodes: (templateId?: string) => string[] = () => []): PricingItem[] {
  const comboInfo = new Map<string, { vals: Record<string, string>; templateId?: string; comboRank: number }>()
  const stageRank = new Map<string, number>()
  ;(p.lines ?? []).forEach((l, li) => {
    if (!stageRank.has(l.stage)) stageRank.set(l.stage, li)
    l.combos.forEach((c, ci) => {
      if (c.id) comboInfo.set(c.id, { vals: c.vals, templateId: l.templateId, comboRank: ci })
    })
  })
  const csOrder = p.customerStageIds?.length ? p.customerStageIds : (p.customerStageId ? [p.customerStageId] : [])
  const csRank = (csId: string, fallback: number): number => {
    const i = csOrder.indexOf(csId)
    return i >= 0 ? i : 1000 + fallback
  }
  const flat = flatRowsOf(p)
  const entries: Array<{ item: PricingItem; sort: number[] }> = []
  flat.forEach((r, ri) => {
    const csId = r.customerStageId
    let customerFirst = true
    r.stages.forEach((s, si) => {
      stageDetails(r, s).forEach((d, di) => {
        const comboId = d.comboId || d.id || ''
        const info = comboId ? comboInfo.get(comboId) : undefined
        const valsText = info ? comboValsText(info.vals, templateCodes(info.templateId))
          : ([d.type || r.type, d.unit || r.unit].filter(Boolean).join(' · ') || '—')
        entries.push({
          item: {
            key: comboId || `${ri}-${si}-${di}`,
            comboId,
            customerStageId: csId,
            customerStageName: r.customerStageName ?? '',
            customerType: trimText(r.type),
            customerUnit: trimText(r.unit),
            customerQueue: trimText(r.queue),
            customerRemark: trimText(r.remark),
            customerFirst,
            stage: s.stage,
            type: d.type || r.type,
            unit: d.unit || r.unit,
            queue: trimText(d.queue ?? r.queue),
            remark: trimText(d.remark ?? r.remark),
            ar: r.ar ?? null,
            est: r.est,
            people: Number(r.people) || 0,
            ap: d.ap == null || d.ap === '' ? null : Number(d.ap),
            done: Number(d.done ?? s.done) || 0,
            valsText,
            keyLocked: d.keyLocked === true,
            keyLockReasons: d.keyLockReasons ?? [],
            deleteLocked: d.deleteLocked === true,
            deleteLockReasons: d.deleteLockReasons ?? [],
            mountedBases: d.mountedBases ?? [],
            pricedBases: d.pricedBases ?? [],
            baseMounts: d.baseMounts ?? [],
          },
          sort: [csRank(csId, ri), stageRank.get(s.stage) ?? 100000 + ri, di, info?.comboRank ?? si, ri * 1000 + si * 10 + di],
        })
        customerFirst = false
      })
    })
  })
  return entries.sort((a, b) => {
    for (let i = 0; i < a.sort.length; i++) {
      const d = (a.sort[i] ?? 0) - (b.sort[i] ?? 0)
      if (d !== 0) return d
    }
    return 0
  }).map((e) => e.item)
}

/** 读侧平铺行: 优先服务端 pricingRows; 缺键的老行回退三层组合行聚合 (按维度组), 再回退旧 pricing[] (每行一格) */
export function flatRowsOf(p: Project): ProjPricingRow[] {
  if (p.pricingRows?.length) return p.pricingRows
  const csId = p.customerStageIds?.[0] ?? p.customerStageId ?? ''
  const csName = p.customerStageNames?.[0] ?? p.customerStageName ?? ''
  const lines = (p.lines ?? []).filter((l) => l.combos.length)
  if (lines.length) {
    const rows: ProjPricingRow[] = []
    for (const l of lines) {
      for (const c of l.combos) {
        const type = c.vals.data_type ?? ''
        const unit = c.vals.unit ?? ''
        const rowKey = detailDimKey({ type, unit, queue: c.queue, remark: c.remark })
        let row = rows.find((r) => r.customerStageId === csId && detailDimKey(r) === rowKey)
        if (!row) {
          row = {
            id: `cp-${rows.length + 1}`, customerPricingId: `cp-${rows.length + 1}`,
            customerStageId: csId, customerStageName: csName, type, unit, queue: c.queue ?? null,
            ar: c.ar ?? p.ar ?? null, est: c.est, people: c.people ?? 0, remark: c.remark ?? null, stages: [],
          }
          rows.push(row)
        }
        const detail: ProjPricingDetail = {
          id: c.id, comboId: c.id, customerPricingId: row.id, type, unit, queue: c.queue ?? null,
          remark: c.remark ?? null, ap: c.ap ?? null, baseDone: c.baseDone ?? 0,
          doneManual: c.doneManual ?? 0, done: comboDone(c),
        }
        row.stages.push({
          stage: l.stage, comboId: c.id, ap: c.ap ?? null, baseDone: c.baseDone ?? 0,
          doneManual: c.doneManual ?? 0, done: comboDone(c), details: [detail],
        })
      }
    }
    return rows
  }
  return p.pricing.map((r, i) => ({
    id: `cp-${i + 1}`, customerPricingId: `cp-${i + 1}`,
    customerStageId: csId, customerStageName: csName, type: r.type, unit: r.unit, queue: null, ar: r.ar ?? null,
    est: r.est, people: Number(r.people) || 0, remark: r.remark ?? null,
    stages: [{
      stage: r.stage, ap: r.ap ?? null, baseDone: 0, doneManual: r.done ?? 0, done: r.done ?? 0,
      details: [{ id: `combo-${i + 1}`, comboId: `combo-${i + 1}`, customerPricingId: `cp-${i + 1}`,
        type: r.type, unit: r.unit, queue: null, remark: r.remark ?? null, ap: r.ap ?? null,
        baseDone: 0, doneManual: r.done ?? 0, done: r.done ?? 0 }],
    }],
  }))
}

interface FlatPricingResult {
  lines: ProjLine[]
  pricingRows: ProjPricingRow[]
  pricing: PricingRow[]
  stages: string[]
  ar: number | null
}

/** 平铺双侧计价入参 → 执行环节行 + 客户计价行/执行明细读视图 (mock 轨; 与服务端 V346 写链同口径):
 *  每客户计价行按所选客户环节展开执行环节, 每环节至少一条明细; 明细独立类型/单位/队列/备注/参考价/完成量;
 *  已有明细按 id 或同环节 4 元组匹配保 id/baseDone。 */
export function flatPricingWrite(
  customerStages: string[], defs: CustomerStageDef[], rows: ProjPricingRow[], prevLines: ProjLine[] = [],
): FlatPricingResult {
  const stages = unionStages(customerStages, defs)
  const prevByStage = new Map<string, ProjLine[]>()
  for (const l of prevLines) {
    const list = prevByStage.get(l.stage) ?? []
    list.push(l)
    prevByStage.set(l.stage, list)
  }
  const lines: ProjLine[] = []
  const pricingRows: ProjPricingRow[] = rows.map((r, ri) => {
    const def = defs.find((d) => d.id === r.customerStageId)
    const rowId = r.id || r.customerPricingId || `cp-${ri + 1}`
    const rowStages = (def?.stages ?? (r.stages.length ? r.stages.map((s) => s.stage) : stages)).map((st, si) => {
      const input = r.stages.find((s) => s.stage === st)
      const rawDetails: ProjPricingDetail[] = input?.details?.length
        ? input.details
        : input
          ? [{ type: r.type, unit: r.unit, queue: r.queue ?? '', remark: r.remark ?? '', ap: input.ap ?? null, doneManual: input.doneManual ?? 0, comboId: input.comboId }]
          : [{ type: r.type, unit: r.unit, queue: r.queue ?? '', remark: r.remark ?? '', ap: null, doneManual: 0 }]
      const combos: ProjCombo[] = rawDetails.map((d, di) => {
        const dimKey = detailDimKey({ type: d.type || r.type, unit: d.unit || r.unit, queue: d.queue ?? r.queue, remark: d.remark ?? r.remark })
        const prev = (prevByStage.get(st) ?? []).flatMap((l) => l.combos).find((c) =>
          ((d.id || d.comboId) && c.id === (d.id || d.comboId))
          || (detailDimKey({ type: c.vals.data_type ?? '', unit: c.vals.unit ?? '', queue: c.queue, remark: c.remark }) === dimKey
            && (!d.id && !d.comboId)))
        const baseDone = prev?.baseDone ?? (Number(d.baseDone) || 0)
        const doneManual = Number(d.doneManual) || 0
        const id = prev?.id ?? d.id ?? d.comboId ?? `combo-${ri + 1}-${si + 1}-${di + 1}`
        return {
          id, vals: { data_type: d.type || r.type, unit: d.unit || r.unit }, est: 0,
          ap: d.ap == null || d.ap === '' ? null : Number(d.ap),
          baseDone, doneManual, done: baseDone + doneManual, sortNo: di,
          remark: trimText(d.remark ?? r.remark) || null, queue: trimText(d.queue ?? r.queue) || null,
          ar: null, people: 0,
        }
      })
      lines.push({
        id: `line-${ri + 1}-${si + 1}`, stage: st, templateId: PROJ_DEFAULT_TEMPLATE_ID,
        templateName: PROJ_DEFAULT_TEMPLATE_NAME, sortNo: si,
        done: combos.reduce((sum, c) => sum + (c.done ?? 0), 0), combos,
      })
      const details: ProjPricingDetail[] = rawDetails.map((d, di) => {
        const c = combos[di]!
        return {
          id: c.id, comboId: c.id, customerPricingId: rowId,
          type: d.type || r.type, unit: d.unit || r.unit,
          queue: trimText(d.queue ?? r.queue) || null, remark: trimText(d.remark ?? r.remark) || null,
          ap: c.ap ?? null, baseDone: c.baseDone ?? 0, doneManual: c.doneManual ?? 0, done: c.done ?? 0,
          disabled: d.disabled === true,
        }
      })
      const first = details[0]
      return {
        stage: st, comboId: first?.comboId ?? first?.id, ap: first?.ap ?? null,
        baseDone: first?.baseDone ?? 0, doneManual: first?.doneManual ?? 0, done: first?.done ?? 0, details,
      }
    })
    return {
      id: rowId, customerPricingId: rowId,
      customerStageId: r.customerStageId, customerStageName: r.customerStageName || def?.name || '',
      type: r.type, unit: r.unit, queue: trimText(r.queue) || null, ar: r.ar ?? null, est: r.est,
      people: Number(r.people) || 0, remark: trimText(r.remark) || null, stages: rowStages,
      disabled: r.disabled === true,
    }
  })
  const pricing: PricingRow[] = pricingRows.flatMap((r) => r.stages.flatMap((s) =>
    stageDetails(r, s).map((d) => ({
      type: d.type || r.type, unit: d.unit || r.unit, stage: s.stage, est: r.est, ap: d.ap == null || d.ap === '' ? null : Number(d.ap),
      ar: r.ar ?? null, done: Number(d.done) || 0, people: r.people, remark: d.remark ?? r.remark ?? null,
    }))))
  return { lines, pricingRows, pricing, stages, ar: pricingRows[0]?.ar ?? null }
}

// ──── 调价原因口径 (ADR 0013): 首次报价免原因, 变更已有承接单价/执行参考价须真实原因 ────
export const PRICE_CHANGE_REASON_MSG = '修改已有报价必须填写调价原因'

function priceNum(v: unknown): number | null {
  return v == null || v === '' ? null : Number(v)
}

function samePrice(a: unknown, b: unknown): boolean {
  const da = a == null || a === '' ? null : parseDec(a as string | number)
  const db = b == null || b === '' ? null : parseDec(b as string | number)
  if (da === null || db === null) return da === db
  return da.int === db.int && da.scale === db.scale
}

function rowKeyOf(r: ProjPricingRow): string {
  return String(r.customerPricingId ?? r.id ?? '')
}

/** 项目平铺保存是否改动了已有承接单价或执行参考价 (调用方需据此要求原因) */
export function projectPricingNeedsReason(prev: Project | null, rows: ReadonlyArray<ProjPricingRow>): boolean {
  if (!prev) return false
  const oldRows = flatRowsOf(prev)
  for (const row of rows) {
    const old = oldRows.find((r) => rowKeyOf(r) === rowKeyOf(row))
    if (!old) continue
    if (old.ar != null && !samePrice(old.ar, row.ar)) return true
    const oldDetails = old.stages.flatMap((s) => stageDetails(old, s))
    for (const s of row.stages) {
      for (const d of stageDetails(row, s)) {
        const did = d.id ?? d.comboId
        const oldD = did ? oldDetails.find((x) => x.id === did || x.comboId === did) : undefined
        if (oldD && oldD.ap != null && !samePrice(oldD.ap, d.ap)) return true
      }
    }
  }
  return false
}

export function supplierItemHasPrice(item: Pick<ProjItem, 'ap' | 'ranges'>): boolean {
  return item.ap != null || (item.ranges ?? []).some((r) => r.ap != null)
}

/** 供应商计价保存是否改动已有执行参考价/区间 (清空区间、改价、移除已有价条目均算; preserveRanges=true 保留区间不触发误报) */
export function supplierPricingNeedsReason(
  items: ReadonlyArray<ProjItem>,
  rows: ReadonlyArray<{ comboId?: string; type: string; unit: string; stage: string; ap: number | null; preserveRanges?: boolean }>,
): boolean {
  const keyOf = (x: { comboId?: string; type?: string | null; unit?: string | null; stage?: string | null }): string =>
    x.comboId ? `c:${x.comboId}` : `d:${(x.type ?? '').trim()}|${(x.unit ?? '').trim()}|${(x.stage ?? '').trim()}`
  const olds = new Map(items.map((i) => [keyOf(i), i]))
  const kept = new Set(rows.map(keyOf))
  for (const item of items) {
    if (!kept.has(keyOf(item)) && supplierItemHasPrice(item)) return true
  }
  for (const row of rows) {
    if (row.preserveRanges) continue
    const old = olds.get(keyOf(row))
    if (!old) continue
    if ((old.ranges ?? []).length > 0) return true
    if (old.ap != null && !samePrice(old.ap, row.ap)) return true
  }
  return false
}

/** 已有供应商参考价/区间时, 新增/编辑/删除区间须填原因 */
export function rangeEntryNeedsReason(item: Pick<ProjItem, 'ap' | 'ranges'> | null): boolean {
  return !!item && supplierItemHasPrice(item)
}

/** 基地挂载与参考价保存是否改动了已有参考价 (首次报价免原因; 修改/清空/取消挂载已有报价必填原因) */
export function basePricingNeedsReason(
  prev: ReadonlyArray<Pick<ProjPricingBaseMount, 'baseId' | 'ap'>>,
  next: ReadonlyArray<{ baseId: string; ap: number | string | null }>,
): boolean {
  const oldByBase = new Map(prev.map((b) => [b.baseId, b]))
  const kept = new Set(next.map((b) => b.baseId))
  for (const old of prev) {
    if (!kept.has(old.baseId) && priceNum(old.ap) !== null) return true
  }
  for (const item of next) {
    const old = oldByBase.get(item.baseId)
    if (old && priceNum(old.ap) !== null && !samePrice(old.ap, item.ap)) return true
  }
  return false
}

/** 挂载基地及执行参考价摘要文案 */
export function baseMountSummary(baseMounts: ReadonlyArray<ProjPricingBaseMount>): string {
  if (!baseMounts.length) return '—'
  return baseMounts.map((b) => `${b.baseName}（${comboApText(b.ap)}）`).join('、')
}

export function detailLockText(r: { keyLocked?: boolean; deleteLocked?: boolean }): string {
  if (r.keyLocked) return '已生业务锁定'
  if (r.deleteLocked) return '仅挂载禁删'
  return '可编辑'
}

export function detailLockTone(r: { keyLocked?: boolean; deleteLocked?: boolean }): 'down' | 'warn' | 'up' {
  if (r.keyLocked) return 'down'
  if (r.deleteLocked) return 'warn'
  return 'up'
}

export function detailLockReasonText(r: {
  keyLocked?: boolean
  keyLockReasons?: ReadonlyArray<string>
  deleteLocked?: boolean
  deleteLockReasons?: ReadonlyArray<string>
}): string {
  if (r.keyLocked) return r.keyLockReasons?.join('、') || '已生业务锁定（变更请停用并新增）'
  if (r.deleteLocked) return r.deleteLockReasons?.join('、') || '已挂载（不可直接删除，可改类型/单位）'
  return '未挂载且未生业务'
}

// 勾验收环节不连带生成/删改计价行 (环节闸定案 5, 2026-10-18): 环节只圈计价行 stage 下拉的可选范围,
// 行由用户手动新增。原先「选环节自动带出同名计价行」的联动已裁 —— 后端 PRJ-0027 拒「行 stage 不在
// 环节集合」, 自动带出会让「环节后改」的表单悄悄留下越界行被闸拦。
// 2026-12-15 V297 三层补刀: 新建弹窗也改三层后, 旧平铺行表单草稿零消费者, 已删。
