// 统一审批台纯逻辑（04 号工单 / ADR 0031）：
// - 仅保留同级同构双签：产量审批（yield）/ 任务审批（tasks），彻底移除旧独立出勤审批与旧产量审批
// - 产量审批：人 × 项目 × 计价 × 日期 三级表头矩阵（BasePortalGrid）
// - 任务审批：人 × 项目 × 计价 × 任务 同构三级表头矩阵（BasePortalGrid）
// - 单元格仅以纯底色区分审批状态（pending=warn / approved=ok / rejected=danger），无状态胶囊
// - 任务负责人仅见/仅审名下记录，基地负责人/总部兼管兜底代审
// - 项目暂停/结束后，仍允许审完已提交的在途 pending 记录

import type { GridColumn, GridTone } from '../../components/gridModel'
import type { BasePortalRole } from '../../nav'

export type ApprovalTabKey = 'yield' | 'tasks'
export type ApprovalStatus = 'pending' | 'approved' | 'rejected' | ''
export type ApprovalAction = 'approve' | 'reject'

export interface ApprovalTabDef {
  key: ApprovalTabKey
  label: string
  hint: string
}

export const APPROVAL_TABS: readonly ApprovalTabDef[] = [
  { key: 'yield', label: '产量审批', hint: '人 × 项目 × 计价 × 日期' },
  { key: 'tasks', label: '任务审批', hint: '人 × 项目 × 计价 × 任务' },
]

export const APPROVAL_STATUS_LABELS: Record<ApprovalStatus, string> = {
  '': '全部状态',
  pending: '待审批',
  approved: '已通过',
  rejected: '已驳回',
}

export interface ApprovalFilterState {
  startDate?: string
  endDate?: string
  projectId?: string
  status?: ApprovalStatus | 'all'
  keyword?: string
}

export interface YieldApprovalRecord {
  id: string
  baseId: string
  userId: string
  userName: string
  projectId: string
  projectCode: string
  projectName: string
  projectStatus: string
  pricingDetailId: string
  pricingDetailLabel: string
  unit: string
  taskId: string
  taskTitle: string
  ownerUserId: string
  ownerName: string
  entryDate: string
  hours: number
  yieldQty: number | null
  approvalStatus: ApprovalStatus
  rejectReason: string
  postedAt: string
}

export interface TaskApprovalRecord {
  id: string
  baseId: string
  userId: string
  userName: string
  projectId: string
  projectCode: string
  projectName: string
  projectStatus: string
  pricingDetailId: string
  pricingDetailLabel: string
  unit: string
  taskId: string
  taskTitle: string
  ownerUserId: string
  ownerName: string
  claimDate: string
  approvalStatus: ApprovalStatus
  rejectReason: string
}

export interface YieldMatrixRow {
  rowKey: string
  userId: string
  userName: string
  projectId: string
  projectCode: string
  projectName: string
  projectStatus: string
  pricingDetailId: string
  pricingDetailLabel: string
  unit: string
  ownerName: string
  cells: Record<string, YieldApprovalRecord>
  totalHours: number
  totalYield: number
  pendingCount: number
}

export interface TaskMatrixColumnMeta {
  taskId: string
  taskTitle: string
  projectCode: string
  projectName: string
  pricingDetailLabel: string
  ownerName: string
}

export interface TaskMatrixRow {
  rowKey: string
  userId: string
  userName: string
  projectId: string
  projectCode: string
  projectName: string
  projectStatus: string
  pricingDetailId: string
  pricingDetailLabel: string
  ownerName: string
  cells: Record<string, TaskApprovalRecord>
  pendingCount: number
  approvedCount: number
}

/** 单元格纯底色映射（严禁叠加胶囊标签） */
export function resolveApprovalCellTone(status: string | undefined): GridTone {
  if (status === 'pending') return 'warn'
  if (status === 'approved') return 'ok'
  if (status === 'rejected') return 'danger'
  return 'none'
}

/** 按基地门户角色过滤可见审批记录（任务负责人仅看名下，基地负责人/总部看全部） */
export function filterApprovalRecordsByRole<T extends { ownerUserId: string }>(
  records: readonly T[],
  role: BasePortalRole,
  currentUserId: string,
): T[] {
  if (role === 'base_manager' || role === 'hq_multi') {
    return [...records]
  }
  if (role === 'task_leader') {
    if (!currentUserId) return []
    return records.filter((r) => r.ownerUserId === currentUserId)
  }
  return []
}

