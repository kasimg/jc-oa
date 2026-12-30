// 日报口径 (F73, 借 SRC/web/src/biz/daily.js 的「同一段代码」分层, BR-DR-5 同位)。
//
// 「汇总填写」(0924-2 第 1 条): 不按供应商分, 直接填项目当天的总量, sup 记 DAILY_ALL。
// 它只进**项目**的总量, 不进任何一家供应商 —— 各供应商当天按 0 计, 也就不会被带进
// 结算申请的默认数量 (结算是按供应商结的, 把说不清是谁干的量摊给某一家就是多结/少结)。
// 数据由调用方传进来, 本文件不 import reactive 数组 (biz 分层约定, OPT-13 同款)。
import type { DailyEntry, ProjItem, ProjParty, Project } from '@/data/projects'

export const DAILY_ALL = '__ALL__'
export const DAILY_ALL_NAME = '汇总填写（不分供应商）'
export const isDailyAll = (sid: string): boolean => sid === DAILY_ALL

function projDaily(p?: Project | null): DailyEntry[] {
  const d = p?.daily
  return Array.isArray(d) ? d : []
}

const dailyOnDate = (p: Project | null | undefined, date: string): DailyEntry[] =>
  projDaily(p).filter((d) => d.date === date)

/** 该项目有日报的全部日期, 降序 */
const dailyDates = (p: Project | null | undefined): string[] =>
  [...new Set(projDaily(p).map((d) => d.date))].sort((a, b) => String(b).localeCompare(String(a)))

/** 一条日报的日产量合计 */
function dailyEntryQty(e: DailyEntry): number {
  return e.items.reduce((s, i) => s + (Number(i.qty) || 0), 0)
}

/**
 * 合格率按**产量加权**, 不是几条日报的算术平均 (SRC biz/daily.js 同口径)。
 * 本仓 DailyEntry 的 quality 是条级值: 未填合格率的条目整条不参与加权 (分子分母都不进),
 * 否则等于把它当成 0%。
 */
export function weightedRate(entries: DailyEntry[]): number | null {
  let w = 0
  let n = 0
  for (const e of entries) {
    if (!e.quality && e.quality !== 0) continue
    const q = dailyEntryQty(e)
    w += q * (Number(e.quality) || 0)
    n += q
  }
  return n ? Math.round((w / n) * 10) / 10 : null
}

/** 投产人力合计 (heads 键=验收环节) */
function peopleSum(entries: DailyEntry[]): number {
  return entries.reduce((s, d) => s + Object.values(d.heads).reduce((t, n) => t + (Number(n) || 0), 0), 0)
}

/** 「汇总填写」的日报量 (不属于任何供应商) —— 项目总量要把它加上 */
export function dailyAllQty(p: Project | null | undefined): number {
  return projDaily(p).filter((d) => isDailyAll(d.sup)).reduce((s, d) => s + dailyEntryQty(d), 0)
}

/**
 * 供应商 × 「类型|单位」→ 日报量合计 (SRC biz/project.js `dailyDoneMap` 同口径)。
 * `month` 传 'YYYY-MM' 只算该月, 不传算全部。
 */
export function dailyDoneMap(p: Project | null | undefined, month = ''): Record<string, number> {
  const m: Record<string, number> = {}
  for (const d of projDaily(p)) {
    if (month && String(d.date || '').slice(0, 7) !== month) continue
    for (const i of d.items) {
      const k = `${d.sup}|${i.type}|${i.unit}`
      m[k] = (m[k] || 0) + (Number(i.qty) || 0)
    }
  }
  return m
}

/**
 * 一家供应商的计价明细带上**派生**完成量 = `baseDone` + Σ日报 (后端契约 §5-B 读侧同式:
 * 「不动计价 done 列 —— 完成量 = base_done + Σ日报 读侧现算」)。
 *
 * 同一个（类型 × 单位）在这家名下有两行（环节不同）时量**全记第一行**：日报分不出这批量
 * 是哪一行干的，平摊是编数，两行各记一份合计会翻倍 —— 翻倍那份一路算进应付 (SRC 同注释)。
 */
