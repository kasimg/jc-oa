// 看板的时间分段与统计口径 (OPT-13, 借 SRC/web/src/biz/board.js)。
//
// 两张看板 (/board /boardfin) 共用这一份。「口径本身才是看板的产品」—— 图怎么画可以换,
// 「合格率按产量加权」换一种算法就是另一个数字 (SRC/biz/board.js:1-7)。所以这些函数住在 biz:
// 数据由调用方传进来, 不 import reactive 数组, 页面也不许再抄一份判定 (原站的「按月/按年」
// 文案就在两个视图里各抄了一遍跨年阈值, 那正是 SRC 自己踩过的坑)。
// src/data/boards.ts 原样再导出, 既有引用方不动 import 路径。
import type { DailyEntry, Project } from '@/data/projects'

/** 时间分段 (当年 / 近 N 年, to 恒为今天)。today 由调用方给, 方便测试与服务端时间对齐 —— SRC rangeSpan */
interface BoardSeg { key: string, label: string, from: string, to: string }

export function segs(now = new Date()): BoardSeg[] {
  const y = now.getFullYear()
  const to = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
  return [
    { key: 'year', label: `当年（${y}-01 ~ ${to.slice(0, 7)}）`, from: `${y}-01-01`, to },
    { key: 'y10', label: '近 10 年', from: `${y - 9}-01-01`, to },
    { key: 'y5', label: '近 5 年', from: `${y - 4}-01-01`, to },
    { key: 'y3', label: '近 3 年', from: `${y - 2}-01-01`, to },
  ]
}

type BucketBy = 'month' | 'year'

/**
 * 时间桶：跨度不足 3 个年份按月，≥3 个年份按年（SRC/biz/board.js:35 同式 y1-y0>=2；F132 改齐，
 * 旧判据 y0!==y1 在「恰好跨 2 个自然年」的手选区间上两实现分桶不同）。四档分段（当年/近 3/5/10 年）
 * 之外支持手选起止日，跨 2 个自然年仍按月归集（365 根柱子等于没有 X 轴的同一逻辑）。
 */
export function spanBuckets(from: string, to: string): { by: BucketBy, keys: string[] } {
  const y0 = Number(from.slice(0, 4))
  const y1 = Number(to.slice(0, 4))
  if (y1 - y0 >= 2) {
    const keys: string[] = []
    for (let y = y0; y <= y1; y++) keys.push(`${y}`)
    return { by: 'year', keys }
  }
  const keys: string[] = []
  // SRC 同款双循环：跨年的按月区间补齐中间年份的月份桶（旧判据跨年即切年，此分支从未接过跨年输入）
  for (let y = y0; y <= y1; y++) {
    const m0 = y === y0 ? Number(from.slice(5, 7)) : 1
    const m1 = y === y1 ? Number(to.slice(5, 7)) : 12
    for (let m = m0; m <= m1; m++) keys.push(`${y}-${String(m).padStart(2, '0')}`)
  }
  return { by: 'month', keys }
}

/** 一条日期落在哪个桶的键上 */
export function bucketOf(date: string, by: BucketBy): string {
  return by === 'year' ? date.slice(0, 4) : date.slice(0, 7)
}

/** 图卡标题用的粒度词 —— 与 spanBuckets 同一条判据，页面不再各自 slice 年份比一次 */
export function bucketWord(from: string, to: string): '按月' | '按年' {
  return spanBuckets(from, to).by === 'year' ? '按年' : '按月'
}

/** 一条日报的产量合计 */
export function dailyQty(d: DailyEntry): number {
  return d.items.reduce((s, i) => s + i.qty, 0)
}

/**
 * 合格率 = 日报按产量加权，不是算术平均 (SRC weightedRate board.js:80-95)。
 * 算术平均会让一条 10 件的日报和一条 10 万件的日报同权；没有任何日报可加权时返回 ''，
 * 不返回 0 —— 「没数据」和「合格率是 0」是两回事。
 */
export function qualityOf(entries: DailyEntry[]): number | '' {
  let num = 0
  let den = 0
  for (const d of entries) {
    const q = dailyQty(d)
    if (d.quality !== '' && q > 0) {
      num += q * d.quality
      den += q
    }
  }
  return den > 0 ? Math.round(num / den) : ''
}

/** 投入人力 = 日报投产人力合计（照抄原站口径，不含项目内部成员数） */
export function headsOf(entries: DailyEntry[]): number {
  return entries.reduce((s, d) => s + Object.values(d.heads).reduce((x, h) => x + h, 0), 0)
}

/** 收入 = 承接价 ar × 完成量（null 价记 0，同 projectAp 惯例） */
export function projIncome(p: Project): number {
  return p.pricing.reduce((s, r) => s + (r.ar ?? 0) * (r.done ?? 0), 0)
}

/** 时间区间合法性（SRC/biz/board.js:24 同式）：起止都有且 to >= from。空串/缺省都算不合法 */
export function spanValid(sp: { from?: string, to?: string } | null): boolean {
  return !!(sp && sp.from && sp.to && sp.to >= sp.from)
}

// F131 看板状态记在本地，切页回来口径不变（SRC Board.vue:56-62 / BoardFin.vue:65-71 同款）。
// 两张看板共用同一组键：业务筛选在 /board 点过刷新，切到 /boardfin 草稿还是同一份。
const LS_PREFIX = 'oa.board.'

/** 读看板本地状态；坏值（JSON 坏/空）回落默认值 */
export function boardLSRead<T>(k: string, d: T): T {
  try {
    const v: unknown = JSON.parse(localStorage.getItem(LS_PREFIX + k) || 'null')
    return (v ?? d) as T
  } catch {
    return d
  }
}

/** 写看板本地状态；隐私模式写不进就放弃，不影响本次会话 */
export function boardLSWrite(k: string, v: unknown): void {
  try {
    localStorage.setItem(LS_PREFIX + k, JSON.stringify(v))
  } catch {
    // 写不进就算了
  }
}
