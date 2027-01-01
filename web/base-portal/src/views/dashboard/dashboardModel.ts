// 基地看板纯逻辑（05 号工单 / ADR 0031）：
// - 仅任务负责人及以上角色可见（普通员工严格禁止）
// - 严守隐私与口径边界：不含基本工资与实发工资
// - 仅审批通过（approved）计入正式产量与绩效总额，待审/驳回单列

import type { BasePortalRole } from '../../nav'
import { round2, type YieldReportRecord } from '../reports/reportModel'

export interface DashboardSummary {
  approvedYield: number
  approvedPerfAmount: number
  approvedHours: number
  pendingCount: number
  rejectedCount: number
  activeUsers: number
  activeProjects: number
}

export interface ProjectPricingBreakdownRow {
  rowKey: string
  projectId: string
  projectCode: string
  projectName: string
  pricingDetailId: string
  pricingDetailLabel: string
  unit: string
  activeUsers: number
  approvedHours: number
  approvedYield: number
  approvedPerfAmount: number
  pendingCount: number
  rejectedCount: number
}

export interface DashboardDailyTrendPoint {
  date: string
  approvedYield: number
  approvedPerfAmount: number
}

/** 基地看板访问权限：仅任务负责人及以上可见 */
export function canViewBaseDashboard(role: BasePortalRole): boolean {
  return role === 'task_leader' || role === 'base_manager' || role === 'hq_multi'
}

/** 构建看板核心指标（绝不包含 baseSalary / netSalary / totalSalary） */
export function buildDashboardSummary(records: readonly YieldReportRecord[]): DashboardSummary {
  let approvedYield = 0
  let approvedPerfAmount = 0
  let approvedHours = 0
  let pendingCount = 0
  let rejectedCount = 0
  const userSet = new Set<string>()
  const projSet = new Set<string>()

  for (const r of records) {
    if (r.userId) userSet.add(r.userId)
    if (r.projectId) projSet.add(r.projectId)
    if (r.approvalStatus === 'approved') {
      approvedYield = round2(approvedYield + (Number(r.yieldQty) || 0))
      approvedPerfAmount = round2(approvedPerfAmount + (Number(r.perfAmount) || 0))
      approvedHours = round2(approvedHours + (Number(r.hours) || 0))
    } else if (r.approvalStatus === 'pending') {
      pendingCount += 1
    } else if (r.approvalStatus === 'rejected') {
      rejectedCount += 1
    }
  }

  return {
    approvedYield,
    approvedPerfAmount,
    approvedHours,
    pendingCount,
    rejectedCount,
    activeUsers: userSet.size,
    activeProjects: projSet.size,
  }
}

/** 构建项目 × 计价维度分解表（不含基本工资与实发工资） */
export function buildProjectPricingBreakdown(
  records: readonly YieldReportRecord[],
): ProjectPricingBreakdownRow[] {
  const map = new Map<
    string,
    {
      row: ProjectPricingBreakdownRow
      users: Set<string>
    }
  >()

  for (const r of records) {
    const key = `${r.projectId}::${r.pricingDetailId}`
    let entry = map.get(key)
    if (!entry) {
      entry = {
        row: {
          rowKey: key,
          projectId: r.projectId,
          projectCode: r.projectCode,
          projectName: r.projectName,
          pricingDetailId: r.pricingDetailId,
          pricingDetailLabel: r.pricingDetailLabel,
          unit: r.unit,
          activeUsers: 0,
          approvedHours: 0,
          approvedYield: 0,
          approvedPerfAmount: 0,
          pendingCount: 0,
          rejectedCount: 0,
        },
        users: new Set<string>(),
      }
      map.set(key, entry)
    }
    entry.users.add(r.userId)
    if (r.approvalStatus === 'approved') {
      entry.row.approvedHours = round2(entry.row.approvedHours + (Number(r.hours) || 0))
      entry.row.approvedYield = round2(entry.row.approvedYield + (Number(r.yieldQty) || 0))
      entry.row.approvedPerfAmount = round2(
        entry.row.approvedPerfAmount + (Number(r.perfAmount) || 0),
      )
    } else if (r.approvalStatus === 'pending') {
      entry.row.pendingCount += 1
    } else if (r.approvalStatus === 'rejected') {
      entry.row.rejectedCount += 1
    }
  }

  return Array.from(map.values())
    .map(({ row, users }) => ({ ...row, activeUsers: users.size }))
    .sort((a, b) => b.approvedPerfAmount - a.approvedPerfAmount)
}

/** 构建逐日已审趋势（仅 approved） */
export function buildDashboardDailyTrend(
  records: readonly YieldReportRecord[],
): DashboardDailyTrendPoint[] {
  const map = new Map<string, { approvedYield: number; approvedPerfAmount: number }>()
  for (const r of records) {
    if (r.approvalStatus !== 'approved') continue
    const prev = map.get(r.entryDate) ?? { approvedYield: 0, approvedPerfAmount: 0 }
    prev.approvedYield = round2(prev.approvedYield + (Number(r.yieldQty) || 0))
    prev.approvedPerfAmount = round2(prev.approvedPerfAmount + (Number(r.perfAmount) || 0))
    map.set(r.entryDate, prev)
  }
  return Array.from(map.entries())
    .sort((a, b) => a[0].localeCompare(b[0]))
    .map(([date, v]) => ({
      date,
      approvedYield: v.approvedYield,
      approvedPerfAmount: v.approvedPerfAmount,
    }))
}
