// 产量与绩效台账 / 完成量月报 公共纯逻辑（05 号工单 / ADR 0031）：
// - 与统一审批台「产量审批」同构的三级表头矩阵（一级项目 / 二级计价 / 三级日期）
// - 单元格仅用纯底色区分审批状态（approved=ok / pending=warn / rejected=danger），严禁格内胶囊
// - 仅审批通过（approved）的记录计入正式产量与绩效金额；待审/驳回分开统计
// - 三类角色数据域隔离（employee 仅本人 / task_leader 仅名下任务 / base_manager & hq_multi 全基地）

import type { GridColumn, GridTone } from '../../components/gridModel'
import type { BasePortalRole } from '../../nav'

export type ReportApprovalStatus = 'pending' | 'approved' | 'rejected'

export interface YieldReportRecord {
  id: string
  baseId: string
  userId: string
  userName: string
  projectId: string
  projectCode: string
  projectName: string
  pricingDetailId: string
  pricingDetailLabel: string
  unit: string
  taskId: string
  taskTitle: string
  ownerUserId: string
  ownerName: string
  entryDate: string
  hours: number
  yieldQty: number
  /** 绩效金额：仅在允许展示本人或管理层视角时下发；员工视角屏蔽他人 */
  perfAmount: number | null
  approvalStatus: ReportApprovalStatus
}

export interface YieldReportFilterState {
  startDate?: string
  endDate?: string
  month?: string
  projectId?: string
  status?: ReportApprovalStatus | 'all' | ''
  keyword?: string
}

export interface StatusBucket {
  count: number
  hours: number
  yieldQty: number
  perfAmount: number
}

export interface ApprovalStatusBreakdown {
  approved: StatusBucket
  pending: StatusBucket
  rejected: StatusBucket
}

export interface ReportDateColumnMeta {
  colKey: string
  projectId: string
  projectName: string
  pricingDetailId: string
  pricingDetailLabel: string
  unit: string
  date: string
}

export interface YieldReportMatrixRow {
  rowKey: string
  userId: string
  userName: string
  cells: Record<string, YieldReportRecord>
  approvedHours: number
  approvedYield: number
  approvedPerfAmount: number
  pendingCount: number
  rejectedCount: number
}

export const REPORT_STATUS_LABELS: Record<ReportApprovalStatus, string> = {
  approved: '已通过（正式）',
  pending: '待审批',
  rejected: '已驳回',
}

export function round2(value: number): number {
  if (!Number.isFinite(value)) return 0
  return Math.round(value * 100) / 100
}

export function formatMetricNum(value: number): string {
  if (!Number.isFinite(value)) return '0'
  if (Number.isInteger(value)) return String(value)
  return value.toFixed(2).replace(/\.?0+$/, '')
}

/** 单元格纯底色映射（无状态胶囊） */
export function resolveReportCellTone(status: ReportApprovalStatus | undefined): GridTone {
  if (status === 'approved') return 'ok'
  if (status === 'pending') return 'warn'
  if (status === 'rejected') return 'danger'
  return 'none'
}

/** 按角色隔离数据域 */
export function filterYieldReportRecordsByRole(
  records: readonly YieldReportRecord[],
  role: BasePortalRole,
  currentUserId: string,
): YieldReportRecord[] {
  if (role === 'base_manager' || role === 'hq_multi') {
    return [...records]
  }
  if (role === 'task_leader') {
    if (!currentUserId) return []
    return records.filter((r) => r.ownerUserId === currentUserId)
  }
  if (!currentUserId) return []
  return records.filter((r) => r.userId === currentUserId)
}

/** 隐私裁剪：员工视角绝不保留他人绩效金额 */
export function stripOtherPerfAmounts(
  records: readonly YieldReportRecord[],
  currentUserId: string,
): YieldReportRecord[] {
  return records.map((r) => {
    if (r.userId === currentUserId) return r
    return { ...r, perfAmount: null }
  })
}

