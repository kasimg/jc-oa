// 人事仪表盘数据层 — 人事仪表盘页 (/report) 图表单源
// 契约照后端实装 (server com.jc.oa.stats 仪表盘域, 现读实抄):
//   读 GET /api/dashboard/personnel-stats?months=N (data.rows = PersonnelStatsReadResult.View 单对象, 四清单):
//     deptDistribution 部门在职人数分布 (departmentId/departmentName/count; 未挂部门行 departmentId 为空串)、
//     statusDistribution 在职状态分布 (workStatus/workStatusText/count; 后端出统计五档 未填写/试用/正式/待离职/已离职,
//       剔除放弃入职, 0 也出行, 前端不补零)、
//     workTypeDistribution 在职用工性质分布 (workType/workTypeText/count; 五档全量, 0 也出行)、
//     hireLeaveTrend 近 N 月入职/离职趋势 (month 'yyyy-MM'/hireCount/leaveCount; 缺省 6, 后端按月补零)。
//     count 类 Long 键经全局 Jackson 序列化为字符串, 本层统一 Number 收敛。
//   纯读聚合面, 无写动作; 轨口径照 org/personnel 裁决 (红线 G): 只认真轨 —— 聚合面零假数据,
//   不做 mock 种子, 换水失败挂 BOOT_ERRORS 由 DataLoadBanner 显式警示、页面显空态、绝不回落假数据。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { makeBoot, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
const PERSONNEL_STATS_API_ON: boolean = domainOn('dashboard')

// ──── 行形状 (照后端嵌套 DTO 的 camelCase 实键; 状态文案单源后端, 红线 A3) ────

/** 部门在职分布条目 (DeptItem) */
interface DeptCountItem {
  departmentId: string
  departmentName: string
  count: number
}

/** 在职状态分布条目 (StatusItem; workStatusText 后端折好直显) */
interface StatusCountItem {
  workStatus: number
  workStatusText: string
  count: number
}

/** 在职用工性质分布条目 (WorkTypeItem; 五档全量, 0 也出行) */
interface WorkTypeCountItem {
  workType: number
  workTypeText: string
  count: number
}

/** 近月入职/离职趋势条目 (TrendItem; month = 'yyyy-MM') */
interface HireLeavePoint {
  month: string
  hireCount: number
  leaveCount: number
}

export interface PersonnelStatsData {
  deptDistribution: DeptCountItem[]
  statusDistribution: StatusCountItem[]
  workTypeDistribution: WorkTypeCountItem[]
  hireLeaveTrend: HireLeavePoint[]
}

// ──── 响应式状态 (真轨初始空数组, 等换水; 红线 A4: 状态只生在 data 层) ────

export const PERSONNEL_STATS = reactive<PersonnelStatsData>({
  deptDistribution: [],
  statusDistribution: [],
  workTypeDistribution: [],
  hireLeaveTrend: [],
})

// ──── 行归一化 (数字键是字符串化, 收 Number; 缺键出 0; 非数组键出 []) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  const n = Number(v)
  return v === null || v === undefined || v === '' || !Number.isFinite(n) ? fallback : n
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toDeptItem(r: Record<string, unknown>): DeptCountItem {
  return { departmentId: text(r.departmentId), departmentName: text(r.departmentName), count: intOr(r.count, 0) }
}
function toStatusItem(r: Record<string, unknown>): StatusCountItem {
  return { workStatus: intOr(r.workStatus, 0), workStatusText: text(r.workStatusText), count: intOr(r.count, 0) }
}
function toWorkTypeItem(r: Record<string, unknown>): WorkTypeCountItem {
  return { workType: intOr(r.workType, 0), workTypeText: text(r.workTypeText), count: intOr(r.count, 0) }
}
function toTrendPoint(r: Record<string, unknown>): HireLeavePoint {
  return { month: text(r.month), hireCount: intOr(r.hireCount, 0), leaveCount: intOr(r.leaveCount, 0) }
}

// ──── 读端点 (信封 code≠OK 折 Error(后端原句); 失败经 DataLoadBanner 显式警示) ────

/** 拉人事统计 (纯读, 不写共享态; months 夹在后端 1~24 口径) */
export async function fetchPersonnelStats(months: number): Promise<PersonnelStatsData> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/dashboard/personnel-stats?months=${months}`), '读取人事统计')
  const rows = shell.rows ?? {}
  return {
    deptDistribution: (listOf<Record<string, unknown>>(rows.deptDistribution) ?? []).map(toDeptItem),
    statusDistribution: (listOf<Record<string, unknown>>(rows.statusDistribution) ?? []).map(toStatusItem),
    workTypeDistribution: (listOf<Record<string, unknown>>(rows.workTypeDistribution) ?? []).map(toWorkTypeItem),
    hireLeaveTrend: (listOf<Record<string, unknown>>(rows.hireLeaveTrend) ?? []).map(toTrendPoint),
  }
}

/** 拉人事统计并原地写入 PERSONNEL_STATS (splice 保持响应式引用不变) */
async function loadPersonnelStats(months = 6): Promise<void> {
  const data = await fetchPersonnelStats(months)
  PERSONNEL_STATS.deptDistribution.splice(0, PERSONNEL_STATS.deptDistribution.length, ...data.deptDistribution)
  PERSONNEL_STATS.statusDistribution.splice(0, PERSONNEL_STATS.statusDistribution.length, ...data.statusDistribution)
  PERSONNEL_STATS.workTypeDistribution.splice(0, PERSONNEL_STATS.workTypeDistribution.length,
    ...data.workTypeDistribution)
  PERSONNEL_STATS.hireLeaveTrend.splice(0, PERSONNEL_STATS.hireLeaveTrend.length, ...data.hireLeaveTrend)
}

/** 换水单飞 (helpers.makeBoot): 幂等 + 失败挂 BOOT_ERRORS['personnelStats'] + 可重试, 不回落种子 */
const statsBoot = makeBoot(PERSONNEL_STATS_API_ON, loadPersonnelStats, 'personnelStats')
export const ensureStatsBoot = statsBoot.boot
/** 露面刷新口 (KeepAlive 页签切回重拉): 作废单飞备忘, 下次 boot 真发请求 (/report 页消费) */
export const resetStatsBoot = statsBoot.reset
