// 日报结算数据层 (V287 / V487 按考勤组独立) — 人事端「考勤 → 日报结算」签:
//   读 GET /api/report-settle?year=&month=&groupId= (键 reportSettle; 壳 rows[0] = 月视图; 无点 REPORT-1019)
//   写 POST /api/work-report/settle/recalc|confirm|cancel-confirm|adjust
//   (点 report.settle.recalc/confirm/adjust; 重算/确认/取消确认带 groupId; 确认返回 confirmed=false 时两个名单 = 需再次确认的前列示)。
// 月视图 = 考勤组×周期月头状态 + 周期窗口 + 一人一行 (应交/按时/系统次数/未到截止/待排班 + 人事调整 + 结算次数/金额 + tip 日期与历次微调)。
// 契约照 server com.jc.oa.report.dto.ReportSettle*View; 判码收口 helpers, 写反馈走视图 submitWithToast。
import { get, post } from '@/api/http'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { REPORT_API_ON } from '@/data/report'
import { reqSeq } from '@/utils/reqSeq'

/** 日期 tip 行 (迟交带首交时刻 HH:mm; 其余 time 空串) */
interface ReportSettleDate {
  date: string
  time: string
}

/** 历次微调留痕行 */
interface ReportSettleAdjust {
  at: string
  by: string
  lateDelta: number
  missDelta: number
  reason: string
}

/** 一人一行 (tip 数据齐) */
export interface ReportSettleRow {
  rowId: string
  employeeId: string
  employeeName: string
  shouldDays: number
  onTimeDays: number
  lateCount: number
  missCount: number
  pendingCount: number
  unscheduledCount: number
  adjLate: number
  adjMiss: number
  settleLateCount: number
  settleMissCount: number
  lateAmount: string
  missAmount: string
  totalAmount: string
  lateDates: ReportSettleDate[]
  missDates: ReportSettleDate[]
  pendingDates: ReportSettleDate[]
  unscheduledDates: ReportSettleDate[]
  adjusts: ReportSettleAdjust[]
}

/** 月视图 (status 0 未确认 / 1 已确认; currentMonth = 当前周期未结束仅预览) */
export interface ReportSettleMonth {
  year: number
  month: number
  status: number
  statusText: string
  currentMonth: boolean
  confirmed: boolean
  /** 起算月 YYYY-MM (服务端单源; 缺省/脏值 = 空串) */
  startMonth: string
  /** 所属考勤组 (V487 按组独立) */
  groupId: string
  groupName: string
  /** 周期窗口 YYYY-MM-DD (保密区排班制组 = 上月21~本月20) */
  periodStart: string
  periodEnd: string
  rows: ReportSettleRow[]
}

/** 确认结果 (confirmed=false 时看两个名单再点一次) */
export interface ReportSettleConfirmResult {
  confirmed: boolean
  leaveMissNames: string[]
  changedNames: string[]
  message: string
}

