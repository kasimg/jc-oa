// 基地门户 02 号工单测试：去班组化任务模型、项目状态实时同步、角色数据域裁剪、批量领取幂等与 API 契约
// 默认 node 环境（严禁使用 jsdom）
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  TASK_PROJECT_STATUS_LABELS,
  allowedViewsForRole,
  applyBatchClaim,
  buildTaskColumns,
  canApproveInFlight,
  canClaimTask,
  canCreateTask,
  canSubmitNewEntry,
  filterTasksByRoleAndScope,
  getClaimableTasks,
  normalizeProjectStatus,
  validateTaskDraft,
  type BasePortalTaskRow,
  type TaskDraftInput,
} from '../base-portal/src/views/tasks/tasksModel'
import {
  batchClaimPortalTasks,
  createPortalTask,
  loadPortalTasks,
} from '../base-portal/src/views/tasks/tasksApi'

function makeTask(overrides: Partial<BasePortalTaskRow> = {}): BasePortalTaskRow {
  return {
    id: '101',
    baseId: '1',
    zone: 2,
    projectId: 'p1',
    projectCode: 'PRJ-001',
    projectName: '镇江图像标注一期',
    projectStartDate: '2026-10-01',
    projectStatus: 'in_progress',
    pricingDetailId: 'pd-1',
    pricingDetailLabel: '2D框标注 · 张 · 初标',
    unit: '张',
    title: '镇江图像标注一期-初标任务',
    ownerUserId: 'u-lead-1',
    ownerName: '陈主管',
    perfRuleId: '',
    perfRuleName: '',
    executorCount: 3,
    claimedByMe: false,
    claimDate: '',
    claimStatus: 'none',
    inFlightPendingCount: 0,
    ...overrides,
  }
}

describe('base-portal tasks: 去班组化与项目状态实时同步', () => {
  it('列定义与状态文案不包含班组/一组/二组/任务组长术语，统一使用任务负责人与执行人', () => {
    const cols = buildTaskColumns()
    const labels = cols.flatMap((c) => [c.label, ...(c.children?.map((ch) => ch.label) ?? [])])
    const joined = labels.join('|')
    expect(joined).toContain('任务负责人')
    expect(joined).toContain('执行人')
    expect(joined).not.toMatch(/班组|一组|二组|任务组长/)

    expect(TASK_PROJECT_STATUS_LABELS.in_progress).toBe('进行中')
    expect(TASK_PROJECT_STATUS_LABELS.paused).toBe('暂停')
    expect(TASK_PROJECT_STATUS_LABELS.ended).toBe('已结束')
  })

  it('任务状态与所属项目实时同步：进行中可领取可录入；暂停/已结束禁新领取禁新增录入但允许在途审批', () => {
    expect(normalizeProjectStatus('in_progress')).toBe('in_progress')
    expect(normalizeProjectStatus('paused')).toBe('paused')
    expect(normalizeProjectStatus('ended')).toBe('ended')
    expect(normalizeProjectStatus('进行中')).toBe('in_progress')
    expect(normalizeProjectStatus('暂停')).toBe('paused')
    expect(normalizeProjectStatus('已结束')).toBe('ended')

    const active = makeTask({ projectStatus: 'in_progress', claimedByMe: false, inFlightPendingCount: 2 })
    const paused = makeTask({ projectStatus: 'paused', claimedByMe: true, inFlightPendingCount: 3 })
    const ended = makeTask({ projectStatus: 'ended', claimedByMe: true, inFlightPendingCount: 1 })

    expect(canClaimTask(active)).toBe(true)
    expect(canSubmitNewEntry(active)).toBe(true)
    expect(canApproveInFlight(active)).toBe(true)

    expect(canClaimTask(paused)).toBe(false)
    expect(canSubmitNewEntry(paused)).toBe(false)
    expect(canApproveInFlight(paused)).toBe(true)

    expect(canClaimTask(ended)).toBe(false)
    expect(canSubmitNewEntry(ended)).toBe(false)
    expect(canApproveInFlight(ended)).toBe(true)
  })

  it('已领取任务不可重复领取', () => {
    const claimed = makeTask({ projectStatus: 'in_progress', claimedByMe: true, claimStatus: 'approved' })
    const pendingClaim = makeTask({ projectStatus: 'in_progress', claimedByMe: true, claimStatus: 'pending' })
    expect(canClaimTask(claimed)).toBe(false)
    expect(canClaimTask(pendingClaim)).toBe(false)
  })
})

