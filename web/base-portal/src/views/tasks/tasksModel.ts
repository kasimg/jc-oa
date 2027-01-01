// 基地门户「基地任务」纯逻辑模型（ADR 0031 / 02 号工单）：
// 1. 彻底去班组化：围绕「任务负责人 × 执行人」建模，严禁出现班组/一组/二组/任务组长术语。
// 2. 任务状态与所属项目实时同步：进行中可领取与新增录入；暂停/已结束禁新领取与新增录入，但允许继续审批已在途记录。
// 3. 四类角色严格裁剪可见视角：总部/基地负责人看全部；任务负责人看我负责的/我领取的；普通员工仅看我领取的。
// 4. 批量领取幂等过滤：一次领取记录领取日期，任务期间持续有效。
import type { GridColumn, GridTone } from '../../components/gridModel'
import type { BasePortalRole } from '../../nav'

export type ProjectSyncStatus = 'in_progress' | 'paused' | 'ended'
export type TaskViewScope = 'all' | 'owned' | 'claimed'
export type TaskClaimStatus = 'none' | 'pending' | 'approved' | 'rejected'

export const TASK_PROJECT_STATUS_LABELS: Record<ProjectSyncStatus, string> = {
  in_progress: '进行中',
  paused: '暂停',
  ended: '已结束',
}

export const TASK_VIEW_SCOPE_LABELS: Record<TaskViewScope, string> = {
  all: '全部任务',
  owned: '我负责的',
  claimed: '我领取的',
}

export interface BasePortalTaskRow {
  id: string
  baseId: string
  zone: number
  projectId: string
  projectCode: string
  projectName: string
  projectStartDate: string
  projectStatus: ProjectSyncStatus
  pricingDetailId: string
  pricingDetailLabel: string
  unit: string
  title: string
  ownerUserId: string
  ownerName: string
  perfRuleId: string
  perfRuleName: string
  executorCount: number
  claimedByMe: boolean
  claimDate: string
  claimStatus: TaskClaimStatus
  inFlightPendingCount: number
}

export interface TaskDraftInput {
  projectId: string
  pricingDetailId: string
  ownerUserId: string
  title: string
  perfRuleId?: string
}

export interface TaskDraftValidationResult {
  valid: boolean
  errors: Partial<Record<keyof TaskDraftInput, string>>
}

export interface TaskFilterState {
  keyword: string
  projectId: string
  status: 'all' | ProjectSyncStatus
  ownerName: string
}

export interface BatchClaimApplyResult {
  tasks: BasePortalTaskRow[]
  claimedIds: string[]
  skippedIds: string[]
}

/** 归一化所属项目状态 */
export function normalizeProjectStatus(raw: unknown): ProjectSyncStatus {
  const val = raw == null ? '' : String(raw).trim()
  if (val === 'paused' || val === '暂停' || val === '2') return 'paused'
  if (val === 'ended' || val === '已结束' || val === '3' || val === 'closed') return 'ended'
  return 'in_progress'
}

/** 任务状态是否允许新领取（仅所属项目为进行中且本人未领取/待审） */
export function canClaimTask(task: BasePortalTaskRow): boolean {
  if (task.projectStatus !== 'in_progress') return false
  if (task.claimedByMe) return false
  if (task.claimStatus === 'approved' || task.claimStatus === 'pending') return false
  return true
}

/** 任务状态是否允许新增工时/产量录入（严格同步所属项目状态） */
export function canSubmitNewEntry(task: BasePortalTaskRow): boolean {
  return task.projectStatus === 'in_progress'
}

/** 项目暂停或已结束后，仍允许任务负责人继续审批已在途待审记录 */
export function canApproveInFlight(task: BasePortalTaskRow): boolean {
  return task.inFlightPendingCount >= 0
}

/** 是否允许当前角色新建/编辑基地经营任务 */
export function canCreateTask(role: BasePortalRole): boolean {
  return role === 'hq_multi' || role === 'base_manager'
}

/** 按角色返回允许切换的视角清单 */
export function allowedViewsForRole(role: BasePortalRole): TaskViewScope[] {
  if (role === 'hq_multi' || role === 'base_manager') {
    return ['all', 'owned', 'claimed']
  }
  if (role === 'task_leader') {
    return ['owned', 'claimed']
  }
  return ['claimed']
}

/** 归一化当前视角（越权视角自动收束至该角色默认视角） */
export function resolveAllowedScope(role: BasePortalRole, requested: TaskViewScope): TaskViewScope {
  const allowed = allowedViewsForRole(role)
  return allowed.includes(requested) ? requested : allowed[0]!
}

/** 校验新建/编辑基地经营任务草稿（绩效规则允许留空推迟补入） */
export function validateTaskDraft(draft: TaskDraftInput): TaskDraftValidationResult {
  const errors: Partial<Record<keyof TaskDraftInput, string>> = {}
  if (!draft.projectId.trim()) {
    errors.projectId = '请选择所属项目'
  }
  if (!draft.pricingDetailId.trim()) {
    errors.pricingDetailId = '请绑定一条执行计价明细'
  }
  if (!draft.ownerUserId.trim()) {
    errors.ownerUserId = '请指定任务负责人'
  }
  return {
    valid: Object.keys(errors).length === 0,
    errors,
  }
}

/** 按角色与视角裁剪任务列表 */
export function filterTasksByRoleAndScope(
  tasks: readonly BasePortalTaskRow[],
  role: BasePortalRole,
  requestedScope: TaskViewScope,
  currentUserId: string,
): BasePortalTaskRow[] {
  const scope = resolveAllowedScope(role, requestedScope)
  if (scope === 'all') {
    return [...tasks]
  }
  if (scope === 'owned') {
    return tasks.filter((t) => Boolean(currentUserId) && t.ownerUserId === currentUserId)
  }
  return tasks.filter((t) => t.claimedByMe)
}

