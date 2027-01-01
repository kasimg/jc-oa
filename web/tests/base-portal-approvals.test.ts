import { afterEach, describe, expect, it, vi } from 'vitest'
import { existsSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => {
  vi.stubEnv('VITE_API_DOMAINS', '')
})

import {
  APPROVAL_TABS,
  buildTaskMatrixColumns,
  buildTaskMatrixRows,
  buildYieldMatrixColumns,
  buildYieldMatrixRows,
  canReviewApprovalRecord,
  filterApprovalRecordsByRole,
  filterTaskApprovalRecords,
  filterYieldApprovalRecords,
  resolveApprovalCellTone,
  validateBatchReviewPayload,
  type TaskApprovalRecord,
  type YieldApprovalRecord,
} from '../base-portal/src/views/approvals/approvalModel'
import {
  batchReviewTaskApprovals,
  batchReviewYieldApprovals,
  loadTaskApprovals,
  loadYieldApprovals,
} from '../base-portal/src/views/approvals/approvalApi'
import { buildHeaderRows } from '../base-portal/src/components/gridModel'

const SAMPLE_YIELD: YieldApprovalRecord[] = [
  {
    id: 'y1',
    baseId: '10',
    userId: 'u1',
    userName: '张三',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '智驾标注一期',
    projectStatus: 'in_progress',
    pricingDetailId: 'pd1',
    pricingDetailLabel: '2D框标注',
    unit: '框',
    taskId: 't1',
    taskTitle: '车道线标注',
    ownerUserId: 'lead1',
    ownerName: '李负责人',
    entryDate: '2026-12-28',
    hours: 4,
    yieldQty: 120,
    approvalStatus: 'pending',
    rejectReason: '',
    postedAt: '',
  },
  {
    id: 'y2',
    baseId: '10',
    userId: 'u1',
    userName: '张三',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '智驾标注一期',
    projectStatus: 'paused',
    pricingDetailId: 'pd1',
    pricingDetailLabel: '2D框标注',
    unit: '框',
    taskId: 't1',
    taskTitle: '车道线标注',
    ownerUserId: 'lead1',
    ownerName: '李负责人',
    entryDate: '2026-12-29',
    hours: 8,
    yieldQty: 260,
    approvalStatus: 'pending',
    rejectReason: '',
    postedAt: '',
  },
  {
    id: 'y3',
    baseId: '10',
    userId: 'u2',
    userName: '王五',
    projectId: 'p2',
    projectCode: 'PRJ-02',
    projectName: '语音转写二期',
    projectStatus: 'ended',
    pricingDetailId: 'pd2',
    pricingDetailLabel: '中文转写',
    unit: '分钟',
    taskId: 't2',
    taskTitle: '客服录音转写',
    ownerUserId: 'lead2',
    ownerName: '赵负责人',
    entryDate: '2026-12-28',
    hours: 6,
    yieldQty: 90,
    approvalStatus: 'approved',
    rejectReason: '',
    postedAt: '2026-12-30T10:00:00',
  },
  {
    id: 'y4',
    baseId: '10',
    userId: 'u2',
    userName: '王五',
    projectId: 'p2',
    projectCode: 'PRJ-02',
    projectName: '语音转写二期',
    projectStatus: 'ended',
    pricingDetailId: 'pd2',
    pricingDetailLabel: '中文转写',
    unit: '分钟',
    taskId: 't2',
    taskTitle: '客服录音转写',
    ownerUserId: 'lead2',
    ownerName: '赵负责人',
    entryDate: '2026-12-29',
    hours: 3.5,
    yieldQty: 40,
    approvalStatus: 'rejected',
    rejectReason: '产量与质检记录不一致',
    postedAt: '',
  },
]

const SAMPLE_TASKS: TaskApprovalRecord[] = [
  {
    id: 'c1',
    baseId: '10',
    userId: 'u1',
    userName: '张三',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '智驾标注一期',
    projectStatus: 'in_progress',
    pricingDetailId: 'pd1',
    pricingDetailLabel: '2D框标注',
    unit: '框',
    taskId: 't1',
    taskTitle: '车道线标注',
    ownerUserId: 'lead1',
    ownerName: '李负责人',
    claimDate: '2026-12-20',
    approvalStatus: 'pending',
    rejectReason: '',
  },
  {
    id: 'c2',
    baseId: '10',
    userId: 'u2',
    userName: '王五',
    projectId: 'p2',
    projectCode: 'PRJ-02',
    projectName: '语音转写二期',
    projectStatus: 'paused',
    pricingDetailId: 'pd2',
    pricingDetailLabel: '中文转写',
    unit: '分钟',
    taskId: 't2',
    taskTitle: '客服录音转写',
    ownerUserId: 'lead2',
    ownerName: '赵负责人',
    claimDate: '2026-12-21',
    approvalStatus: 'pending',
    rejectReason: '',
  },
]