/**
 * 判断当前操作人是否可以审批某条记录：
 * - 仅允许 pending 状态（严禁重复审批）
 * - 项目状态为 paused / ended 时，依然允许审完在途 pending 记录！
 * - 任务负责人仅审本人负责的任务；基地负责人/总部兼管可兜底代审
 */
export function canReviewApprovalRecord(
  record: { approvalStatus: string; ownerUserId: string },
  role: BasePortalRole,
  currentUserId: string,
): boolean {
  if (record.approvalStatus !== 'pending') return false
  if (role === 'base_manager' || role === 'hq_multi') return true
  if (role === 'task_leader') {
    return Boolean(currentUserId) && record.ownerUserId === currentUserId
  }
  return false
}

function matchKeyword(hayParts: readonly string[], keyword: string | undefined): boolean {
  const kw = (keyword ?? '').trim().toLowerCase()
  if (!kw) return true
  return hayParts.join(' ').toLowerCase().includes(kw)
}

function matchDateRange(date: string, startDate?: string, endDate?: string): boolean {
  if (startDate && date < startDate) return false
  if (endDate && date > endDate) return false
  return true
}

/** 筛选产量审批记录 */
export function filterYieldApprovalRecords(
  records: readonly YieldApprovalRecord[],
  filter: ApprovalFilterState,
): YieldApprovalRecord[] {
  return records.filter((r) => {
    if (!matchDateRange(r.entryDate, filter.startDate, filter.endDate)) return false
    if (filter.projectId && r.projectId !== filter.projectId) return false
    if (filter.status && filter.status !== 'all' && r.approvalStatus !== filter.status) return false
    return matchKeyword(
      [r.userName, r.projectCode, r.projectName, r.pricingDetailLabel, r.taskTitle, r.ownerName],
      filter.keyword,
    )
  })
}

/** 筛选任务审批记录 */
export function filterTaskApprovalRecords(
  records: readonly TaskApprovalRecord[],
  filter: ApprovalFilterState,
): TaskApprovalRecord[] {
  return records.filter((r) => {
    if (!matchDateRange(r.claimDate, filter.startDate, filter.endDate)) return false
    if (filter.projectId && r.projectId !== filter.projectId) return false
    if (filter.status && filter.status !== 'all' && r.approvalStatus !== filter.status) return false
    return matchKeyword(
      [r.userName, r.projectCode, r.projectName, r.pricingDetailLabel, r.taskTitle, r.ownerName],
      filter.keyword,
    )
  })
}

function roundNumber(n: number): number {
  return Math.round(n * 100) / 100
}

function formatNum(n: number): string {
  if (!Number.isFinite(n)) return '0'
  if (Number.isInteger(n)) return String(n)
  return n.toFixed(2).replace(/\.?0+$/, '')
}

/** 构建产量审批矩阵行（人 × 项目 × 计价 × 日期） */
export function buildYieldMatrixRows(records: readonly YieldApprovalRecord[]): {
  rows: YieldMatrixRow[]
  dates: string[]
} {
  const dateSet = new Set<string>()
  const rowMap = new Map<string, YieldMatrixRow>()

  for (const rec of records) {
    if (rec.entryDate) dateSet.add(rec.entryDate)
    const key = `${rec.userId}::${rec.projectId}::${rec.pricingDetailId}`
    let row = rowMap.get(key)
    if (!row) {
      row = {
        rowKey: key,
        userId: rec.userId,
        userName: rec.userName,
        projectId: rec.projectId,
        projectCode: rec.projectCode,
        projectName: rec.projectName,
        projectStatus: rec.projectStatus,
        pricingDetailId: rec.pricingDetailId,
        pricingDetailLabel: rec.pricingDetailLabel,
        unit: rec.unit,
        ownerName: rec.ownerName,
        cells: {},
        totalHours: 0,
        totalYield: 0,
        pendingCount: 0,
      }
      rowMap.set(key, row)
    }
    row.cells[rec.entryDate] = rec
    row.totalHours = roundNumber(row.totalHours + (Number(rec.hours) || 0))
    row.totalYield = roundNumber(row.totalYield + (Number(rec.yieldQty) || 0))
    if (rec.approvalStatus === 'pending') row.pendingCount += 1
  }

  const dates = Array.from(dateSet).sort()
  const rows = Array.from(rowMap.values()).sort((a, b) =>
    `${a.userName}-${a.projectCode}-${a.pricingDetailLabel}`.localeCompare(
      `${b.userName}-${b.projectCode}-${b.pricingDetailLabel}`,
      'zh-CN',
    ),
  )
  return { rows, dates }
}

