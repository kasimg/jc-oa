// 员工自助：任务量填报数据层 (ADR-0017)
//   GET  /api/base-operating/self-tasks?ym=yyyy-MM          -> 本人基地经营任务与本人月度明细/量结
//   GET  /api/base-operating/self-tasks/daily-logs          -> 本人单格修改/负责人代改留痕
//   POST /api/base/task/daily (不传 empId = 本人自填)        -> 写入基地任务日报（复用当事人业务闸）
// 严守：只承接 OPERATING 基地经营任务；严禁向前端透出或回落任何假数据。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { BOOT_ERRORS, assertApiOn, bootErrorText, logHydrate, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import type { OpDailyLogRow } from '@/data/baseOperatingTasks'
import { ymOfDate } from '@/biz/baseDaily'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

const BASE_DAILY_API_ON: boolean = domainOn('baseOperating')
export const BASE_DAILY_BOOT_TAG = 'baseDaily'

export interface SelfDailyRow {
  reportDate: string
  qty: string
  editCount: number
}

export interface SelfSettleDailyRow {
  reportDate: string
  qty: string
}

export interface SelfSettleVersion {
  id: string
  ym: string
  versionNo: number
  status: string
  statusText: string
  myTotalQty: string
  settledName: string
  settledAt: string
  unlockedName: string
  unlockedAt: string
  unlockReason: string
  myDailies: SelfSettleDailyRow[]
}

export interface SelfBaseTaskRow {
  taskId: string
  projectCode: string
  projectName: string
  baseId: string
  baseName: string
  title: string
  status: number
  statusText: string
  comboText: string
  estQty: string
  calcPerf: boolean
  calcPerfText: string
  leaderName: string
  remark: string
  activeInTask: boolean
  joinDate: string
  quitDate: string
  canReport: boolean
  ym: string
  monthSettled: boolean
  activeVersionNo: number | null
  monthSettledAt: string
  monthSettledName: string
  monthMyTotalQty: string
  monthSettledMyTotalQty: string | null
  today: string
  myDailies: SelfDailyRow[]
  settles: SelfSettleVersion[]
}

export interface SelfDailySubmitItem {
  taskId: string
  taskTitle: string
  qty: number
  onSaved?: () => void
}

export const SELF_BASE_TASKS = reactive<SelfBaseTaskRow[]>([])
const loadSeq = reqSeq()

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
const arrOf = (v: unknown): Record<string, unknown>[] => (Array.isArray(v) ? (v as Record<string, unknown>[]) : [])

function settleVersionOf(raw: Record<string, unknown>): SelfSettleVersion {
  return {
    id: text(raw.id),
    ym: text(raw.ym),
    versionNo: num(raw.versionNo) || 1,
    status: text(raw.status),
    statusText: text(raw.statusText),
    myTotalQty: text(raw.myTotalQty) || '0',
    settledName: text(raw.settledName),
    settledAt: text(raw.settledAt),
    unlockedName: text(raw.unlockedName),
    unlockedAt: text(raw.unlockedAt),
    unlockReason: text(raw.unlockReason),
    myDailies: arrOf(raw.myDailies).map((d) => ({
      reportDate: text(d.reportDate),
      qty: text(d.qty) || '0',
    })),
  }
}

function selfTaskOf(raw: Record<string, unknown>): SelfBaseTaskRow {
  return {
    taskId: text(raw.taskId),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    title: text(raw.title),
    status: num(raw.status),
    statusText: text(raw.statusText),
    comboText: text(raw.comboText),
    estQty: text(raw.estQty),
    calcPerf: Boolean(raw.calcPerf),
    calcPerfText: text(raw.calcPerfText) || (raw.calcPerf ? '计算绩效' : '不计绩效'),
    leaderName: text(raw.leaderName),
    remark: text(raw.remark),
    activeInTask: Boolean(raw.activeInTask),
    joinDate: text(raw.joinDate),
    quitDate: text(raw.quitDate),
    canReport: Boolean(raw.canReport),
    ym: text(raw.ym),
    monthSettled: Boolean(raw.monthSettled),
    activeVersionNo: raw.activeVersionNo == null ? null : num(raw.activeVersionNo),
    monthSettledAt: text(raw.monthSettledAt),
    monthSettledName: text(raw.monthSettledName),
    monthMyTotalQty: text(raw.monthMyTotalQty) || '0',
    monthSettledMyTotalQty: raw.monthSettledMyTotalQty == null ? null : text(raw.monthSettledMyTotalQty),
    today: text(raw.today),
    myDailies: arrOf(raw.myDailies).map((d) => ({
      reportDate: text(d.reportDate),
      qty: text(d.qty) || '0',
      editCount: num(d.editCount),
    })),
    settles: arrOf(raw.settles).map(settleVersionOf),
  }
}

