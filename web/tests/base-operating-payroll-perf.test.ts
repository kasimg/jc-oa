// @vitest-environment jsdom
// 基地薪酬·项目绩效规则、依据变更提示、可点击核对抽屉与红标警示前端回归测试 (V465 ticket 08)
import { describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating'))
vi.mock('vue-router', () => ({
  useRoute: () => ({ name: 'base-operating', path: '/base-operating', fullPath: '/base-operating', params: {}, query: {} }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  onBeforeRouteLeave: vi.fn(),
}))

import {
  BASE_PAYROLL_GROUP_OPTS,
  BASE_PAYROLL_MONTHLY_GRID,
} from '@/data/baseOperatingPayroll'
import {
  BASE_PAYROLL_PERF_RULES,
  BASE_PAYROLL_PERF_RULE_LOGS,
  BASE_PAYROLL_PERF_SNAPSHOT,
  deleteBasePayrollPerfRule,
  exportBasePayrollPerfReconcile,
  loadBasePayrollPerfRuleLogs,
  loadBasePayrollPerfRules,
  loadBasePayrollPerfSnapshot,
  saveBasePayrollPerfRule,
} from '@/data/baseOperatingPayrollPerf'
import BasePayrollMonthlyPanel from '@/views/base-operating/BasePayrollMonthlyPanel.vue'
import BasePayrollPerfRulePanel from '@/views/base-operating/BasePayrollPerfRulePanel.vue'
import BasePayrollTab from '@/views/base-operating/BasePayrollTab.vue'

describe('基地项目绩效 · 数据层 fail-closed 与接口契约', () => {
  it('空 baseId 调用绩效规则与快照接口立即抛错且不发请求', async () => {
    const spy = vi.fn()
    vi.stubGlobal('fetch', spy)
    await expect(loadBasePayrollPerfRules('')).rejects.toThrow('请先选择基地')
    await expect(saveBasePayrollPerfRule('', {
      pricingDetailId: '1', cycleType: 'DAILY', floorQty: 100, basePerf: 0, overUnitPrice: 0.5,
    })).rejects.toThrow('请先选择基地')
    await expect(deleteBasePayrollPerfRule('', '1')).rejects.toThrow('请先选择基地')
    await expect(loadBasePayrollPerfRuleLogs('')).rejects.toThrow('请先选择基地')
    await expect(loadBasePayrollPerfSnapshot('', '20', 2026, 4)).rejects.toThrow('请先选择基地')
    await expect(exportBasePayrollPerfReconcile('', '20', 2026, 4)).rejects.toThrow('请先选择基地')
    expect(spy).not.toHaveBeenCalled()
  })

  it('读写绩效规则（含 b=0）、变更日志与算薪核对快照解包正常', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      expect(url).toContain('/base-operating/payroll/')
      expect(url).toContain('baseId=10')
      if (url.includes('/perf-rules')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              id: '101',
              pricingDetailId: '501',
              projectId: '1',
              projectCode: 'PRJ-01',
              projectName: '智能标注',
              stage: '标注',
              dataType: '语音转写',
              unit: '条',
              configured: true,
              cycleType: 'DAILY',
              cycleTypeText: '按日',
              floorQty: 100,
              basePerf: 0,
              overUnitPrice: 0.5,
              version: 1,
              updatedByName: '管理员',
              updatedAt: '2026-12-01 10:00:00',
            }],
          },
        }))
      }
      if (url.includes('/perf-rule/save')) {
        return new Response(JSON.stringify({ code: 'OK', data: { id: '101', version: 1 } }))
      }
      if (url.includes('/perf-rule-logs')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [{
              id: '9001',
              ruleId: '101',
              pricingDetailId: '501',
              projectCode: 'PRJ-01',
              projectName: '智能标注',
              dataType: '语音转写',
              unit: '条',
              action: 'CREATE',
              actionText: '新建规则',
              versionAfter: 1,
              afterCycleType: 'DAILY',
              afterFloorQty: 100,
              afterBasePerf: 0,
              afterOverUnitPrice: 0.5,
              reason: '首配',
              operatorName: '管理员',
              createdAt: '2026-12-01 10:00:00',
            }],
          },
        }))
      }
      if (url.includes('/perf-snapshot')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: {
              snapshotExists: true,
              status: 'CALCULATED',
              statusText: '已算薪（未封账）',
              sealVersion: 0,
              calculatedAt: '2026-12-05 12:00:00',
              basisChanged: true,
              basisChangeReasons: ['任务「语音标注」量结版本已更新（v1 → v2）'],
              tasks: [],
              employees: [{
                monthlyId: '301',
                employeeId: '101',
                empNo: 'E001',
                employeeName: '张三',
                attStats: {
                  attendDays: 21, shouldDays: 22, lateCount: 0, earlyCount: 0,
                  missCardCount: 0, absentDays: 0, leaveDays: 1, confirmStatus: 1,
                },
                perfAmount: 45,
                grossAmount: 5045,
                taxAmount: 0,
                netAmount: 5045,
                status: 2,
                hasWarning: true,
                zeroReasons: [{
                  code: 'MISSING_RULE',
                  pricingDetailId: '502',
                  detailLabel: '视频标注',
                  message: '明细「智能标注 · 视频标注」未配置绩效规则，暂按 0 计',
                }],
                details: [],
              }],
            },
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: {} }))
    })
    vi.stubGlobal('fetch', fetchMock)

    await saveBasePayrollPerfRule('10', {
      pricingDetailId: '501', cycleType: 'DAILY', floorQty: 100, basePerf: 0, overUnitPrice: 0.5, reason: '首配',
    })
    expect(BASE_PAYROLL_PERF_RULES).toHaveLength(1)
    expect(BASE_PAYROLL_PERF_RULES[0]?.basePerf).toBe(0)

    await loadBasePayrollPerfRuleLogs('10', '501')
    expect(BASE_PAYROLL_PERF_RULE_LOGS[0]?.actionText).toBe('新建规则')

    await loadBasePayrollPerfSnapshot('10', '20', 2026, 12)
    expect(BASE_PAYROLL_PERF_SNAPSHOT.basisChanged).toBe(true)
    expect(BASE_PAYROLL_PERF_SNAPSHOT.employees[0]?.hasWarning).toBe(true)
  })
})

