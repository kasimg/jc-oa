// 统计分析域数据层 — 「统计分析」五页 (总览/人员构成/入离趋势/年度分析/人事报表) 共用单源
// 契约照后端实装 (两路现表聚合读, 零假数据; 报表口径 = 全公司, 不随账号数据范围收窄):
//   GET /api/personnel/employee-stats (人员状态五档计数: 未填写/试用/正式/待离职/已离职, 剔除放弃入职, 0 也出行);
//   GET /api/dashboard/personnel-stats?months=24 (部门/状态/用工性质分布 + 近 24 月入离职趋势,
//     后端夹 1~24, 月桶补零; 趋势页展示近 12 月, 年度分析用整段 24 月)。
// 两路的状态五档出自后端同一份统计用状态清单 (WorkStatusEnum.statsValues)。
// 与 /report 人事仪表盘共用 personnelDashboard 的取数与归一化 (同一端点不同窗口), 但状态各自独立:
// /report 仍吃 6 个月窗口, 本层固定 24 个月, 互不串水 (红线 A4: 状态只生在 data 层)。
import { reactive } from 'vue'
import { makeBoot } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { fetchPersonnelStats, type PersonnelStatsData } from '@/data/personnelDashboard'
import { fetchPersonnelStatusCounts, type PersonnelStatusCount } from '@/data/personnel'

/** 域开关 (两路读都要真轨: 人员状态统计 + 仪表盘聚合) */
const PERSONNEL_STATISTICS_API_ON: boolean = domainOn('personnel') && domainOn('dashboard')

/** 统计窗口 (后端上限 24 月; 年度分析要跨两个自然年才够对比) */
const STATISTICS_MONTHS = 24

interface StatisticsData {
  /** 人员状态五档计数 (含未填写/已离职, 不含放弃入职; 与看板在职状态分布同一份清单) */
  statusCounts: PersonnelStatusCount[]
  /** 部门/状态/用工性质分布 + 24 月入离职趋势 */
  dashboard: PersonnelStatsData
}

/** 响应式状态 (真轨初始空, 等换水) */
export const PERSONNEL_STATISTICS = reactive<StatisticsData>({
  statusCounts: [],
  dashboard: {
    deptDistribution: [],
    statusDistribution: [],
    workTypeDistribution: [],
    hireLeaveTrend: [],
  },
})

/** 拉两路统计并落位 (splice 保持数组引用, dashboard 内层整体替换) */
async function loadStatistics(months = STATISTICS_MONTHS): Promise<void> {
  const [counts, dashboard] = await Promise.all([
    fetchPersonnelStatusCounts(),
    fetchPersonnelStats(months),
  ])
  PERSONNEL_STATISTICS.statusCounts.splice(0, PERSONNEL_STATISTICS.statusCounts.length, ...counts)
  PERSONNEL_STATISTICS.dashboard = dashboard
}

/** 换水单飞: 失败挂 BOOT_ERRORS['personnelStatistics'], 页面显式警示 + 可重试, 不回落假数据 */
const statisticsBoot = makeBoot(PERSONNEL_STATISTICS_API_ON, () => loadStatistics(), 'personnelStatistics')
export const ensureStatisticsBoot = statisticsBoot.boot
/** 露面刷新口 (KeepAlive 页签切回重拉): 作废单飞备忘, 下次 boot 真发请求 (统计五页消费) */
export const resetStatisticsBoot = statisticsBoot.reset

// ──── 派生口径 (纯函数单源; 五页共用, 避免各页各算一套) ────

/** 人员合计 (五档之和, 含未填写与已离职; 不是花名册「在册」= 试用+正式+待离职) */
export function personTotal(counts: PersonnelStatusCount[]): number {
  return counts.reduce((n, c) => n + c.count, 0)
}

/** 某用工性质档计数 (缺档出 0) */
export function workTypeCount(items: { workType: number; count: number }[], workType: number): number {
  return items.find((w) => w.workType === workType)?.count ?? 0
}

/** 占比百分数 (分母 0 出 0; 四舍五入到整数) */
export function share(count: number, total: number): number {
  return total > 0 ? Math.round((count / total) * 100) : 0
}

/** 趋势合计 */
export function trendTotals(points: { hireCount: number; leaveCount: number }[]): { hire: number; leave: number } {
  return points.reduce((acc, p) => ({ hire: acc.hire + p.hireCount, leave: acc.leave + p.leaveCount }),
    { hire: 0, leave: 0 })
}

/** 年度切片行 (inWindow = 该月落在拉取窗口内; 窗口外不显示 0, 避免把「没拉」读成「没人来」) */
export interface YearPoint {
  month: string
  hireCount: number
  leaveCount: number
  inWindow: boolean
}

/** 年度切片 (month = 'yyyy-MM'; 按自然年取 12 个月桶) */
export function yearPoints(
  points: { month: string; hireCount: number; leaveCount: number }[], year: number,
): YearPoint[] {
  const windowStart = points[0]?.month ?? ''
  return Array.from({ length: 12 }, (_, i) => {
    const month = `${year}-${String(i + 1).padStart(2, '0')}`
    const hit = points.find((p) => p.month === month)
    return {
      month,
      hireCount: hit?.hireCount ?? 0,
      leaveCount: hit?.leaveCount ?? 0,
      inWindow: windowStart !== '' && month >= windowStart,
    }
  })
}

/** 趋势里出现过的自然年 (倒序; 年度分析的选择项) */
export function trendYears(points: { month: string }[]): number[] {
  const years = new Set<number>()
  for (const p of points) {
    const year = Number(p.month.slice(0, 4))
    if (Number.isFinite(year) && year > 0) years.add(year)
  }
  return [...years].sort((a, b) => b - a)
}