export function partyDoneItems(party: ProjParty, sums: Record<string, number>): ProjItem[] {
  const used = new Set<string>()
  return party.items.map((i) => {
    const k = `${party.sup}|${i.type}|${i.unit}`
    const daily = used.has(k) ? 0 : (sums[k] || 0)
    used.add(k)
    return { ...i, done: (Number(i.baseDone) || 0) + daily }
  })
}

interface DaySummary {
  rows: DailyEntry[]
  /** 数据类型 · 计价单位 → 当日量 */
  byUnit: Record<string, number>
  /** 验收环节 → 投产人力 */
  byStage: Record<string, number>
  /** 供应商 × 组合 归集行 (当日明细表; 单轨后 sup 恒 DAILY_ALL, 键形状不动) */
  supUnit: { sup: string, key: string, qty: number, rate: number | null }[]
  total: number
  rate: number | null
  people: number
}

/** 某项目某一天的日报汇总: 计价组合 / 环节维度 (汇总单轨: 供应商维度拆分与家数已收, 2026-10-18 定案7) */
export function daySummary(p: Project | null | undefined, date: string): DaySummary {
  const rows = dailyOnDate(p, date)
  const byUnit: Record<string, number> = {}
  const byStage: Record<string, number> = {}
  const supUnitMap = new Map<string, { sup: string, key: string, qty: number, recs: DailyEntry[] }>()
  for (const d of rows) {
    for (const i of d.items) {
      const v = Number(i.qty) || 0
      if (!v) continue
      const k = `${i.type} · ${i.unit}`
      byUnit[k] = (byUnit[k] || 0) + v
      const sk = `${d.sup}|${k}`
      let x = supUnitMap.get(sk)
      if (!x) {
        x = { sup: d.sup, key: k, qty: 0, recs: [] }
        supUnitMap.set(sk, x)
      }
      x.qty += v
      x.recs.push(d)
    }
    for (const [stage, n] of Object.entries(d.heads)) {
      if (Number(n)) byStage[stage] = (byStage[stage] || 0) + (Number(n) || 0)
    }
  }
  return {
    rows,
    byUnit,
    byStage,
    supUnit: [...supUnitMap.values()].map((x) => ({ sup: x.sup, key: x.key, qty: x.qty, rate: weightedRate(x.recs) })),
    total: rows.reduce((s, d) => s + dailyEntryQty(d), 0),
    rate: weightedRate(rows),
    people: peopleSum(rows),
  }
}

interface DailyDayRow {
  date: string
  qty: number
  rate: number | null
  people: number
  n: number
}

/** 日报页签的行: 一天一行 (0924-01 起页签列表按天分组) */
export const dailyRows = (p: Project | null | undefined): DailyDayRow[] =>
  dailyDates(p).map((date) => {
    const sum = daySummary(p, date)
    return { date, qty: sum.total, rate: sum.rate, people: sum.people, n: sum.rows.length }
  })

/** 一家供应商可填的计价组合 (本仓 items 即组合行) */
export function fillCombos(p: Project | null | undefined, sup: string): ProjItem[] {
  return (p?.parties || []).find((x) => x.sup === sup)?.items || []
}

/** 「汇总填写」可填的组合 = 全部供应商计价明细的并集 (按 类型|单位 去重, SRC dailyAllCombos 同口径) */
export function dailyAllCombos(p: Project | null | undefined): ProjItem[] {
  const seen = new Set<string>()
  const out: ProjItem[] = []
  for (const x of p?.parties || []) {
    for (const i of x.items) {
      const k = `${i.type}|${i.unit}`
      if (seen.has(k)) continue
      seen.add(k)
      out.push(i)
    }
  }
  return out
}

/** 投产人力按验收环节归集: 组合行上的 stage ∪ 项目验收环节配置 (SRC fillStages 同口径; 汇总=全供应商并集) */
export function fillStages(p: Project | null | undefined, sup: string): string[] {
  const fromProj = (p?.stages || []).filter(Boolean)
  if (isDailyAll(sup)) {
    return [...new Set((p?.parties || []).flatMap((x) => fillStages(p, x.sup)).concat(fromProj))]
  }
  const fromItems = fillCombos(p, sup).map((i) => i.stage).filter(Boolean)
  return [...new Set([...fromItems, ...fromProj])]
}
