// 填报总览判据 (刀A-2, 2026-11-12; 照 settleBatch.ts 模式): 「组头 + 人×任务行」扁平列表派生、
// 展开迷你矩阵日期列、考勤对照词、单格历史词 —— 分组与判据单源, 纯规则不碰 reactive 数组。
// 组键 = 任务 id, 人行键 = 任务×员工 (总览页展开键集与点结核对弹窗共用)。
import type { BaseDailyLogRow, BaseFillDayCell, BaseFillGroup, BaseFillMemberRow } from '@/data/base'

/** 列表行 = 任务组头 或 人×任务汇总行 (SettleRecordPanel「批次汇总行 + 明细」ListRow 同构;
 *  组头行带组内人行合计 —— 填报/缺填/修改次数三列组头与成员行同列对齐) */
export type FillListRow =
  | { kind: 'task', key: string, g: BaseFillGroup, filledDays: number, missingDays: number, editCount: number }
  | { kind: 'member', key: string, g: BaseFillGroup, m: BaseFillMemberRow }

/** 组头行键 (T: 前缀防与成员键撞) */
export function fillTaskKey(taskId: string): string {
  return `T:${taskId}`
}

/** 人×任务行键 (展开键集用; 同一人多任务各成一行) */
export function fillMemberKey(taskId: string, empId: string): string {
  return `T:${taskId}:E:${empId}`
}

/** 扁平列表: 每组先组头后人行 (组序 = 服务端返回序; 组头合计 = 组内人行求和) */
export function fillListRows(groups: readonly BaseFillGroup[]): FillListRow[] {
  const out: FillListRow[] = []
  for (const g of groups) {
    out.push({
      kind: 'task',
      key: fillTaskKey(g.task.id),
      g,
      filledDays: g.members.reduce((s, m) => s + m.filledDays, 0),
      missingDays: g.members.reduce((s, m) => s + m.missingDays, 0),
      editCount: g.members.reduce((s, m) => s + m.editCount, 0),
    })
    for (const m of g.members) {
      out.push({ kind: 'member', key: fillMemberKey(g.task.id, m.empId), g, m })
    }
  }
  return out
}

/** 月天数 (ym = yyyy-MM; 非法折 30 防死循环, 调用方日期来自日期控件值域) */
function daysInMonth(ym: string): number {
  const y = Number(ym.slice(0, 4))
  const m = Number(ym.slice(5, 7))
  return m >= 1 && m <= 12 && y > 0 ? new Date(y, m, 0).getDate() : 30
}

/** 下一个月键 (ym = yyyy-MM) */
function nextMonth(ym: string): string {
  const y = Number(ym.slice(0, 4))
  const m = Number(ym.slice(5, 7))
  return m === 12 ? `${y + 1}-01` : `${ym.slice(0, 4)}-${String(m + 1).padStart(2, '0')}`
}

/** 展开矩阵日期列: [from, to] 闭区间逐日 (yyyy-MM-dd; 空/倒序区间折空) */
export function matrixDays(from: string, to: string): string[] {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(to) || from > to) {
    return []
  }
  const out: string[] = []
  let ym = from.slice(0, 7)
  let day = Number(from.slice(8, 10))
  const endYm = to.slice(0, 7)
  const endDay = Number(to.slice(8, 10))
  while (ym < endYm || (ym === endYm && day <= endDay)) {
    out.push(`${ym}-${String(day).padStart(2, '0')}`)
    day += 1
    if (day > daysInMonth(ym)) {
      ym = nextMonth(ym)
      day = 1
    }
  }
  return out
}

/** 日期→格 (量/锁态; 无报量日查无) */
export function cellMapOf(cells: readonly BaseFillDayCell[]): Map<string, BaseFillDayCell> {
  return new Map(cells.map((c) => [c.date, c]))
}

/** 格显示值 (无报量 = 空串, 可编辑格从空起填) */
export function cellDisplayQty(cell: BaseFillDayCell | undefined): string {
  return cell?.qty ?? ''
}

/** 考勤对照词 (出勤 vs 填报; attendDays null = 考勤月报未落档, 显式缺口不折 0) */
export function attendDiffText(attendDays: number | null, filledDays: number): string {
  if (attendDays == null) return '考勤未落档'
  return `出勤 ${attendDays} 天 / 填报 ${filledDays} 天${attendDays === filledDays ? '' : ` · 差 ${Math.abs(attendDays - filledDays)} 天`}`
}

/** 对账 Σ超量 (人行 overQty 字符串数字归一求和; 弹窗底合计用) */
export function reconOverTotal(rows: readonly { overQty: string }[]): number {
  return rows.reduce((sum, r) => sum + (Number(r.overQty) || 0), 0)
}

/** 单格保存量归一: 空串 = 停报 0 (日报端点 qty 必填非负, 清格即报 0) */
export function cellSaveQty(v: string | number): number {
  const n = Number(v)
  return Number.isFinite(n) ? Math.max(0, n) : 0
}

/** 单格历史词 (▲浮层条目: 首报「新增 N」, 覆盖「旧 → 新」, 代改带操作人) */
export function dailyLogText(row: Pick<BaseDailyLogRow, 'oldQty' | 'newQty' | 'selfFlag' | 'operatorName'>): string {
  const head = row.oldQty == null ? `新增 ${row.newQty}` : `${row.oldQty} → ${row.newQty}`
  return row.selfFlag ? head : `${head}（${row.operatorName} 代改）`
}