/** 筛选台账/月报记录 */
export function filterYieldReportRecords(
  records: readonly YieldReportRecord[],
  filter: YieldReportFilterState,
): YieldReportRecord[] {
  const kw = (filter.keyword ?? '').trim().toLowerCase()
  return records.filter((r) => {
    if (filter.month && !r.entryDate.startsWith(filter.month)) return false
    if (filter.startDate && r.entryDate < filter.startDate) return false
    if (filter.endDate && r.entryDate > filter.endDate) return false
    if (filter.projectId && r.projectId !== filter.projectId) return false
    if (filter.status && filter.status !== 'all' && r.approvalStatus !== filter.status) return false
    if (!kw) return true
    const hay = [
      r.userName,
      r.projectCode,
      r.projectName,
      r.pricingDetailLabel,
      r.taskTitle,
      r.ownerName,
    ]
      .join(' ')
      .toLowerCase()
    return hay.includes(kw)
  })
}

/** 按审批状态分开汇总（仅 approved 计入正式产量与绩效金额） */
export function computeApprovalStatusBreakdown(
  records: readonly YieldReportRecord[],
): ApprovalStatusBreakdown {
  const result: ApprovalStatusBreakdown = {
    approved: { count: 0, hours: 0, yieldQty: 0, perfAmount: 0 },
    pending: { count: 0, hours: 0, yieldQty: 0, perfAmount: 0 },
    rejected: { count: 0, hours: 0, yieldQty: 0, perfAmount: 0 },
  }
  for (const r of records) {
    const bucket = result[r.approvalStatus]
    if (!bucket) continue
    bucket.count += 1
    bucket.hours = round2(bucket.hours + (Number(r.hours) || 0))
    bucket.yieldQty = round2(bucket.yieldQty + (Number(r.yieldQty) || 0))
    bucket.perfAmount = round2(bucket.perfAmount + (Number(r.perfAmount) || 0))
  }
  return result
}

function makeCellKey(projectId: string, pricingDetailId: string, date: string): string {
  return `${projectId}::${pricingDetailId}::${date}`
}

/** 构建同构三级表头矩阵行（执行人 × 项目 × 计价 × 日期） */
export function buildYieldReportMatrixRows(records: readonly YieldReportRecord[]): {
  rows: YieldReportMatrixRow[]
  dateGroups: ReportDateColumnMeta[]
} {
  const colMap = new Map<string, ReportDateColumnMeta>()
  const rowMap = new Map<string, YieldReportMatrixRow>()

  for (const rec of records) {
    const colKey = makeCellKey(rec.projectId, rec.pricingDetailId, rec.entryDate)
    if (!colMap.has(colKey)) {
      colMap.set(colKey, {
        colKey,
        projectId: rec.projectId,
        projectName: rec.projectName || rec.projectCode || '未命名项目',
        pricingDetailId: rec.pricingDetailId,
        pricingDetailLabel: rec.pricingDetailLabel || '默认计价',
        unit: rec.unit,
        date: rec.entryDate,
      })
    }

    let row = rowMap.get(rec.userId)
    if (!row) {
      row = {
        rowKey: rec.userId,
        userId: rec.userId,
        userName: rec.userName,
        cells: {},
        approvedHours: 0,
        approvedYield: 0,
        approvedPerfAmount: 0,
        pendingCount: 0,
        rejectedCount: 0,
      }
      rowMap.set(rec.userId, row)
    }

    row.cells[colKey] = rec
    if (rec.approvalStatus === 'approved') {
      row.approvedHours = round2(row.approvedHours + (Number(rec.hours) || 0))
      row.approvedYield = round2(row.approvedYield + (Number(rec.yieldQty) || 0))
      row.approvedPerfAmount = round2(row.approvedPerfAmount + (Number(rec.perfAmount) || 0))
    } else if (rec.approvalStatus === 'pending') {
      row.pendingCount += 1
    } else if (rec.approvalStatus === 'rejected') {
      row.rejectedCount += 1
    }
  }

  const dateGroups = Array.from(colMap.values()).sort((a, b) => {
    const projCmp = a.projectName.localeCompare(b.projectName, 'zh-CN')
    if (projCmp !== 0) return projCmp
    const priceCmp = a.pricingDetailLabel.localeCompare(b.pricingDetailLabel, 'zh-CN')
    if (priceCmp !== 0) return priceCmp
    return a.date.localeCompare(b.date)
  })

  const rows = Array.from(rowMap.values()).sort((a, b) =>
    a.userName.localeCompare(b.userName, 'zh-CN'),
  )

  return { rows, dateGroups }
}