/** 构建产量审批三级表头列（人 × 项目 × 计价 × 日期） */
export function buildYieldMatrixColumns(dates: readonly string[]): GridColumn<YieldMatrixRow>[] {
  const dateGroups: GridColumn<YieldMatrixRow>[] = dates.map((date) => {
    const shortDate = date.length >= 10 ? date.slice(5) : date
    return {
      key: `date-grp-${date}`,
      label: shortDate,
      align: 'center',
      children: [
        {
          key: `date-sub-${date}`,
          label: date.slice(0, 4),
          align: 'center',
          children: [
            {
              key: `d-${date}`,
              label: '工时 / 产量',
              minWidth: 112,
              align: 'center',
              mono: true,
              valueGetter: (row) => {
                const cell = row.cells[date]
                if (!cell) return ''
                const qty = cell.yieldQty == null ? '—' : formatNum(cell.yieldQty)
                return `${formatNum(cell.hours)}h / ${qty}`
              },
              cellTone: (row) => resolveApprovalCellTone(row.cells[date]?.approvalStatus),
              titleGetter: (row) => {
                const cell = row.cells[date]
                if (!cell) return ''
                const base = `${cell.userName} · ${date} · ${cell.taskTitle}（${cell.hours}h / ${cell.yieldQty ?? 0}${cell.unit}）`
                if (cell.approvalStatus === 'rejected' && cell.rejectReason) {
                  return `${base}\n驳回原因：${cell.rejectReason}`
                }
                if (cell.approvalStatus === 'approved' && cell.postedAt) {
                  return `${base}\n已生效入账：${cell.postedAt}`
                }
                return `${base}\n状态：${APPROVAL_STATUS_LABELS[cell.approvalStatus] || cell.approvalStatus}`
              },
            },
          ],
        },
      ],
    }
  })

  return [
    {
      key: 'userName',
      label: '执行人',
      width: 96,
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计',
    },
    {
      key: 'projectName',
      label: '项目',
      width: 160,
      sticky: 'left',
      stickyOffset: 96,
      valueGetter: (row) => (row.projectCode ? `${row.projectCode} ${row.projectName}` : row.projectName),
    },
    {
      key: 'pricingDetailLabel',
      label: '计价明细',
      width: 132,
      valueGetter: (row) => (row.unit ? `${row.pricingDetailLabel}（${row.unit}）` : row.pricingDetailLabel),
    },
    ...dateGroups,
    {
      key: 'summary-group',
      label: '期间汇总',
      align: 'center',
      sticky: 'right',
      stickyOffset: 0,
      children: [
        {
          key: 'totalHours',
          label: '工时(h)',
          width: 80,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 88,
        },
        {
          key: 'totalYield',
          label: '产量',
          width: 88,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 0,
        },
      ],
    },
  ]
}

