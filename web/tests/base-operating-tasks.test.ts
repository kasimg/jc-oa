// @vitest-environment jsdom
// 基地经营 Ticket 04 前端单元测试与接线验证：
// ① data/baseOperatingTasks.ts 任务列表/可选项/详情/核对/日报留痕/量结解锁契约
// ② 视图接线与红线检查（useFormDirty / useResetOnOpen / 外部支援警示 / 考勤并排核对 / 无异常门禁 / 解锁重结）
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating,base,attendance'))

import {
  OPERATING_TASKS,
  fetchOperatingTaskDetail,
  fetchOperatingTaskOptions,
  fetchOperatingTaskRecon,
  loadOperatingTasks,
  saveOperatingTask,
  saveOperatingTaskDaily,
  saveOperatingTaskMember,
  settleOperatingTask,
  unlockOperatingTask,
} from '@/data/baseOperatingTasks'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('基地经营任务 Ticket 04 · data/baseOperatingTasks 契约', () => {
  it('空 baseId 与空 projectCode 时返回空列表而不越权放宽查询', async () => {
    const res = await loadOperatingTasks({})
    expect(res).toEqual([])
    expect(OPERATING_TASKS).toHaveLength(0)
  })

  it('任务列表、可选项、详情、考勤日报核对、成员外部支援提示、量结与解锁全链路', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      if (url.includes('/base-operating/tasks/list')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                id: '501',
                projectCode: 'PRJ-01',
                projectName: '语音标注项目',
                baseId: '10',
                baseName: '常州基地',
                pricingDetailId: '801',
                title: '转写计绩组',
                status: 1,
                statusText: '进行中',
                dataType: '语音转写',
                unit: '条',
                stage: '标注',
                comboText: '语音转写/条/标注',
                estQty: '1000',
                calcPerf: true,
                calcPerfText: '计算绩效',
                leaderEmpId: '21',
                leaderName: '组长甲',
                memberCount: 2,
                activeSettleMonths: 1,
                remark: '',
              },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/base-operating/tasks/options')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                pricingDetails: [
                  {
                    detailId: '801',
                    projectId: '1',
                    projectCode: 'PRJ-01',
                    projectName: '语音标注项目',
                    stage: '标注',
                    dataType: '语音转写',
                    unit: '条',
                    queue: '',
                    comboText: '语音转写/条/标注',
                    mountedToBase: true,
                    baseApPrice: '1.5000',
                  },
                ],
                employees: [
                  {
                    empId: '99',
                    empNo: 'HQ-01',
                    empName: '总部支援',
                    deptName: '总部',
                    ownBaseId: null,
                    ownBaseName: '',
                    externalSupport: true,
                    supportWarning: '非本基地人员不计入本基地绩效与薪酬',
                  },
                ],
                bases: [{ id: '10', baseName: '常州基地', code: 'BASE-010' }],
              },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/base-operating/tasks/detail')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                task: { id: '501', projectCode: 'PRJ-01', projectName: '语音标注项目', baseId: '10', baseName: '常州基地', title: '转写计绩组', status: 1, statusText: '进行中', calcPerf: true },
                members: [
                  { id: '1', empId: '99', empName: '总部支援', empNo: 'HQ-01', deptName: '总部', ownBaseName: '', externalSupport: true, supportWarning: '非本基地人员不计入本基地绩效与薪酬', joinDate: '2026-12-01', quitDate: '', active: true },
                ],
                settles: [
                  { id: '701', taskId: '501', ym: '2026-11', versionNo: 1, status: 'UNLOCKED', statusText: '已解锁', totalQty: '100', settledName: '组长甲', settledAt: '2026-12-01 10:00:00', unlockedName: '组长甲', unlockedAt: '2026-12-02 09:00:00', unlockReason: '漏报补录', empTotals: [], dailies: [] },
                ],
                canManageTask: true,
                canOperateTask: true,
              },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/base-operating/tasks/reconciliation')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                task: { id: '501', title: '转写计绩组', status: 1 },
                ym: '2026-12',
                settled: false,
                activeVersionNo: null,
                totalQty: '200',
                zeroQtyExempt: false,
                canProxyEdit: true,
                canEditSchedule: true,
                canEditAdjust: true,
                days: ['2026-12-06'],
                members: [
                  {
                    empId: '22',
                    empName: '员工乙',
                    deptName: '常州基地',
                    externalSupport: false,
                    supportWarning: '',
                    activeInTask: true,
                    attendanceGroupId: '3',
                    attendanceGroupName: '常州排班组',
                    attendanceType: 2,
                    attendanceLocked: false,
                    filledDays: 1,
                    totalQty: '200',
                    attendDays: null,
                    hasDiscrepancy: true,
                    cells: [
                      {
                        date: '2026-12-06',
                        qty: '200',
                        dailyLocked: false,
                        editCount: 0,
                        attStatus: null,
                        attStatusText: '未日结',
                        adjustValue: null,
                        adjustValueText: '',
                        shiftId: '',
                        shiftName: '',
                        attCalcMissing: true,
                        discrepancyType: 'QTY_ON_NON_ATTEND',
                        discrepancyText: '有产量但未出勤/未日结',
                        highlight: true,
                      },
                    ],
                  },
                ],
                monthVersions: [],
              },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/base-operating/tasks/member')) {
        const body = JSON.parse(String(init?.body ?? '{}'))
        expect(body.taskId).toBe(501)
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            taskId: 501,
            empId: 99,
            externalSupport: true,
            supportWarning: '非本基地人员不计入本基地绩效与薪酬',
          },
        }))
      }
      if (url.includes('/base-operating/tasks/save')) {
        return new Response(JSON.stringify({ code: 'OK', data: { id: 501 } }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { settleId: 1, taskId: 501, ym: '2026-12', versionNo: 1, status: 'ACTIVE' } }))
    })
    vi.stubGlobal('fetch', fetchMock)

    const tasks = await loadOperatingTasks({ baseId: '10' })
    expect(tasks).toHaveLength(1)
    expect(tasks[0]?.calcPerfText).toBe('计算绩效')

    const opts = await fetchOperatingTaskOptions({ baseId: '10' })
    expect(opts.pricingDetails[0]?.mountedToBase).toBe(true)
    expect(opts.employees[0]?.externalSupport).toBe(true)
    expect(opts.employees[0]?.supportWarning).toBe('非本基地人员不计入本基地绩效与薪酬')

    const detail = await fetchOperatingTaskDetail('501')
    expect(detail.settles[0]?.status).toBe('UNLOCKED')
    expect(detail.settles[0]?.unlockReason).toBe('漏报补录')

    const recon = await fetchOperatingTaskRecon('501', '2026-12')
    expect(recon.members[0]?.cells[0]?.highlight).toBe(true)
    expect(recon.members[0]?.cells[0]?.discrepancyType).toBe('QTY_ON_NON_ATTEND')

    const memberRes = await saveOperatingTaskMember('501', '99', 1, '2026-12-01')
    expect(memberRes.externalSupport).toBe(true)
    expect(memberRes.supportWarning).toBe('非本基地人员不计入本基地绩效与薪酬')

    const createdId = await saveOperatingTask({
      projectCode: 'PRJ-01',
      baseId: '10',
      pricingDetailId: '801',
      title: '测试任务',
      calcPerf: false,
      remark: '',
    })
    expect(createdId).toBe('501')

    await saveOperatingTaskDaily({ taskId: '501', empId: '22', reportDate: '2026-12-06', qty: 180 })
    await settleOperatingTask('501', '2026-12')
    await unlockOperatingTask('501', '2026-12', '核对修改')
    expect(fetchMock).toHaveBeenCalled()
    vi.unstubAllGlobals()
  })
})

