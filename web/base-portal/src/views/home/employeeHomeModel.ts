// 员工中心「主页」纯逻辑（05 号工单 / ADR 0031）：
// - 本月绩效收入卡（仅审批通过计入正式绩效金额，在途待审单列不混淆）
// - 100% 全宽逐日绩效折线图数据（仅审批通过）
// - 同项目 × 同计价每日产量柱图 + 个人日均 / 同计价日均双虚线
// - Top 3 / 5 / 10 排行：严格只包含产量与名次，绝不暴露他人绩效金额与基本工资

import { round2, type YieldReportRecord } from '../reports/reportModel'

export interface EmployeeHomeSummary {
  approvedPerfAmount: number
  approvedYield: number
  approvedHours: number
  pendingCount: number
  pendingYield: number
  rejectedCount: number
}

export interface DailyPerfPoint {
  date: string
  perfAmount: number
}

export interface DailyYieldPoint {
  date: string
  personalYield: number
  groupAvgYield: number
}

export interface DailyYieldComparison {
  projectId: string
  pricingDetailId: string
  unit: string
  points: DailyYieldPoint[]
  personalDailyAvg: number
  groupDailyAvg: number
}

/** 排行条目：严格禁止 perfAmount / baseSalary / netSalary 字段 */
export interface TopRankEntry {
  rank: number
  userId: string
  userName: string
  approvedYield: number
  unit: string
}

export interface ClaimedTaskBrief {
  taskId: string
  taskTitle: string
  projectCode: string
  projectName: string
  pricingDetailLabel: string
  ownerName: string
  claimDate: string
  projectStatus: string
}

export function computeEmployeeHomeSummary(
  records: readonly YieldReportRecord[],
  currentUserId: string,
): EmployeeHomeSummary {
  let approvedPerfAmount = 0
  let approvedYield = 0
  let approvedHours = 0
  let pendingCount = 0
  let pendingYield = 0
  let rejectedCount = 0

  for (const r of records) {
    if (r.userId !== currentUserId) continue
    if (r.approvalStatus === 'approved') {
      approvedPerfAmount = round2(approvedPerfAmount + (Number(r.perfAmount) || 0))
      approvedYield = round2(approvedYield + (Number(r.yieldQty) || 0))
      approvedHours = round2(approvedHours + (Number(r.hours) || 0))
    } else if (r.approvalStatus === 'pending') {
      pendingCount += 1
      pendingYield = round2(pendingYield + (Number(r.yieldQty) || 0))
    } else if (r.approvalStatus === 'rejected') {
      rejectedCount += 1
    }
  }

  return {
    approvedPerfAmount,
    approvedYield,
    approvedHours,
    pendingCount,
    pendingYield,
    rejectedCount,
  }
}

export function buildDailyPerfSeries(
  records: readonly YieldReportRecord[],
  currentUserId: string,
  dates: readonly string[],
): DailyPerfPoint[] {
  const map = new Map<string, number>()
  for (const r of records) {
    if (r.userId !== currentUserId || r.approvalStatus !== 'approved') continue
    map.set(r.entryDate, round2((map.get(r.entryDate) ?? 0) + (Number(r.perfAmount) || 0)))
  }
  return dates.map((date) => ({
    date,
    perfAmount: map.get(date) ?? 0,
  }))
}

/** 同项目 × 同计价 每日产量柱图 + 个人日均与同计价日均（人天口径）双虚线 */
export function buildDailyYieldComparison(
  allRecords: readonly YieldReportRecord[],
  currentUserId: string,
  projectId: string,
  pricingDetailId: string,
): DailyYieldComparison {
  const scoped = allRecords.filter(
    (r) =>
      r.projectId === projectId
      && r.pricingDetailId === pricingDetailId
      && r.approvalStatus === 'approved',
  )

  const unit = scoped[0]?.unit ?? ''
  const dateSet = new Set<string>()
  const personalByDate = new Map<string, number>()
  const groupSumByDate = new Map<string, number>()
  const groupUsersByDate = new Map<string, Set<string>>()
  const allUserDays = new Map<string, number>()

  for (const r of scoped) {
    dateSet.add(r.entryDate)
    const qty = Number(r.yieldQty) || 0

    groupSumByDate.set(r.entryDate, round2((groupSumByDate.get(r.entryDate) ?? 0) + qty))
    let users = groupUsersByDate.get(r.entryDate)
    if (!users) {
      users = new Set<string>()
      groupUsersByDate.set(r.entryDate, users)
    }
    users.add(r.userId)

    const udKey = `${r.userId}::${r.entryDate}`
    allUserDays.set(udKey, round2((allUserDays.get(udKey) ?? 0) + qty))

    if (r.userId === currentUserId) {
      personalByDate.set(r.entryDate, round2((personalByDate.get(r.entryDate) ?? 0) + qty))
    }
  }

  const dates = Array.from(dateSet).sort()
  const points: DailyYieldPoint[] = dates.map((date) => {
    const gSum = groupSumByDate.get(date) ?? 0
    const gCount = groupUsersByDate.get(date)?.size ?? 0
    return {
      date,
      personalYield: personalByDate.get(date) ?? 0,
      groupAvgYield: gCount > 0 ? round2(gSum / gCount) : 0,
    }
  })

  const personalValues = Array.from(personalByDate.values())
  const personalDailyAvg =
    personalValues.length > 0
      ? round2(personalValues.reduce((a, b) => a + b, 0) / personalValues.length)
      : 0

  const groupValues = Array.from(allUserDays.values())
  const groupDailyAvg =
    groupValues.length > 0
      ? round2(groupValues.reduce((a, b) => a + b, 0) / groupValues.length)
      : 0

  return {
    projectId,
    pricingDetailId,
    unit,
    points,
    personalDailyAvg,
    groupDailyAvg,
  }
}

/** Top 3 / 5 / 10 排行：仅返回产量与排名，严格剔除一切金额/工资字段 */
export function buildTopRankings(
  allRecords: readonly YieldReportRecord[],
  projectId: string,
  pricingDetailId: string,
  topN: 3 | 5 | 10,
): TopRankEntry[] {
  const agg = new Map<string, { userId: string; userName: string; approvedYield: number; unit: string }>()
  for (const r of allRecords) {
    if (r.projectId !== projectId || r.pricingDetailId !== pricingDetailId) continue
    if (r.approvalStatus !== 'approved') continue
    const prev = agg.get(r.userId)
    if (prev) {
      prev.approvedYield = round2(prev.approvedYield + (Number(r.yieldQty) || 0))
    } else {
      agg.set(r.userId, {
        userId: r.userId,
        userName: r.userName,
        approvedYield: round2(Number(r.yieldQty) || 0),
        unit: r.unit,
      })
    }
  }

  return Array.from(agg.values())
    .sort((a, b) => b.approvedYield - a.approvedYield)
    .slice(0, topN)
    .map((item, idx) => ({
      rank: idx + 1,
      userId: item.userId,
      userName: item.userName,
      approvedYield: item.approvedYield,
      unit: item.unit,
    }))
}