/** 构建任务审批矩阵行（人 × 项目 × 计价 × 任务） */
export function buildTaskMatrixRows(records: readonly TaskApprovalRecord[]): {
  rows: TaskMatrixRow[]
  tasks: TaskMatrixColumnMeta[]
} {
  const taskMap = new Map<string, TaskMatrixColumnMeta>()
  const rowMap = new Map<string, TaskMatrixRow>()

  for (const rec of records) {
    if (!taskMap.has(rec.taskId)) {
      taskMap.set(rec.taskId, {
        taskId: rec.taskId,
        taskTitle: rec.taskTitle,
        projectCode: rec.projectCode,
        projectName: rec.projectName,
        pricingDetailLabel: rec.pricingDetailLabel,
        ownerName: rec.ownerName,
      })
    }
    const key = `${rec.userId}::${rec.projectId}::${rec.pricingDetailId}`
    let row = rowMap.get(key)
    if (!row) {
      row = {
        rowKey: key,
        userId: rec.userId,
        userName: rec.userName,
        projectId: rec.projectId,
        projectCode: rec.projectCode,
        projectName: rec.projectName,
        projectStatus: rec.projectStatus,
        pricingDetailId: rec.pricingDetailId,
        pricingDetailLabel: rec.pricingDetailLabel,
        ownerName: rec.ownerName,
        cells: {},
        pendingCount: 0,
        approvedCount: 0,
      }
      rowMap.set(key, row)
    }
    row.cells[rec.taskId] = rec
    if (rec.approvalStatus === 'pending') row.pendingCount += 1
    if (rec.approvalStatus === 'approved') row.approvedCount += 1
  }

  const tasks = Array.from(taskMap.values()).sort((a, b) =>
    `${a.projectCode}-${a.taskTitle}`.localeCompare(`${b.projectCode}-${b.taskTitle}`, 'zh-CN'),
  )
  const rows = Array.from(rowMap.values()).sort((a, b) =>
    `${a.userName}-${a.projectCode}-${a.pricingDetailLabel}`.localeCompare(
      `${b.userName}-${b.projectCode}-${b.pricingDetailLabel}`,
      'zh-CN',
    ),
  )
  return { rows, tasks }
}

/** 构建任务审批同构三级表头列（人 × 项目 × 计价 × 任务） */
export function buildTaskMatrixColumns(tasks: readonly TaskMatrixColumnMeta[]): GridColumn<TaskMatrixRow>[] {
  const taskGroups: GridColumn<TaskMatrixRow>[] = tasks.map((task) => ({
    key: `task-proj-${task.taskId}`,
    label: task.projectName || task.projectCode || '项目',
    align: 'center',
    children: [
      {
        key: `task-price-${task.taskId}`,
        label: task.pricingDetailLabel || '计价明细',
        align: 'center',
        children: [
          {
            key: `t-${task.taskId}`,
            label: task.taskTitle || `任务#${task.taskId}`,
            minWidth: 120,
            align: 'center',
            valueGetter: (row) => {
              const cell = row.cells[task.taskId]
              if (!cell) return ''
              return cell.claimDate ? cell.claimDate.slice(5) : '已申请'
            },
            cellTone: (row) => resolveApprovalCellTone(row.cells[task.taskId]?.approvalStatus),
            titleGetter: (row) => {
              const cell = row.cells[task.taskId]
              if (!cell) return ''
              const base = `${cell.userName} · ${cell.taskTitle}（领取日 ${cell.claimDate}）`
              if (cell.approvalStatus === 'rejected' && cell.rejectReason) {
                return `${base}\n驳回原因：${cell.rejectReason}`
              }
              return `${base}\n状态：${APPROVAL_STATUS_LABELS[cell.approvalStatus] || cell.approvalStatus}`
            },
          },
        ],
      },
    ],
  }))

  return [
    {
      key: 'userName',
      label: '执行人',
      width: 96,
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计',
    },
    {
      key: 'projectName',
      label: '项目',
      width: 160,
      sticky: 'left',
      stickyOffset: 96,
      valueGetter: (row) => (row.projectCode ? `${row.projectCode} ${row.projectName}` : row.projectName),
    },
    {
      key: 'pricingDetailLabel',
      label: '计价明细',
      width: 132,
    },
    ...taskGroups,
    {
      key: 'task-summary-group',
      label: '领取汇总',
      align: 'center',
      sticky: 'right',
      stickyOffset: 0,
      children: [
        {
          key: 'pendingCount',
          label: '待审',
          width: 72,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 72,
        },
        {
          key: 'approvedCount',
          label: '已过',
          width: 72,
          align: 'right',
          mono: true,
          sumTotal: true,
          sticky: 'right',
          stickyOffset: 0,
        },
      ],
    },
  ]
}

/** 校验批量审批请求（返回空字符串表示合法） */
export function validateBatchReviewPayload(
  ids: readonly string[],
  action: ApprovalAction,
  reason: string,
): string {
  if (!ids || ids.length === 0) {
    return '请至少选择一条待审批记录'
  }
  if (action === 'reject' && !reason.trim()) {
    return '驳回操作必须填写驳回原因'
  }
  return ''
}