/** 读取本人基地经营任务（含指定月份本人日报与全部历史量结版本） */
export async function loadSelfBaseTasks(ym: string): Promise<boolean> {
  if (!BASE_DAILY_API_ON) return false
  const my = loadSeq.next()
  try {
    const qs = ym ? `?ym=${encodeURIComponent(ym)}` : ''
    const shell = unwrap(
      await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(`/base-operating/self-tasks${qs}`),
      '读取任务量填报',
    )
    if (!loadSeq.isLatest(my)) return false
    const rows = (shell.rows ?? []).map(selfTaskOf)
    SELF_BASE_TASKS.splice(0, SELF_BASE_TASKS.length, ...rows)
    delete BOOT_ERRORS[BASE_DAILY_BOOT_TAG]
    return true
  } catch (e) {
    if (!loadSeq.isLatest(my)) return false
    SELF_BASE_TASKS.splice(0, SELF_BASE_TASKS.length)
    BOOT_ERRORS[BASE_DAILY_BOOT_TAG] = bootErrorText(e)
    logHydrate(BASE_DAILY_BOOT_TAG, e)
    return false
  }
}

/** 读取本人单格日报修改/负责人代改留痕（后端强制按会话人过滤，不传 empId） */
export async function fetchSelfDailyLogs(taskId: string, date: string): Promise<OpDailyLogRow[]> {
  assertApiOn(BASE_DAILY_API_ON, '任务量填报', '读取修改留痕')
  const qs = new URLSearchParams({ taskId, date })
  const shell = unwrap(
    await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
      `/base-operating/self-tasks/daily-logs?${qs.toString()}`,
    ),
    '读取修改留痕',
  )
  return (shell.rows ?? []).map((r) => ({
    id: text(r.id),
    oldQty: r.oldQty == null ? null : text(r.oldQty),
    newQty: text(r.newQty),
    selfFlag: Boolean(r.selfFlag),
    operatorName: text(r.operatorName),
    createdAt: text(r.createdAt),
  }))
}

/** 批量串行提交本人单日任务量（不传 empId = 服务端按会话人自填；data 层写后自闭环重拉） */
export async function submitSelfBaseDailies(reportDate: string, items: SelfDailySubmitItem[]): Promise<void> {
  assertApiOn(BASE_DAILY_API_ON, '任务量填报', '保存任务日报')
  let savedCount = 0
  try {
    for (const item of items) {
      try {
        unwrapVoid(
          await post<Envelope<{ id?: number }>>('/base/task/daily', {
            taskId: Number(item.taskId),
            reportDate,
            qty: item.qty,
          }),
          '保存任务日报',
        )
        savedCount += 1
        item.onSaved?.()
      } catch (e) {
        const msg = e instanceof Error && e.message ? e.message : '保存失败'
        throw new Error(`「${item.taskTitle}」${msg}`, { cause: e })
      }
    }
  } finally {
    if (savedCount > 0) {
      await loadSelfBaseTasks(ymOfDate(reportDate))
    }
  }
}

/** 读取某任务在指定日期的本人已报记录 */
export function myDailyOn(task: SelfBaseTaskRow, dateStr: string): SelfDailyRow | null {
  return task.myDailies.find((d) => d.reportDate === dateStr) ?? null
}