describe('基地经营任务 Ticket 04 · 视图接线与红线检查', () => {
  it('基地经营主页面接入基地任务页签与面板', () => {
    const page = src('views/base-operating/index.vue')
    expect(page).toContain('BaseOperatingTaskPanel')
    expect(page).toContain("key: 'tasks'")
  })

  it('项目详情页基地任务页签支持基地经营任务入口', () => {
    const tab = src('views/project/BaseTasksTab.vue')
    expect(tab).toContain('BaseOperatingTaskPanel')
  })

  it('抽屉接入 useFormDirty 与 useResetOnOpen 且保留外部支援警示与直接纠偏入口', () => {
    const createDrawer = src('components/BaseOperatingTaskCreateDrawer.vue')
    const detailDrawer = src('components/BaseOperatingTaskDetailDrawer.vue')
    const reconTab = src('components/BaseOperatingTaskReconTab.vue')
    const sidePane = src('components/BaseOperatingTaskReconSidePane.vue')

    expect(createDrawer).toContain('useFormDirty')
    expect(createDrawer).toContain('useResetOnOpen')
    expect(detailDrawer).toContain('supportWarning')
    expect(reconTab).toContain('BaseOperatingTaskReconSidePane')
    expect(sidePane).toContain('setAttendanceDayShift')
    expect(sidePane).toContain('setAttendanceDayAdjust')
    expect(reconTab).toContain('unlockOperatingTask')
    expect(reconTab).toContain('settleOperatingTask')
  })
})