describe('基地项目绩效 · 界面渲染与交互契约', () => {
  it('BasePayrollTab 包含「绩效规则」页签并可切到规则面板', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))))
    const pinia = createPinia()
    setActivePinia(pinia)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({ render: () => h(BasePayrollTab, { baseId: '10' }) })
    app.use(pinia)
    app.mount(host)
    await nextTick()
    expect(host.textContent).toContain('绩效规则')
    const perfTabBtn = Array.from(host.querySelectorAll('button')).find((b) => b.textContent?.includes('绩效规则'))
    expect(perfTabBtn).toBeTruthy()
    perfTabBtn?.click()
    await nextTick()
    await new Promise((r) => setTimeout(r, 20))
    expect(host.textContent).toContain('变更日志')
    app.unmount()
    host.remove()
  })

  it('BasePayrollPerfRulePanel 展示未配置提醒与已配置规则参数', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({
      code: 'OK',
      data: {
        rows: [
          {
            id: '101', pricingDetailId: '501', projectId: '1', projectCode: 'PRJ-01', projectName: '智能标注',
            stage: '标注', dataType: '语音转写', unit: '条', configured: true,
            cycleType: 'DAILY', cycleTypeText: '按日', floorQty: 100, basePerf: 20, overUnitPrice: 0.5,
            version: 2, updatedByName: '管理员', updatedAt: '2026-12-01 10:00:00',
          },
          {
            id: '', pricingDetailId: '502', projectId: '1', projectCode: 'PRJ-01', projectName: '智能标注',
            stage: '质检', dataType: '视频标注', unit: '帧', configured: false,
          },
        ],
      },
    }))))

    const pinia = createPinia()
    setActivePinia(pinia)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({ render: () => h(BasePayrollPerfRulePanel, { baseId: '10' }) })
    app.use(pinia)
    app.mount(host)
    await nextTick()
    await new Promise((r) => setTimeout(r, 20))
    expect(host.textContent).toContain('1 条已挂载明细未配规则')
    expect(host.textContent).toContain('语音转写')
    expect(host.textContent).toContain('未配置规则')
    app.unmount()
    host.remove()
  })

  it('BasePayrollMonthlyPanel 展示依据变更横幅（重算/直封）、红标异常并可打开核对抽屉', async () => {
    BASE_PAYROLL_GROUP_OPTS.splice(0, BASE_PAYROLL_GROUP_OPTS.length, { id: '20', name: '常州早班组', enabled: true })
    BASE_PAYROLL_MONTHLY_GRID.splice(0, BASE_PAYROLL_MONTHLY_GRID.length, {
      monthlyId: '301',
      employeeId: '101',
      employeeName: '张三',
      status: 2,
      statusText: '已计算',
      grossAmount: 5045,
      taxAmount: 0,
      netAmount: 5045,
      columns: [
        { itemId: '1', itemName: '基本工资', valueKind: 10, valueKindText: '定薪档案', amount: 5000, editable: false, basis: '', warning: '' },
        { itemId: '2', itemName: '基地项目绩效', valueKind: 17, valueKindText: '基地项目绩效', amount: 45, editable: false, basis: '已结150', warning: '缺规则' },
      ],
    })
    vi.stubGlobal('fetch', vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/groups/options')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: [{ id: '20', name: '常州早班组', enabled: true }] } }))
      }
      if (url.includes('/monthly-grid')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: BASE_PAYROLL_MONTHLY_GRID } }))
      }
      if (url.includes('/perf-snapshot')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: {
              snapshotExists: true,
              status: 'CALCULATED',
              statusText: '已算薪（未封账）',
              sealVersion: 0,
              calculatedAt: '2026-12-05 12:00:00',
              basisChanged: true,
              basisChangeReasons: ['任务「语音标注」量结版本已更新（v1 → v2）'],
              tasks: [{
                taskId: '701', title: '语音标注', projectId: '1', projectCode: 'PRJ-01', projectName: '智能标注',
                pricingDetailId: '501', stage: '标注', dataType: '语音转写', unit: '条',
                settleId: '801', versionNo: 1, settleStatus: 'ACTIVE', settledAt: '2026-12-05 11:00:00',
                settledName: '组长', totalQty: 150, hasPositiveDailyQty: true, positiveDailyQtySum: 150,
              }],
              employees: [{
                monthlyId: '301',
                employeeId: '101',
                empNo: 'E001',
                employeeName: '张三',
                attStats: {
                  attendDays: 21, shouldDays: 22, lateCount: 1, earlyCount: 0,
                  missCardCount: 0, absentDays: 0, leaveDays: 0, confirmStatus: 1,
                },
                perfAmount: 45,
                grossAmount: 5045,
                taxAmount: 0,
                netAmount: 5045,
                status: 2,
                hasWarning: true,
                zeroReasons: [{
                  code: 'TASK_UNSETTLED',
                  pricingDetailId: '501',
                  detailLabel: '智能标注 · 语音转写',
                  taskId: '702',
                  taskTitle: '未量结任务',
                  unsettledQty: 40,
                  message: '任务「未量结任务」有产量(40)未量结，该部分暂按 0 计',
                }],
                details: [{
                  pricingDetailId: '501',
                  projectId: '1',
                  projectCode: 'PRJ-01',
                  projectName: '智能标注',
                  stage: '标注',
                  dataType: '语音转写',
                  unit: '条',
                  ruleId: '101',
                  ruleVersion: 1,
                  cycleType: 'DAILY',
                  floorQty: 100,
                  basePerf: 20,
                  overUnitPrice: 0.5,
                  settledMonthlyQty: 150,
                  unsettledMonthlyQty: 40,
                  perfAmount: 45,
                  zeroReasons: [],
                  dailyRows: [{
                    reportDate: '2026-12-05',
                    mergedQty: 150,
                    dailyPerf: 45,
                    taskItems: [{ taskId: '701', taskTitle: '语音标注', settleId: '801', versionNo: 1, qty: 150 }],
                  }],
                  unsettledTasks: [{ taskId: '702', taskTitle: '未量结任务', settleStatus: 'UNSETTLED', qty: 40 }],
                }],
              }],
            },
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [] } }))
    }))

    const pinia = createPinia()
    setActivePinia(pinia)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({ render: () => h(BasePayrollMonthlyPanel, { baseId: '10' }) })
    app.use(pinia)
    app.mount(host)
    await nextTick()
    await new Promise((r) => setTimeout(r, 30))

    expect(host.textContent).toContain('计算依据已变更，建议重算')
    expect(host.textContent).toContain('立即重算')
    expect(host.textContent).toContain('直接按原结果封账')
    expect(host.textContent).toContain('导出绩效核对表')
    expect(host.textContent).toContain('异常')

    // 点击「基地项目绩效」单元格打开核对抽屉
    const perfBtn = Array.from(host.querySelectorAll('button')).find((b) => b.textContent?.includes('45.00'))
    expect(perfBtn).toBeTruthy()
    perfBtn?.click()
    await nextTick()
    expect(document.body.textContent).toContain('考勤月报统计')
    expect(document.body.textContent).toContain('2026-12-05')
    expect(document.body.textContent).toContain('未量结任务')

    app.unmount()
    host.remove()
  })
})