describe('base-portal tasks: 新建任务校验与角色可见范围裁剪', () => {
  it('强制绑定唯一项目、执行计价明细与任务负责人；绩效规则允许留空推迟补入', () => {
    const valid: TaskDraftInput = {
      projectId: 'p1',
      pricingDetailId: 'pd-1',
      ownerUserId: 'u-lead-1',
      title: '测试任务',
      perfRuleId: '',
    }
    expect(validateTaskDraft(valid)).toEqual({ valid: true, errors: {} })

    const missingProject = validateTaskDraft({ ...valid, projectId: '' })
    expect(missingProject.valid).toBe(false)
    expect(missingProject.errors.projectId).toBeTruthy()

    const missingPricing = validateTaskDraft({ ...valid, pricingDetailId: '' })
    expect(missingPricing.valid).toBe(false)
    expect(missingPricing.errors.pricingDetailId).toBeTruthy()

    const missingOwner = validateTaskDraft({ ...valid, ownerUserId: '' })
    expect(missingOwner.valid).toBe(false)
    expect(missingOwner.errors.ownerUserId).toBeTruthy()
  })

  it('四类角色可见视角与数据域裁剪严格隔离', () => {
    expect(allowedViewsForRole('hq_multi')).toEqual(['all', 'owned', 'claimed'])
    expect(allowedViewsForRole('base_manager')).toEqual(['all', 'owned', 'claimed'])
    expect(allowedViewsForRole('task_leader')).toEqual(['owned', 'claimed'])
    expect(allowedViewsForRole('employee')).toEqual(['claimed'])

    expect(canCreateTask('hq_multi')).toBe(true)
    expect(canCreateTask('base_manager')).toBe(true)
    expect(canCreateTask('task_leader')).toBe(false)
    expect(canCreateTask('employee')).toBe(false)

    const tasks = [
      makeTask({ id: '1', ownerUserId: 'u-lead-1', claimedByMe: false }),
      makeTask({ id: '2', ownerUserId: 'u-lead-1', claimedByMe: true }),
      makeTask({ id: '3', ownerUserId: 'u-lead-2', claimedByMe: true }),
      makeTask({ id: '4', ownerUserId: 'u-lead-2', claimedByMe: false }),
    ]

    expect(filterTasksByRoleAndScope(tasks, 'base_manager', 'all', 'u-lead-1').map((t) => t.id)).toEqual(['1', '2', '3', '4'])
    expect(filterTasksByRoleAndScope(tasks, 'task_leader', 'all', 'u-lead-1').map((t) => t.id)).toEqual(['1', '2'])
    expect(filterTasksByRoleAndScope(tasks, 'task_leader', 'owned', 'u-lead-1').map((t) => t.id)).toEqual(['1', '2'])
    expect(filterTasksByRoleAndScope(tasks, 'task_leader', 'claimed', 'u-lead-1').map((t) => t.id)).toEqual(['2', '3'])
    expect(filterTasksByRoleAndScope(tasks, 'employee', 'all', 'u-emp-1').map((t) => t.id)).toEqual(['2', '3'])
    expect(filterTasksByRoleAndScope(tasks, 'employee', 'owned', 'u-emp-1').map((t) => t.id)).toEqual(['2', '3'])
  })
})

describe('base-portal tasks: 批量领取幂等与状态过滤', () => {
  it('仅返回进行中且尚未被当前员工领取的任务；重复领取幂等跳过并记录领取日期', () => {
    const tasks = [
      makeTask({ id: '1', projectStatus: 'in_progress', claimedByMe: false }),
      makeTask({ id: '2', projectStatus: 'in_progress', claimedByMe: true, claimDate: '2026-10-05', claimStatus: 'approved' }),
      makeTask({ id: '3', projectStatus: 'paused', claimedByMe: false }),
      makeTask({ id: '4', projectStatus: 'ended', claimedByMe: false }),
      makeTask({ id: '5', projectStatus: 'in_progress', claimedByMe: false }),
    ]

    expect(getClaimableTasks(tasks).map((t) => t.id)).toEqual(['1', '5'])

    const res = applyBatchClaim(tasks, ['1', '1', '2', '3', '4', '5'], '2026-12-31')
    expect(res.claimedIds).toEqual(['1', '5'])
    expect(res.skippedIds.sort()).toEqual(['2', '3', '4'])

    const t1 = res.tasks.find((t) => t.id === '1')!
    expect(t1.claimedByMe).toBe(true)
    expect(t1.claimDate).toBe('2026-12-31')
    expect(t1.executorCount).toBe(4)

    const t2 = res.tasks.find((t) => t.id === '2')!
    expect(t2.claimDate).toBe('2026-10-05')
    expect(t2.executorCount).toBe(3)
  })
})

describe('base-portal tasksApi: 契约与 fail-closed', () => {
  const originalFetch = globalThis.fetch

  afterEach(() => {
    globalThis.fetch = originalFetch
    vi.restoreAllMocks()
  })

  it('baseId 为空时直接拒绝请求（fail-closed）', async () => {
    const fetchMock = vi.fn()
    globalThis.fetch = fetchMock
    await expect(loadPortalTasks('')).rejects.toThrow('请先选择基地')
    await expect(batchClaimPortalTasks('', ['1'])).rejects.toThrow('请先选择基地')
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('loadPortalTasks / createPortalTask / batchClaimPortalTasks 正确拼接路径与参数', async () => {
    const fetchMock = vi.fn().mockImplementation(async (url: string) => {
      if (url.includes('/batch-claim')) {
        return new Response(
          JSON.stringify({ code: 'OK', message: 'ok', data: { claimedIds: ['1'], skippedIds: ['2'], claimDate: '2026-12-31' } }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        )
      }
      if (url.includes('/base-portal/tasks') && !url.includes('?')) {
        return new Response(
          JSON.stringify({ code: 'OK', message: 'ok', data: { id: '201' } }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        )
      }
      return new Response(
        JSON.stringify({ code: 'OK', message: 'ok', data: { rows: [makeTask()], hiddenColumns: {} } }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      )
    })
    globalThis.fetch = fetchMock

    const rows = await loadPortalTasks('base-1', { scope: 'owned', status: 'in_progress' })
    expect(rows).toHaveLength(1)
    expect(fetchMock.mock.calls[0]?.[0]).toContain('/base-portal/tasks?')
    expect(fetchMock.mock.calls[0]?.[0]).toContain('baseId=base-1')
    expect(fetchMock.mock.calls[0]?.[0]).toContain('scope=owned')

    const created = await createPortalTask('base-1', {
      projectId: 'p1',
      pricingDetailId: 'pd-1',
      ownerUserId: 'u-lead-1',
      title: '新任务',
      perfRuleId: '',
    })
    expect(created.id).toBe('201')

    const claimed = await batchClaimPortalTasks('base-1', ['1', '2'])
    expect(claimed.claimedIds).toEqual(['1'])
    expect(claimed.skippedIds).toEqual(['2'])
  })
})
