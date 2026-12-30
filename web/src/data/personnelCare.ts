// 关怀通知数据层 — /personnelcare 页单源 (轻台账: 只算名单, 不发短信/不建消息)
// 契约照现有读端点拼装 (零新增后端口):
//   在职员工全集 GET /api/personnel/employees?workStatus=1,2,3 (size 顶 200) —— 生日/入职周年计算底座;
//   试用到期 GET /api/personnel/employee/probations (后端 30 天窗含逾期) —— 与转正管理同源;
//   合同到期 GET /api/personnel/contract/signed?expiring=1 (后端 30 天窗) —— 合同台账只读投影。
// 生日/周年按「下一次发生日」现算: 今天起 30 天内进入名单, 今天在列 (daysLeft=0), 跨年自动翻到明年;
// 闰日 2/29 在平年落 3/1 (JS Date 归一化), 不另造规则。
import { reactive } from 'vue'
import { makeBoot } from '@/data/helpers'
import { reqSeq } from '@/utils/reqSeq'
import { domainOn } from '@/utils/apiDomains'
import { todayText, daysBetween } from '@/utils/format'
import { fetchOnJobEmployees } from '@/data/personnel'
import { fetchExpiringContracts, type ContractRow } from '@/data/personnelContract'
import { loadProbations } from '@/data/personnelFlows'

/** 域开关 (三路读都是人事域) */
const PERSONNEL_CARE_API_ON: boolean = domainOn('personnel')

/** 提醒窗口: 今天起 30 天内 (与试用/合同到期窗同口径) */
const CARE_WINDOW_DAYS = 30

/** 生日 / 入职周年提醒行 */
interface CareReminder {
  id: string
  empName: string
  departmentName: string
  /** 原始日期 (生日 / 入职日) */
  anchorDate: string
  /** 下一次发生日 (今天或未来 30 天内) */
  nextDate: string
  /** 距今天数 (0 = 今天) */
  daysLeft: number
  /** 入职周年为第几年; 生日恒 0 */
  years: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────

export const CARE_BIRTHDAYS = reactive<CareReminder[]>([])
export const CARE_ANNIVERSARIES = reactive<CareReminder[]>([])
export const CARE_CONTRACTS = reactive<ContractRow[]>([])

// ──── 日期纯函数 (YYYY-MM-DD 口径; 本地时区) ────

function isDateText(v: string): boolean {
  return /^\d{4}-\d{2}-\d{2}$/.test(v)
}

function buildDate(year: number, month: number, day: number): string {
  const d = new Date(year, month - 1, day)
  const mm = String(d.getMonth() + 1).padStart(2, '0')
  const dd = String(d.getDate()).padStart(2, '0')
  return `${d.getFullYear()}-${mm}-${dd}`
}

/** 下一个周年日 (今年已过则翻明年; 2/29 平年落 3/1) */
function nextOccurrence(anchor: string, today: string): string {
  const month = Number(anchor.slice(5, 7))
  const day = Number(anchor.slice(8, 10))
  const year = Number(today.slice(0, 4))
  const thisYear = buildDate(year, month, day)
  return thisYear < today ? buildDate(year + 1, month, day) : thisYear
}

function collect(
  rows: { id: string; empName: string; departmentName: string; date: string }[],
  today: string,
  withYears: boolean,
): CareReminder[] {
  const out: CareReminder[] = []
  for (const r of rows) {
    if (!isDateText(r.date)) continue
    const nextDate = nextOccurrence(r.date, today)
    const daysLeft = daysBetween(today, nextDate)
    if (daysLeft > CARE_WINDOW_DAYS) continue
    const years = withYears ? Number(nextDate.slice(0, 4)) - Number(r.date.slice(0, 4)) : 0
    if (withYears && years < 1) continue
    out.push({
      id: r.id,
      empName: r.empName,
      departmentName: r.departmentName,
      anchorDate: r.date,
      nextDate,
      daysLeft,
      years,
    })
  }
  return out.sort((a, b) => a.daysLeft - b.daysLeft)
}

// ──── 读端点拼装 (信封 code≠OK 折 Error(后端原句); 视图经 readWithToast / DataLoadBanner 收口) ────

/** 拉三路名单 (生日/周年现算, 试用提醒落 personnelFlows 共享态, 合同到期按结束日升序) */
const careBoardSeq = reqSeq()

export async function loadCareBoard(): Promise<void> {
  const my = careBoardSeq.next()
  const today = todayText()
  const [employees, contracts] = await Promise.all([
    fetchOnJobEmployees(),
    fetchExpiringContracts(),
    loadProbations(),
  ])
  if (!careBoardSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  CARE_BIRTHDAYS.splice(0, CARE_BIRTHDAYS.length, ...collect(employees.map((e) => ({
    id: e.id, empName: e.empName, departmentName: e.departmentName, date: e.birthday,
  })), today, false))
  CARE_ANNIVERSARIES.splice(0, CARE_ANNIVERSARIES.length, ...collect(employees.map((e) => ({
    id: e.id, empName: e.empName, departmentName: e.departmentName, date: e.hireDate,
  })), today, true))
  CARE_CONTRACTS.splice(0, CARE_CONTRACTS.length,
    ...contracts.sort((a, b) => a.endDate.localeCompare(b.endDate)))
}

/** 换水单飞: 失败挂 BOOT_ERRORS['personnelCare'], 页面显式警示 + 可重试 */
const careBoot = makeBoot(PERSONNEL_CARE_API_ON, loadCareBoard, 'personnelCare')
export const ensureCareBoot = careBoot.boot
