// 自绘日期/月份/时间/区间日历纯函数 (ADR 0028 工单 02)
// 零 DOM / 零 Pinia 依赖，主站与供应商门户共用安全。

export type DateFieldKind = 'date' | 'datetime' | 'time' | 'month' | 'year'
export type RangePresetKey = 'thisMonth' | 'lastMonth' | 'last7' | 'last30' | 'thisQuarter' | 'thisYear'

export interface CalendarCell {
  ymd: string
  day: number
  inMonth: boolean
  isToday: boolean
}

export interface RangePresetItem {
  key: RangePresetKey
  label: string
}

export const WEEKDAYS = ['一', '二', '三', '四', '五', '六', '日'] as const

export const RANGE_PRESETS: readonly RangePresetItem[] = [
  { key: 'thisMonth', label: '本月' },
  { key: 'lastMonth', label: '上月' },
  { key: 'last7', label: '近7天' },
  { key: 'last30', label: '近30天' },
  { key: 'thisQuarter', label: '本季度' },
  { key: 'thisYear', label: '本年' },
]

export const MONTH_RANGE_PRESETS: readonly RangePresetItem[] = [
  { key: 'thisMonth', label: '本月' },
  { key: 'lastMonth', label: '上月' },
  { key: 'thisQuarter', label: '本季度' },
  { key: 'thisYear', label: '本年' },
]

const YMD_RE = /^(\d{4})-(\d{2})-(\d{2})$/
const YM_RE = /^(\d{4})-(\d{2})$/
const HM_RE = /^(\d{2}):(\d{2})(?::\d{2})?$/

export function pad2(n: number): string {
  return String(n).padStart(2, '0')
}

export function formatYmd(y: number, m: number, d: number): string {
  return `${y}-${pad2(m)}-${pad2(d)}`
}

export function formatYm(y: number, m: number): string {
  return `${y}-${pad2(m)}`
}

export function todayYmd(refDate = new Date()): string {
  return formatYmd(refDate.getFullYear(), refDate.getMonth() + 1, refDate.getDate())
}

export function todayYm(refDate = new Date()): string {
  return formatYm(refDate.getFullYear(), refDate.getMonth() + 1)
}

export function parseYmd(s: string): { y: number; m: number; d: number } | null {
  const m = YMD_RE.exec((s || '').trim().slice(0, 10))
  if (!m) return null
  return { y: Number(m[1]), m: Number(m[2]), d: Number(m[3]) }
}

export function parseYm(s: string): { y: number; m: number } | null {
  const m = YM_RE.exec((s || '').trim().slice(0, 7))
  if (!m) return null
  return { y: Number(m[1]), m: Number(m[2]) }
}

export function parseHm(s: string): { h: number; m: number } | null {
  const m = HM_RE.exec((s || '').trim())
  if (!m) return null
  const h = Number(m[1])
  const min = Number(m[2])
  if (h < 0 || h > 23 || min < 0 || min > 59) return null
  return { h, m: min }
}

export function shiftMonth(y: number, m: number, delta: number): { y: number; m: number } {
  const total = y * 12 + (m - 1) + delta
  const ny = Math.floor(total / 12)
  const nm = ((total % 12) + 12) % 12 + 1
  return { y: ny, m: nm }
}

/** 生成 6×7 = 42 格周一为首的月历矩阵 */
export function monthGrid(y: number, m: number, refDate = new Date()): CalendarCell[] {
  const first = new Date(y, m - 1, 1)
  // JS getDay(): 0=周日..6=周六 → 转为周一=0..周日=6
  const lead = (first.getDay() + 6) % 7
  const today = todayYmd(refDate)
  const cells: CalendarCell[] = []
  for (let i = 0; i < 42; i++) {
    const dt = new Date(y, m - 1, 1 - lead + i)
    const cy = dt.getFullYear()
    const cm = dt.getMonth() + 1
    const cd = dt.getDate()
    const ymd = formatYmd(cy, cm, cd)
    cells.push({
      ymd,
      day: cd,
      inMonth: cy === y && cm === m,
      isToday: ymd === today,
    })
  }
  return cells
}

/** 自动按先后排序，防起止倒挂 */
export function normalizeRange(a: string, b: string): { start: string; end: string } {
  if (a && b && a > b) return { start: b, end: a }
  return { start: a, end: b }
}

function fmtDateObj(d: Date): string {
  return formatYmd(d.getFullYear(), d.getMonth() + 1, d.getDate())
}

export function rangePresetOf(key: RangePresetKey, refDate = new Date()): { start: string; end: string } {
  const y = refDate.getFullYear()
  const m = refDate.getMonth()
  if (key === 'thisMonth') {
    return {
      start: fmtDateObj(new Date(y, m, 1)),
      end: fmtDateObj(new Date(y, m + 1, 0)),
    }
  }
  if (key === 'lastMonth') {
    return {
      start: fmtDateObj(new Date(y, m - 1, 1)),
      end: fmtDateObj(new Date(y, m, 0)),
    }
  }
  if (key === 'last7') {
    return {
      start: fmtDateObj(new Date(y, m, refDate.getDate() - 6)),
      end: fmtDateObj(refDate),
    }
  }
  if (key === 'last30') {
    return {
      start: fmtDateObj(new Date(y, m, refDate.getDate() - 29)),
      end: fmtDateObj(refDate),
    }
  }
  if (key === 'thisQuarter') {
    const qStart = Math.floor(m / 3) * 3
    return {
      start: fmtDateObj(new Date(y, qStart, 1)),
      end: fmtDateObj(new Date(y, qStart + 3, 0)),
    }
  }
  return { start: `${y}-01-01`, end: `${y}-12-31` }
}

export function defaultPlaceholderOf(kind: DateFieldKind): string {
  if (kind === 'month') return '选择月份'
  if (kind === 'datetime') return '选择日期时间'
  if (kind === 'time') return '选择时间'
  if (kind === 'year') return '选择年份'
  return '选择日期'
}
