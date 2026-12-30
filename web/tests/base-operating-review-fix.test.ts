// @vitest-environment jsdom
// 基地经营 Code Review 修复回归测试（覆盖 Findings 2 / 3 / 6 / 8）
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, ref } from 'vue'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating,approval,proj,system'))

import ApprovalDetailDrawer from '@/components/ApprovalDetailDrawer.vue'
import BaseExpensePanel from '@/components/BaseExpensePanel.vue'
import BaseOperatingAdjustmentDrawer from '@/components/BaseOperatingAdjustmentDrawer.vue'
import BaseOperatingLedgerPanel from '@/components/BaseOperatingLedgerPanel.vue'
import BaseOperatingLedgerTraceDrawer from '@/components/BaseOperatingLedgerTraceDrawer.vue'
import ProjDetailBaseMountModal from '@/components/ProjDetailBaseMountModal.vue'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { OPERATING_TASKS, closeOperatingTask, loadOperatingTasks, saveOperatingTask } from '@/data/baseOperatingTasks'
import type { Project } from '@/data/projects'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

const flush = async (ticks = 10): Promise<void> => {
  for (let i = 0; i < ticks; i++) {
    await nextTick()
    await Promise.resolve()
  }
}

beforeEach(() => {
  document.body.innerHTML = ''
})

afterEach(() => {
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
})