/**
 * 构建同构三级表头列定义：
 * - 一级表头：项目
 * - 二级表头：计价明细
 * - 三级表头：日期（MM-DD）
 * - 右侧粘性汇总：仅统计审批通过（approved）的工时、正式产量、正式绩效金额
 */
export function buildYieldReportMatrixColumns(
  dateGroups: readonly ReportDateColumnMeta[],
  options: { showPerfAmount?: boolean } = {},
): GridColumn<YieldReportMatrixRow>[] {
  const showPerf = options.showPerfAmount !== false

  const projectBuckets = new Map<
    string,
    { projectName: string; pricings: Map<string, { label: string; unit: string; dates: ReportDateColumnMeta[] }> }
  >()

  for (const meta of dateGroups) {
    let proj = projectBuckets.get(meta.projectId)
    if (!proj) {
      proj = { projectName: meta.projectName, pricings: new Map() }
      projectBuckets.set(meta.projectId, proj)
    }
    let price = proj.pricings.get(meta.pricingDetailId)
    if (!price) {
      price = { label: meta.pricingDetailLabel, unit: meta.unit, dates: [] }
      proj.pricings.set(meta.pricingDetailId, price)
    }
    price.dates.push(meta)
  }

  const matrixGroups: GridColumn<YieldReportMatrixRow>[] = []
  for (const [projectId, proj] of projectBuckets.entries()) {
    const pricingCols: GridColumn<YieldReportMatrixRow>[] = []
    for (const [pricingDetailId, price] of proj.pricings.entries()) {
      const dateLeafCols: GridColumn<YieldReportMatrixRow>[] = price.dates.map((meta) => {
        const shortDate = meta.date.length >= 10 ? meta.date.slice(5) : meta.date
        return {
          key: `cell-${meta.colKey}`,
          label: shortDate,
          minWidth: 96,
          align: 'center',
          mono: true,
          valueGetter: (row) => {
            const cell = row.cells[meta.colKey]
            if (!cell) return ''
            return formatMetricNum(cell.yieldQty)
          },
          cellTone: (row) => resolveReportCellTone(row.cells[meta.colKey]?.approvalStatus),
          titleGetter: (row) => {
            const cell = row.cells[meta.colKey]
            if (!cell) return ''
            const perfPart =
              showPerf && cell.perfAmount != null
                ? ` · 绩效 ¥${formatMetricNum(cell.perfAmount)}`
                : ''
            return `${cell.userName} · ${cell.entryDate}\n${cell.projectName} / ${cell.pricingDetailLabel}\n工时 ${formatMetricNum(cell.hours)}h · 产量 ${formatMetricNum(cell.yieldQty)}${cell.unit}${perfPart}\n状态：${REPORT_STATUS_LABELS[cell.approvalStatus]}`
          },
        }
      })

      pricingCols.push({
        key: `grp-price-${projectId}-${pricingDetailId}`,
        label: price.label,
        align: 'center',
        children: dateLeafCols,
      })
    }

    matrixGroups.push({
      key: `grp-proj-${projectId}`,
      label: proj.projectName,
      align: 'center',
      children: pricingCols,
    })
  }

  const summaryChildren: GridColumn<YieldReportMatrixRow>[] = showPerf
    ? [
        {
          key: 'approvedHours',
          label: '已审工时',
          width: 78,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 176,
        },
        {
          key: 'approvedYield',
          label: '正式产量',
          width: 88,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 88,
        },
        {
          key: 'approvedPerfAmount',
          label: '绩效(元)',
          width: 88,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 0,
        },
      ]
    : [
        {
          key: 'approvedHours',
          label: '已审工时',
          width: 84,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 92,
        },
        {
          key: 'approvedYield',
          label: '正式产量',
          width: 92,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 0,
        },
      ]

  return [
    {
      key: 'userName',
      label: '执行人',
      width: 100,
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计（仅已审）',
    },
    ...matrixGroups,
    {
      key: 'summary-grp',
      label: '正式汇总（已通过）',
      align: 'center',
      sticky: 'right',
      stickyOffset: 0,
      children: summaryChildren,
    },
  ]
}