/** 叠加左侧 FilterRail 筛选条件 */
export function applyTaskFilters(
  tasks: readonly BasePortalTaskRow[],
  filter: TaskFilterState,
): BasePortalTaskRow[] {
  const kw = filter.keyword.trim().toLowerCase()
  return tasks.filter((t) => {
    if (filter.projectId && t.projectId !== filter.projectId) return false
    if (filter.status !== 'all' && t.projectStatus !== filter.status) return false
    if (filter.ownerName && t.ownerName !== filter.ownerName) return false
    if (kw) {
      const hay = `${t.title} ${t.projectName} ${t.projectCode} ${t.pricingDetailLabel} ${t.ownerName}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
}

/** 获取当前员工可参与批量领取的任务（仅进行中且未领取） */
export function getClaimableTasks(tasks: readonly BasePortalTaskRow[]): BasePortalTaskRow[] {
  return tasks.filter(canClaimTask)
}

/** 应用批量领取（幂等去重 + 过滤暂停/已结束/已领取 + 记录领取日期） */
export function applyBatchClaim(
  tasks: readonly BasePortalTaskRow[],
  selectedIds: readonly string[],
  claimDate: string,
): BatchClaimApplyResult {
  const uniqueIds = Array.from(new Set(selectedIds.filter(Boolean)))
  const selectedSet = new Set(uniqueIds)
  const claimedIds: string[] = []
  const skippedIds: string[] = []

  const nextTasks = tasks.map((task) => {
    if (!selectedSet.has(task.id)) return task
    if (!canClaimTask(task)) {
      skippedIds.push(task.id)
      return task
    }
    claimedIds.push(task.id)
    return {
      ...task,
      claimedByMe: true,
      claimDate: task.claimDate || claimDate,
      claimStatus: 'pending' as TaskClaimStatus,
      executorCount: task.executorCount + 1,
    }
  })

  return { tasks: nextTasks, claimedIds, skippedIds }
}

/** 状态单元格纯底色映射（无状态胶囊） */
export function projectStatusTone(status: ProjectSyncStatus): GridTone {
  if (status === 'in_progress') return 'ok'
  if (status === 'paused') return 'warn'
  return 'muted'
}

/** 领取状态纯底色映射（无状态胶囊） */
export function claimStatusTone(row: BasePortalTaskRow): GridTone {
  if (!row.claimedByMe) return 'none'
  if (row.claimStatus === 'approved') return 'ok'
  if (row.claimStatus === 'pending') return 'info'
  if (row.claimStatus === 'rejected') return 'danger'
  return 'accent'
}

function claimStatusText(row: BasePortalTaskRow): string {
  if (!row.claimedByMe) return row.projectStatus === 'in_progress' ? '可领取' : '不可领'
  if (row.claimStatus === 'approved') return row.claimDate ? `已生效 · ${row.claimDate}` : '已生效'
  if (row.claimStatus === 'pending') return row.claimDate ? `待审批 · ${row.claimDate}` : '待审批'
  if (row.claimStatus === 'rejected') return '已驳回'
  return '已领取'
}

/** 基地任务公共网格列定义（严格复用 BasePortalGrid，多级表头、首尾粘性冻结、合计尾行、纯底色无胶囊） */
export function buildTaskColumns(): GridColumn<BasePortalTaskRow>[] {
  return [
    {
      key: 'title',
      label: '任务名称',
      minWidth: 200,
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计',
    },
    {
      key: 'projectGroup',
      label: '所属项目（唯一绑定）',
      children: [
        { key: 'projectCode', label: '项目编号', width: 110, mono: true },
        { key: 'projectName', label: '项目名称', minWidth: 160 },
        { key: 'projectStartDate', label: '起始时间', width: 110, align: 'center', mono: true },
      ],
    },
    {
      key: 'pricingDetailLabel',
      label: '执行计价明细',
      minWidth: 180,
    },
    {
      key: 'projectStatus',
      label: '项目/任务状态',
      width: 110,
      align: 'center',
      valueGetter: (row) => TASK_PROJECT_STATUS_LABELS[row.projectStatus],
      cellTone: (row) => projectStatusTone(row.projectStatus),
      titleGetter: (row) =>
        row.projectStatus === 'in_progress'
          ? '进行中：允许新领取与新增录入'
          : '已同步项目状态：禁新领取与新增录入，允许审批在途待审记录',
    },
    {
      key: 'ownerName',
      label: '任务负责人',
      width: 110,
      align: 'center',
    },
    {
      key: 'perfRuleName',
      label: '绩效规则',
      minWidth: 130,
      valueGetter: (row) => row.perfRuleName || '待补入',
      cellTone: (row) => (row.perfRuleName ? 'none' : 'muted'),
    },
    {
      key: 'executorCount',
      label: '执行人数',
      width: 90,
      align: 'right',
      mono: true,
      sumTotal: true,
    },
    {
      key: 'inFlightPendingCount',
      label: '在途待审',
      width: 90,
      align: 'right',
      mono: true,
      sumTotal: true,
      cellTone: (row) => (row.inFlightPendingCount > 0 ? 'warn' : 'none'),
    },
    {
      key: 'claimStatus',
      label: '领取状态',
      width: 145,
      align: 'center',
      sticky: 'right',
      stickyOffset: 0,
      valueGetter: (row) => claimStatusText(row),
      cellTone: (row) => claimStatusTone(row),
    },
  ]
}