describe('Finding 2 · OaTable @act 与 Drawer #footer 绑定回归', () => {
  it('BaseExpensePanel @act="onRowAction" 触发行详情抽屉打开', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/base-operating/expense/categories')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: [], hiddenColumns: {} } }))
      }
      if (url.includes('/base-operating/expense/list')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              id: '901',
              code: 'BEX901',
              baseId: '10',
              baseName: '常州基地',
              categoryId: '1',
              categoryName: '房租',
              needPayment: true,
              modeText: '需付款',
              amount: '5000.00',
              occurredOn: '2026-12-01',
              attributionMonth: '2026-12',
              reason: '12月房租',
              attachments: [],
              approvalFormId: '21401',
              payerEntity: '镇江嘉创',
              payeeName: '园区物业',
              payeeBank: '招行',
              payeeAccount: '62140001',
              expectedPayDate: '2026-12-10',
              applicantName: '张三',
              approvedAt: '2026-12-02 10:00:00',
              operatorName: '',
              recordedAt: '',
              voided: false,
              voidReason: '',
              voidedByName: '',
              voidedAt: '',
              followUpStopped: false,
              followUpNote: '',
              followUpAt: '',
              netPaid: '3000.00',
              diffAmount: '-2000.00',
              paymentCount: 1,
              paymentStatus: '少付',
              inTodo: true,
            }],
            hiddenColumns: {},
            payableTotal: '5000.00',
            filingTotal: '0.00',
            netPaidTotal: '3000.00',
          },
        }))
      }
      if (url.includes('/base-operating/expense/detail')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              id: '901',
              code: 'BEX901',
              baseId: '10',
              baseName: '常州基地',
              categoryId: '1',
              categoryName: '房租',
              needPayment: true,
              modeText: '需付款',
              amount: '5000.00',
              occurredOn: '2026-12-01',
              attributionMonth: '2026-12',
              reason: '12月房租',
              attachments: [],
              approvalFormId: '21401',
              payerEntity: '镇江嘉创',
              payeeName: '园区物业',
              payeeBank: '招行',
              payeeAccount: '62140001',
              expectedPayDate: '2026-12-10',
              applicantName: '张三',
              approvedAt: '2026-12-02 10:00:00',
              operatorName: '',
              recordedAt: '',
              voided: false,
              voidReason: '',
              voidedByName: '',
              voidedAt: '',
              followUpStopped: false,
              followUpNote: '',
              followUpAt: '',
              netPaid: '3000.00',
              diffAmount: '-2000.00',
              paymentCount: 1,
              paymentStatus: '少付',
              inTodo: true,
              frozen: true,
              payments: [],
              logs: [],
            }],
            hiddenColumns: {},
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    })
    vi.stubGlobal('fetch', fetchMock)

    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({ render: () => h(BaseExpensePanel, { baseId: '10', baseName: '常州基地' }) })
    app.directive('oa-tip', () => {})
    app.use(createPinia())
    app.mount(el)
    await flush()

    const detailBtn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.getAttribute('aria-label') === '详情')
    expect(detailBtn).toBeTruthy()
    detailBtn!.click()
    await flush()

    expect(document.body.textContent).toContain('基地支出详情')
    expect(fetchMock.mock.calls.some(([u]) => String(u).includes('/base-operating/expense/detail?id=901'))).toBe(true)
    app.unmount()
  })

  it('BaseOperatingLedgerPanel @act 打开追溯抽屉，且 Adjustment / Trace 抽屉渲染 #footer 按钮', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/base-operating/expense/categories')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: [], hiddenColumns: {} } }))
      }
      if (url.includes('/base-operating/ledger')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              recordKey: 'ADJ-51',
              recordType: 'ADJUSTMENT',
              recordTypeText: '经营微调',
              sourceId: '51',
              baseId: '10',
              baseName: '常州基地',
              attributionMonth: '2026-12',
              categoryId: '1',
              categoryName: '社保费用',
              code: 'ADJ-51',
              title: '剔除挂靠人员社保',
              amount: '-1500.00',
              netPaid: null,
              diffAmount: null,
              status: 'ACTIVE',
              statusText: '已记录',
              headcount: null,
              grossTotal: null,
              taxTotal: null,
              sealVersion: null,
              payDate: '',
              projectCode: '',
              needPayment: null,
              voided: false,
              followUpStopped: null,
              operatorName: '核算甲',
              occurredAt: '2026-12-26 14:00:00',
              remark: '',
            }],
            hiddenColumns: {},
            summary: {
              internalSettlementTotal: '0.00',
              payrollSealedTotal: '0.00',
              payrollPaidBatchTotal: '0.00',
              payableApprovedTotal: '0.00',
              netPaidTotal: '0.00',
              filingTotal: '0.00',
              adjustmentTotal: '-1500.00',
              recordCount: 1,
            },
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    })
    vi.stubGlobal('fetch', fetchMock)

    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({ render: () => h(BaseOperatingLedgerPanel, { baseId: '10' }) })
    app.directive('oa-tip', () => {})
    app.use(createPinia())
    app.mount(el)
    await flush()

    const traceBtn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.getAttribute('aria-label') === '追溯')
    expect(traceBtn).toBeTruthy()
    traceBtn!.click()
    await flush()

    expect(document.body.textContent).toContain('来源追溯 · 经营微调')
    expect(document.body.textContent).toContain('剔除挂靠人员社保')
    expect(document.body.textContent).toContain('关闭')
    app.unmount()

    const adjEl = document.createElement('div')
    document.body.appendChild(adjEl)
    const adjApp = createApp({
      render: () => h(BaseOperatingAdjustmentDrawer, { open: true, defaultBaseId: '10' }),
    })
    adjApp.use(createPinia())
    adjApp.mount(adjEl)
    await flush()
    expect(adjEl.textContent).toContain('追加微调')
    expect(adjEl.textContent).toContain('取消')
    adjApp.unmount()

    const traceEl = document.createElement('div')
    document.body.appendChild(traceEl)
    const traceApp = createApp({
      render: () => h(BaseOperatingLedgerTraceDrawer, { open: true, record: null }),
    })
    traceApp.use(createPinia())
    traceApp.mount(traceEl)
    await flush()
    expect(traceEl.textContent).toContain('关闭')
    traceApp.unmount()

    expect(src('components/BaseExpensePanel.vue')).not.toContain('@action=')
    expect(src('components/BaseOperatingLedgerPanel.vue')).not.toContain('@action=')
    expect(src('components/BaseOperatingAdjustmentDrawer.vue')).not.toMatch(/#foot\b/)
    expect(src('components/BaseOperatingLedgerTraceDrawer.vue')).not.toMatch(/#foot\b/)
  })
})