describe('base-portal 04 统一审批台模型', () => {
  it('仅保留同级同构双签：产量审批与任务审批', () => {
    expect(APPROVAL_TABS.map((t) => t.key)).toEqual(['yield', 'tasks'])
    expect(APPROVAL_TABS.map((t) => t.label)).toEqual(['产量审批', '任务审批'])
    const combinedLabels = APPROVAL_TABS.map((t) => t.label).join(',')
    expect(combinedLabels).not.toContain('出勤审批')
    expect(combinedLabels).not.toContain('联审')
    expect(combinedLabels).not.toContain('量结')
  })

  it('纯底色映射审批状态：待审 warn / 通过 ok / 驳回 danger', () => {
    expect(resolveApprovalCellTone('pending')).toBe('warn')
    expect(resolveApprovalCellTone('approved')).toBe('ok')
    expect(resolveApprovalCellTone('rejected')).toBe('danger')
    expect(resolveApprovalCellTone('')).toBe('none')
    expect(resolveApprovalCellTone(undefined)).toBe('none')
  })

  it('产量审批构建 人 × 项目 × 计价 × 日期 三级表头矩阵并正确合计', () => {
    const { rows, dates } = buildYieldMatrixRows(SAMPLE_YIELD)
    expect(dates).toEqual(['2026-12-28', '2026-12-29'])
    expect(rows).toHaveLength(2)
    const zhang = rows.find((r) => r.userName === '张三')!
    expect(zhang).toBeDefined()
    expect(zhang.totalHours).toBe(12)
    expect(zhang.totalYield).toBe(380)

    const cols = buildYieldMatrixColumns(dates)
    const layout = buildHeaderRows(cols)
    expect(layout.depth).toBe(3)
    expect(layout.rows[0]?.[0]?.label).toBe('执行人')
    expect(layout.rows[0]?.[0]?.sticky).toBe('left')
    const lastTop = layout.rows[0]?.[layout.rows[0].length - 1]
    expect(lastTop?.sticky).toBe('right')
  })

  it('任务审批构建 人 × 项目 × 计价 × 任务 同构三级表头矩阵', () => {
    const { rows, tasks } = buildTaskMatrixRows(SAMPLE_TASKS)
    expect(tasks.map((t) => t.taskId)).toEqual(['t1', 't2'])
    expect(rows).toHaveLength(2)

    const cols = buildTaskMatrixColumns(tasks)
    const layout = buildHeaderRows(cols)
    expect(layout.depth).toBe(3)
    expect(layout.rows[0]?.[0]?.sticky).toBe('left')
    expect(layout.rows[0]?.[layout.rows[0].length - 1]?.sticky).toBe('right')
  })

  it('任务负责人仅看名下记录，基地负责人/总部兼管可见全部并兜底代审', () => {
    const leaderView = filterApprovalRecordsByRole(SAMPLE_YIELD, 'task_leader', 'lead1')
    expect(leaderView.map((r) => r.id)).toEqual(['y1', 'y2'])

    const managerView = filterApprovalRecordsByRole(SAMPLE_YIELD, 'base_manager', 'mgr1')
    expect(managerView).toHaveLength(4)

    const hqView = filterApprovalRecordsByRole(SAMPLE_YIELD, 'hq_multi', 'hq1')
    expect(hqView).toHaveLength(4)

    const empView = filterApprovalRecordsByRole(SAMPLE_YIELD, 'employee', 'u1')
    expect(empView).toHaveLength(0)
  })

  it('项目暂停或结束后，仍允许审批在途 pending 记录；非 pending 禁止重复审批', () => {
    // 暂停项目 + pending -> 任务负责人可审
    expect(canReviewApprovalRecord(SAMPLE_YIELD[1]!, 'task_leader', 'lead1')).toBe(true)
    // 暂停项目 + pending -> 基地负责人兜底可审
    expect(canReviewApprovalRecord(SAMPLE_TASKS[1]!, 'base_manager', 'mgr1')).toBe(true)
    // 非对应任务负责人不可审
    expect(canReviewApprovalRecord(SAMPLE_YIELD[1]!, 'task_leader', 'lead2')).toBe(false)
    // 已通过 / 已驳回记录不可重复审批
    expect(canReviewApprovalRecord(SAMPLE_YIELD[2]!, 'base_manager', 'mgr1')).toBe(false)
    expect(canReviewApprovalRecord(SAMPLE_YIELD[3]!, 'base_manager', 'mgr1')).toBe(false)
    // 普通员工不可审
    expect(canReviewApprovalRecord(SAMPLE_YIELD[0]!, 'employee', 'u1')).toBe(false)
  })

  it('筛选条件正确过滤产量审批与任务审批记录', () => {
    const yFiltered = filterYieldApprovalRecords(SAMPLE_YIELD, {
      startDate: '2026-12-29',
      endDate: '2026-12-30',
      projectId: 'p1',
      status: 'pending',
      keyword: '张三',
    })
    expect(yFiltered.map((r) => r.id)).toEqual(['y2'])

    const tFiltered = filterTaskApprovalRecords(SAMPLE_TASKS, {
      startDate: '2026-12-21',
      endDate: '2026-12-31',
      projectId: 'p2',
      status: 'pending',
      keyword: '转写',
    })
    expect(tFiltered.map((r) => r.id)).toEqual(['c2'])
  })

  it('批量审批校验：空选拦截，驳回必填原因，通过免原因', () => {
    expect(validateBatchReviewPayload([], 'approve', '')).toContain('请至少选择')
    expect(validateBatchReviewPayload(['y1'], 'reject', '   ')).toContain('驳回原因')
    expect(validateBatchReviewPayload(['y1'], 'reject', '数据异常')).toBe('')
    expect(validateBatchReviewPayload(['y1', 'y2'], 'approve', '')).toBe('')
  })
})