const text = (v: unknown): string => (v === null || v === undefined ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function datesOf(raw: unknown): ReportSettleDate[] {
  return (Array.isArray(raw) ? raw : []).map((r) => {
    const row = r as Record<string, unknown>
    return { date: text(row.date), time: text(row.time) }
  }).filter((d) => d.date)
}

function rowOf(raw: Record<string, unknown>): ReportSettleRow {
  return {
    rowId: text(raw.rowId),
    employeeId: text(raw.employeeId),
    employeeName: text(raw.employeeName),
    shouldDays: num(raw.shouldDays),
    onTimeDays: num(raw.onTimeDays),
    lateCount: num(raw.lateCount),
    missCount: num(raw.missCount),
    pendingCount: num(raw.pendingCount),
    unscheduledCount: num(raw.unscheduledCount),
    adjLate: num(raw.adjLate),
    adjMiss: num(raw.adjMiss),
    settleLateCount: num(raw.settleLateCount),
    settleMissCount: num(raw.settleMissCount),
    lateAmount: text(raw.lateAmount),
    missAmount: text(raw.missAmount),
    totalAmount: text(raw.totalAmount),
    lateDates: datesOf(raw.lateDates),
    missDates: datesOf(raw.missDates),
    pendingDates: datesOf(raw.pendingDates),
    unscheduledDates: datesOf(raw.unscheduledDates),
    adjusts: (Array.isArray(raw.adjusts) ? raw.adjusts : []).map((a) => {
      const item = a as Record<string, unknown>
      return {
        at: text(item.at), by: text(item.by),
        lateDelta: num(item.lateDelta), missDelta: num(item.missDelta), reason: text(item.reason),
      }
    }),
  }
}

function monthOf(raw: Record<string, unknown>): ReportSettleMonth {
  return {
    year: num(raw.year),
    month: num(raw.month),
    status: num(raw.status),
    statusText: text(raw.statusText),
    currentMonth: raw.currentMonth === true,
    confirmed: raw.confirmed === true,
    startMonth: text(raw.startMonth),
    groupId: text(raw.groupId),
    groupName: text(raw.groupName),
    periodStart: text(raw.periodStart),
    periodEnd: text(raw.periodEnd),
    rows: (Array.isArray(raw.rows) ? raw.rows : []).map(rowOf),
  }
}

/** yyyy-MM → 月序号 (跨年可直比); 脏值/空 = null */
function monthIndex(value: string): number | null {
  const m = /^(\d{4})-(\d{2})$/.exec(value)
  if (!m) return null
  const month = Number(m[2])
  return month >= 1 && month <= 12 ? Number(m[1]) * 12 + month - 1 : null
}

/** 选中月早于起算月 (startMonth 空/脏 = 否, 起算月判断只认服务端值) */
export function isBeforeStart(year: number, month: number, startMonth: string): boolean {
  const start = monthIndex(startMonth)
  return start !== null && year * 12 + month - 1 < start
}

/** 默认月夹取: 起算月未到保持上月; 已到取 max(上月, 起算月) */
export function clampDefaultMonth(prevYear: number, prevMonth: number, startMonth: string,
  currentYear: number, currentMonth: number): { year: number; month: number } {
  const start = monthIndex(startMonth)
  const current = currentYear * 12 + currentMonth - 1
  const prev = prevYear * 12 + prevMonth - 1
  if (start === null || start > current || prev >= start) {
    return { year: prevYear, month: prevMonth }
  }
  return { year: Math.floor(start / 12), month: (start % 12) + 1 }
}

/** 读月竞态守卫 (切年/月即换条件; 晚到响应丢弃) */
const settleSeq = reqSeq()
let lastMonth: ReportSettleMonth | null = null

/** 读一个考勤组周期月 (rows=null = 整键不发, 返回 null) */
export async function loadReportSettle(year: number, month: number, groupId: string): Promise<ReportSettleMonth | null> {
  if (!REPORT_API_ON) return null
  const seq = settleSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/report-settle?year=${year}&month=${month}&groupId=${encodeURIComponent(groupId)}`), '读取日报结算')
  if (!settleSeq.isLatest(seq)) return lastMonth
  const first = shell.rows?.[0]
  lastMonth = first ? monthOf(first) : null
  return lastMonth
}

async function writeMonth(path: string, body: unknown, action: string): Promise<ReportSettleMonth> {
  assertApiOn(REPORT_API_ON, '工作汇报', action)
  const view = unwrap(await post<Envelope<Record<string, unknown>>>(path, body), action)
  return monthOf(view)
}

/** 重算 (人事手动; 已确认/未来周期/早于起算月拒; 按考勤组独立) */
export function recalcReportSettle(year: number, month: number, groupId: string): Promise<ReportSettleMonth> {
  return writeMonth('/work-report/settle/recalc', { groupId, year, month }, '重算日报结算')
}

/** 确认 (先兜底重算; 未判定窗口拒; 名单前列示时返回 confirmed=false; 按考勤组独立) */
export async function confirmReportSettle(year: number, month: number, groupId: string,
  ack: { ackLeaveMiss?: boolean; ackChanged?: boolean } = {}): Promise<ReportSettleConfirmResult> {
  assertApiOn(REPORT_API_ON, '工作汇报', '确认日报结算')
  const view = unwrap(await post<Envelope<Record<string, unknown>>>(
    '/work-report/settle/confirm', { groupId, year, month, ...ack }), '确认日报结算')
  return {
    confirmed: view.confirmed === true,
    leaveMissNames: (Array.isArray(view.leaveMissNames) ? view.leaveMissNames : []).map(text),
    changedNames: (Array.isArray(view.changedNames) ? view.changedNames : []).map(text),
    message: text(view.message),
  }
}

/** 取消确认 (月度单已锁定拒 REPORT-1016; 按考勤组独立) */
export function cancelConfirmReportSettle(year: number, month: number, groupId: string): Promise<ReportSettleMonth> {
  return writeMonth('/work-report/settle/cancel-confirm', { groupId, year, month }, '取消确认日报结算')
}

/** 微调 (迟交/漏交加减次数 + 原因必填; 每次留痕, 重算不冲) */
export function adjustReportSettle(rowId: string, lateDelta: number, missDelta: number,
  reason: string): Promise<ReportSettleMonth> {
  return writeMonth('/work-report/settle/adjust',
    { rowId, lateDelta, missDelta, reason: reason.trim() }, '微调日报结算')
}