describe('Finding 3 · 审批详情 2140 终审单加载并渲染付款进度', () => {
  it('ApprovalDetailDrawer 打开终审通过的 2140 单据时查询 approvalFormId 并展示付款进度与流水', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/approval/detail')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: {
              form: {
                id: '21401',
                formType: 2140,
                formTypeText: '基地支出申请表',
                status: 2,
                statusText: '已通过',
                applicantUserId: '77',
                applicantName: '普通申请人',
                reason: '12月房租',
                startDate: '',
                endDate: '',
                leaveType: null,
                startSlot: null,
                endSlot: null,
                startTime: '',
                endTime: '',
                undoReason: '',
                createdAt: '2026-12-01 09:00:00',
                ccUserIds: [],
                ext: '{}',
                durationHours: null,
                routeId: null,
                amount: 5000,
                attachments: [],
              },
              steps: [],
            },
          },
        }))
      }
      if (url.includes('/base-operating/expense/detail?approvalFormId=21401')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              id: '901',
              code: 'BEX901',
              baseId: '10',
              baseName: '常州基地',
              categoryId: '1',
              categoryName: '房租',
              needPayment: true,
              modeText: '需付款',
              amount: '5000.00',
              occurredOn: '2026-12-01',
              attributionMonth: '2026-12',
              reason: '12月房租',
              attachments: [],
              approvalFormId: '21401',
              payerEntity: '镇江嘉创',
              payeeName: '园区物业',
              payeeBank: '招行',
              payeeAccount: '62140001',
              expectedPayDate: '2026-12-10',
              applicantName: '普通申请人',
              approvedAt: '2026-12-02 10:00:00',
              operatorName: '',
              recordedAt: '',
              voided: false,
              voidReason: '',
              voidedByName: '',
              voidedAt: '',
              followUpStopped: false,
              followUpNote: '',
              followUpAt: '',
              netPaid: '3000.00',
              diffAmount: '-2000.00',
              paymentCount: 1,
              paymentStatus: '少付',
              inTodo: true,
              frozen: true,
              payments: [{
                id: '11',
                expenseId: '901',
                baseId: '10',
                paidOn: '2026-12-05',
                amount: '3000.00',
                payAccount: '工行-001',
                attachments: [],
                remark: '首笔付款',
                serialNo: 'SN-UNIQ-1',
                createdByName: '财务甲',
                createdAt: '2026-12-05 11:00:00',
              }],
              logs: [],
            }],
            hiddenColumns: {},
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    })
    vi.stubGlobal('fetch', fetchMock)

    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({
      render: () => h(ApprovalDetailDrawer, {
        open: true,
        formId: '21401',
        canReview: false,
        canUndo: false,
      }),
    })
    app.use(createPinia())
    app.mount(el)
    await flush(15)

    expect(fetchMock.mock.calls.some(([u]) => String(u).includes('/base-operating/expense/detail?approvalFormId=21401'))).toBe(true)
    expect(el.textContent).toContain('付款进度与收付流水')
    expect(el.textContent).toContain('少付')
    expect(el.textContent).toContain('5,000.00')
    expect(el.textContent).toContain('3,000.00')
    expect(el.textContent).toContain('-2,000.00')
    expect(el.textContent).toContain('SN-UNIQ-1')
    app.unmount()
  })
})