describe('base-portal 04 统一审批台 API 契约', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('loadYieldApprovals 与 batchReviewYieldApprovals 携带 baseId 并解析信封', async () => {
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.includes('/approvals/yield/batch')) {
        return new Response(
          JSON.stringify({ code: 'OK', message: '', data: { processedIds: ['y1'], action: 'approve', postedCount: 1 } }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        )
      }
      return new Response(
        JSON.stringify({ code: 'OK', message: '', data: { rows: SAMPLE_YIELD, hiddenColumns: {} } }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      )
    })

    const rows = await loadYieldApprovals('10', { startDate: '2026-12-01', endDate: '2026-12-31' })
    expect(rows).toHaveLength(4)
    expect(fetchMock.mock.calls[0]?.[0]).toContain('/base-portal/approvals/yield?baseId=10')

    const res = await batchReviewYieldApprovals('10', ['y1'], 'approve', '')
    expect(res.processedIds).toEqual(['y1'])
    expect(res.postedCount).toBe(1)
  })

  it('loadTaskApprovals 与 batchReviewTaskApprovals 携带 baseId 并拒绝空 baseId', async () => {
    await expect(loadTaskApprovals('')).rejects.toThrow('请先选择基地')
    await expect(loadYieldApprovals('')).rejects.toThrow('请先选择基地')

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.includes('/approvals/tasks/batch')) {
        return new Response(
          JSON.stringify({ code: 'OK', message: '', data: { processedIds: ['c1'], action: 'reject', postedCount: 0 } }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        )
      }
      return new Response(
        JSON.stringify({ code: 'OK', message: '', data: { rows: SAMPLE_TASKS, hiddenColumns: {} } }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      )
    })

    const rows = await loadTaskApprovals('10')
    expect(rows).toHaveLength(2)
    const res = await batchReviewTaskApprovals('10', ['c1'], 'reject', '名额已满')
    expect(res.processedIds).toEqual(['c1'])
  })
})

describe('base-portal 04 视图结构守卫', () => {
  const viewPath = resolve(import.meta.dirname, '../base-portal/src/views/approvals/ApprovalView.vue')

  it('ApprovalView 存在并复用公共网格、左侧筛选栏、顶栏动作槽，无旧审批与状态胶囊', () => {
    expect(existsSync(viewPath)).toBe(true)
    const src = readFileSync(viewPath, 'utf-8')
    expect(src).toContain('BasePortalFilterRail')
    expect(src).toContain('BasePortalGrid')
    expect(src).toContain('#bp-topbar-page-actions')
    expect(src).toContain('产量审批')
    expect(src).toContain('任务审批')
    expect(src).not.toContain('出勤审批')
    expect(src).toContain('show-footer')
  })
})