describe('Finding 6 & 8 · 金额字符串精度、useResetOnOpen / submitWithToast 与任务数据层自刷新', () => {
  it('ProjDetailBaseMountModal 发送精确十进制字符串而非 Number()，并使用 useResetOnOpen + submitWithToast', async () => {
    PRICING_CONFIG.operatingBases = [{ id: '101', code: 'BS-A', name: '镇江基地' }]
    let savedBody: Record<string, unknown> | null = null
    const project: Project = {
      id: 'PRJ-PREC-1',
      name: '精度测试项目',
      pm: '赵一凡',
      pms: ['赵一凡'],
      bizOwners: ['林川'],
      state: '执行中',
      customer: '1',
      started: '2026-12-01',
      deadline: '',
      accuracy: '',
      createdAt: '2026-12-01 10:00',
      tags: [],
      insiders: 0,
      stages: ['标'],
      pricing: [],
      parties: [],
      logs: [],
      pricingRows: [],
    }

    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      if (url.includes('/project/detail-bases-save')) {
        savedBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>
        return new Response(JSON.stringify({ code: 'OK', data: project }))
      }
      if (url.includes('/pricingConfig')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: {
              customerStages: [],
              operatingBases: [{ id: '101', code: 'BS-A', name: '镇江基地' }],
            },
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: {} } }))
    })
    vi.stubGlobal('fetch', fetchMock)

    const el = document.createElement('div')
    document.body.appendChild(el)
    const modalOpen = ref(false)
    const app = createApp({
      render: () => h(ProjDetailBaseMountModal, {
        open: modalOpen.value,
        project,
        detail: {
          key: 'D-1',
          comboId: 'D-1',
          customerStageId: '1',
          customerStageName: '标',
          customerType: '语音转写',
          customerUnit: '条',
          customerQueue: '',
          customerRemark: '',
          customerFirst: true,
          stage: '标',
          type: '语音转写',
          unit: '条',
          queue: '',
          remark: '',
          ar: null,
          est: 100,
          people: 1,
          ap: 5,
          done: 0,
          valsText: '',
          keyLocked: false,
          keyLockReasons: [],
          deleteLocked: false,
          deleteLockReasons: [],
          pricedBases: [],
          mountedBases: [],
          baseMounts: [],
        },
      }),
    })
    app.use(createPinia())
    app.mount(el)
    await flush()
    modalOpen.value = true
    await flush()

    const checkbox = document.body.querySelector<HTMLInputElement>('input[type="checkbox"]')!
    checkbox.checked = true
    checkbox.dispatchEvent(new Event('change'))
    await flush()

    const priceInput = document.body.querySelector<HTMLInputElement>('input.inp')!
    priceInput.value = '12.3456789123456789'
    priceInput.dispatchEvent(new Event('input'))
    await flush()

    const saveBtn = [...document.body.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('保存'))!
    saveBtn.click()
    await flush()

    expect(savedBody).not.toBeNull()
    expect((savedBody as unknown as { items: Array<{ ap: unknown }> }).items[0]?.ap).toBe('12.3456789123456789')
    expect(typeof (savedBody as unknown as { items: Array<{ ap: unknown }> }).items[0]?.ap).toBe('string')
    app.unmount()

    const modalSrc = src('components/ProjDetailBaseMountModal.vue')
    expect(modalSrc).toContain('useResetOnOpen')
    expect(modalSrc).toContain('submitWithToast')
    expect(modalSrc).not.toContain('Number(raw)')

    const applySrc = src('components/BaseExpenseApplyDrawer.vue')
    expect(applySrc).toContain('String(form.amount).trim()')
    expect(applySrc).not.toContain('Number(form.amount)')
  })

  it('baseOperatingTasks 写函数在已有查询上下文时自闭环刷新 OPERATING_TASKS', async () => {
    let listCalls = 0
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/base-operating/tasks/list')) {
        listCalls++
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              id: '501',
              projectCode: 'PRJ-01',
              projectName: '语音标注项目',
              baseId: '10',
              baseName: '常州基地',
              pricingDetailId: '801',
              title: listCalls === 1 ? '初始任务' : '更新后任务',
              status: listCalls >= 3 ? 2 : 1,
              statusText: listCalls >= 3 ? '已完成' : '进行中',
              dataType: '语音转写',
              unit: '条',
              stage: '标注',
              comboText: '语音转写/条/标注',
              estQty: '100',
              calcPerf: true,
              calcPerfText: '计算绩效',
              leaderEmpId: '21',
              leaderName: '组长甲',
              memberCount: 1,
              activeSettleMonths: 0,
              remark: '',
            }],
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { id: 501 } }))
    })
    vi.stubGlobal('fetch', fetchMock)

    await loadOperatingTasks({ baseId: '10' })
    expect(OPERATING_TASKS[0]?.title).toBe('初始任务')

    await saveOperatingTask({
      id: '501',
      projectCode: 'PRJ-01',
      baseId: '10',
      title: '更新后任务',
      calcPerf: true,
      remark: '',
    })
    expect(listCalls).toBe(2)
    expect(OPERATING_TASKS[0]?.title).toBe('更新后任务')

    await closeOperatingTask('501', 2)
    expect(listCalls).toBe(3)
    expect(OPERATING_TASKS[0]?.status).toBe(2)
  })

  it('考勤三面板接入 useResetOnOpen、移除 submitWithToast 空串、分类抽屉移除 syncSystemFromApi', () => {
    const sched = src('views/base-operating/BaseAttendanceSchedulePanel.vue')
    const planDrawer = src('views/base-operating/BaseAttendancePlanDrawer.vue')
    const matrix = src('views/base-operating/BaseAttendanceMatrixPanel.vue')
    const monthly = src('views/base-operating/BaseAttendanceMonthlyPanel.vue')
    const catDrawer = src('components/BaseExpenseCategoryDrawer.vue')
    expect(planDrawer).toContain('useResetOnOpen')
    expect(sched).not.toMatch(/submitWithToast\([^;]+,\s*''\)/)
    expect(sched.match(/loadBaseAttSchedules\(/g)?.length).toBe(2)
    expect(matrix).toContain('useResetOnOpen')
    expect(monthly).toContain('useResetOnOpen')
    expect(catDrawer).not.toContain('syncSystemFromApi')
  })
})
