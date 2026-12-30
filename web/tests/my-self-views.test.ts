// @vitest-environment jsdom
// 员工自助三面板 mount 测试 (2026-11-05 员工门户并入刀): 我发起的 (复用审批 mine 台账 + 轨迹抽屉)、
// 考勤 (总览/月报拒因/余额/排班空态)、工资条 (发放段 + 计薪段空态)。
// 2026-11-15 员工中心刀1: 三面板改挂员工中心页签 (/mine?tab=…), 独立路由壳退役 —— 本测直挂面板组件
// (面板契约不变), 发起入口已上提到员工中心壳, 面板不再有「发起申请」钮。
// createApp 直挂页壳 (workreport-view.test.ts 同款 jsdom 模式, 仓内无 @vue/test-utils)。
// 列表控件统一刀2批2 (2026-11-10): 三面板列表迁 OaTable 统一壳, 行级 data-test 随收敛退役,
// 行断言改按 tbody 行文本 / 按钮词面锚 (断言语义不变: 行出数 / 钮在且可点)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: {}, name: 'mine', fullPath: '/mine' }),
}))

import { createApp, h } from 'vue'
import type { App } from 'vue'
import MyAttendance from '@/components/MyAttendancePanel.vue'
import MyPayslip from '@/components/MyPayslipPanel.vue'
import MyRequests from '@/components/MyRequestsPanel.vue'
import MyTodo from '@/components/MyTodoPanel.vue'
import { get } from '@/api/http'
import { APPROVAL_MINE } from '@/data/approval'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)

const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })
const fail = (code: string, message: string): { code: string, message: string, data: null } =>
  ({ code, message, data: null })

interface Host { el: HTMLDivElement, app: App }

function mountOf(view: unknown): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp({ render: () => h(view as never) })
  app.mount(el)
  return { el, app }
}

function teardown({ el, app }: Host): void {
  app.unmount()
  el.remove()
}

const OVERVIEW = {
  rows: {
    employeeId: '301', employeeName: '李考', groupId: '1', groupName: '总部考勤组',
    workStartTime: '09:00', workEndTime: '18:00', workdayToday: true,
    workDate: '2026-11-05', onPunchAt: '', offPunchAt: '',
  },
}

const MINE_ROW = {
  id: '701', formType: 9, formTypeText: '请假', status: 1, statusText: '审批中',
  applicantUserId: '601', applicantName: '李考', reason: '家中有事',
  startDate: '2026-11-06', endDate: '2026-11-07', createdAt: '2026-11-05 09:00',
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue(ok({ rows: [] }) as never)
  APPROVAL_MINE.rows.splice(0)
  APPROVAL_MINE.total = 0
})

describe('我发起的 (员工中心 › 审批 › 我发起的)', () => {
  it('进页拉 mine 前 50 单, 行出类型/状态徽章/起止, 有轨迹入口; 发起入口已上提到员工中心壳', async () => {
    getMock.mockResolvedValue(ok({ rows: { total: 1, page: 1, size: 50, rows: [MINE_ROW] } }) as never)
    const host = mountOf(MyRequests)
    await flushPromises()
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain('/approval/mine?page=1&size=50')
    const row = host.el.querySelector('tbody tr')
    expect(row).toBeTruthy()
    expect(row?.textContent).toContain('请假')
    expect(row?.textContent).toContain('审批中')
    expect([...host.el.querySelectorAll('tbody button')].some((b) => b.textContent?.trim() === '详情轨迹')).toBeTruthy()
    // 面板内发起入口随员工中心壳的统一「发起审批」钮退役 (本件事项由 mine 页签壳提供)
    expect(host.el.querySelector('[data-test="open-apply"]')).toBeNull()
    teardown(host)
  })

  it('点详情轨迹拉 detail 开抽屉', async () => {
    getMock
      .mockResolvedValueOnce(ok({ rows: { total: 1, page: 1, size: 50, rows: [MINE_ROW] } }) as never)
      .mockResolvedValueOnce(ok({ form: { ...MINE_ROW }, steps: [] }) as never)
    const host = mountOf(MyRequests)
    await flushPromises()
    getMock.mockClear()
    ;[...host.el.querySelectorAll<HTMLButtonElement>('tbody button')]
      .find((b) => b.textContent?.trim() === '详情轨迹')!.click()
    await flushPromises()
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain('/approval/detail?id=701')
    teardown(host)
  })
})

describe('考勤 (员工中心 › 考勤)', () => {
  it('总览出今日考勤信息, 打卡入口已撤 (网页打卡关停), 月报无汇总显拒因, 余额出行, 排班空态', async () => {
    getMock.mockImplementation(((url: string) => {
      const u = String(url)
      if (u === '/attendance/self') return Promise.resolve(ok(OVERVIEW) as never)
      if (u.startsWith('/attendance/dailies')) {
        return Promise.resolve(ok({ rows: { total: 0, page: 1, size: 31, rows: [] } }) as never)
      }
      if (u.includes('/attendance/self/monthly')) return Promise.resolve(fail('ATT-1037', '本月尚无考勤汇总，请先联系管理端重算') as never)
      if (u.startsWith('/attendance/self/leave-balance')) {
        return Promise.resolve(ok({ rows: { rows: [
          { id: '901', leaveType: 5, leaveTypeText: '年假', statYear: 2026, grantedDays: 5, usedDays: 3, remainingDays: 2, remainingMinutes: null, remark: '' },
        ] } }) as never)
      }
      if (u.startsWith('/attendance/schedule-leaves')) return Promise.resolve(ok({ rows: { rows: [] } }) as never)
      if (u.startsWith('/attendance/schedules')) return Promise.resolve(ok({ rows: { rows: [] } }) as never)
      return Promise.resolve(ok({ rows: [] }) as never)
    }) as typeof get)
    const host = mountOf(MyAttendance)
    await flushPromises()
    expect(host.el.textContent).toContain('李考')
    // 网页打卡关停 (2026-11-14): 打卡入口已撤, 今日打卡状态/排班网格/明细/余额仍在
    expect(host.el.querySelector('[data-test="punch-on"]')).toBeNull()
    expect(host.el.querySelector('[data-test="punch-off"]')).toBeNull()
    expect(host.el.textContent).toContain('今日未打')
    expect(host.el.querySelector('[data-test="sched-week"]')).toBeTruthy()
    expect(host.el.querySelector('[data-test="month-err"]')?.textContent).toContain('本月尚无考勤汇总')
    expect([...host.el.querySelectorAll('tbody tr')].some((tr) => tr.textContent?.includes('年假'))).toBe(true)
    expect(host.el.querySelector('[data-test="balance-remaining"]')?.textContent).toContain('2 天')
    expect(host.el.querySelector('[data-test="sched-empty"]')).toBeTruthy()
    teardown(host)
  })
})

describe('工资条 (员工中心 › 工资条)', () => {
  it('发放段空态 + 计薪段空态双提示', async () => {
    getMock.mockImplementation(((url: string) => {
      const u = String(url)
      if (u.startsWith('/payroll/self/slips')) return Promise.resolve(ok({ rows: [] }) as never)
      if (u.startsWith('/payroll/self/monthly')) return Promise.resolve(ok({ rows: [] }) as never)
      return Promise.resolve(ok({ rows: [] }) as never)
    }) as typeof get)
    const host = mountOf(MyPayslip)
    await flushPromises()
    expect(host.el.querySelector('[data-test="sent-section"]')).toBeTruthy()
    expect(host.el.textContent).toContain('还没有发给我的工资条')
    expect(host.el.textContent).toContain('尚无已确认的工资单')
    teardown(host)
  })

  it('发放行出确认钮 + 提异议开 Drawer', async () => {
    getMock.mockImplementation(((url: string) => {
      const u = String(url)
      if (u.startsWith('/payroll/self/slips')) {
        return Promise.resolve(ok({ rows: [
          {
            id: '801', statYear: 2026, statMonth: 10, grossAmount: 9000, taxAmount: 200, netAmount: 8800,
            items: [{ itemId: '1', itemName: '基本工资', amount: 9000 }],
            confirmStatus: 0, confirmStatusText: '未确认', feedbackText: '',
          },
        ] }) as never)
      }
      if (u.startsWith('/payroll/self/monthly')) return Promise.resolve(ok({ rows: [] }) as never)
      return Promise.resolve(ok({ rows: [] }) as never)
    }) as typeof get)
    const host = mountOf(MyPayslip)
    await flushPromises()
    expect(host.el.querySelector('tbody tr')?.textContent).toContain('2026 年 10 月')
    expect([...host.el.querySelectorAll<HTMLButtonElement>('tbody button')].some((b) => b.getAttribute('aria-label') === '确认无误')).toBe(true)
    ;[...host.el.querySelectorAll<HTMLButtonElement>('tbody button')]
      .filter((b) => b.getAttribute('aria-label') === '更多操作')
      .forEach((b) => b.click())
    await flushPromises()
    ;[...document.body.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')]
      .filter((b) => b.textContent?.trim() === '提交异议')
      .forEach((b) => b.click())
    await flushPromises()
    expect(host.el.textContent).toContain('对这条工资条提交异议')
    expect(host.el.querySelector('[data-test="dispute-text"]')).toBeTruthy()
    teardown(host)
  })
})

describe('待我审批 (员工中心 › 审批 › 待我审批)', () => {
  const TODO_ROW = {
    id: '901', formType: 9, formTypeText: '请假', status: 1, statusText: '审批中',
    applicantUserId: '602', applicantName: '王婷', reason: '家中有事',
    startDate: '2026-11-06', endDate: '2026-11-07', createdAt: '2026-11-05 09:00',
  }

  it('进页拉 todo 前 50 单, 行出类型/发起人/事由, 有审批处理入口; 空态出事实陈述', async () => {
    getMock.mockResolvedValue(ok({ rows: { total: 1, page: 1, size: 50, rows: [TODO_ROW] } }) as never)
    const host = mountOf(MyTodo)
    await flushPromises()
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain('/approval/todo?page=1&size=50')
    const row = host.el.querySelector('tbody tr')
    expect(row).toBeTruthy()
    expect(row?.textContent).toContain('请假')
    expect(row?.textContent).toContain('王婷')
    expect(host.el.querySelector('[data-test="open-review"]')).toBeTruthy()
    teardown(host)

    getMock.mockResolvedValue(ok({ rows: { total: 0, page: 1, size: 50, rows: [] } }) as never)
    const empty = mountOf(MyTodo)
    await flushPromises()
    expect(empty.el.textContent).toContain('没有等你做的事')
    teardown(empty)
  })

  it('点审批处理拉 detail 开批单抽屉 (can-review 形态: 出同意/驳回动作区)', async () => {
    getMock
      .mockResolvedValueOnce(ok({ rows: { total: 1, page: 1, size: 50, rows: [TODO_ROW] } }) as never)
      .mockResolvedValue(ok({
        form: { ...TODO_ROW, ccUserIds: [] },
        steps: [{ seq: 1, nodeKind: 1, nodeKindText: '审批', signModeText: '依次', approverUserId: '702',
          approverName: '郭阳', action: null, actionText: '', comment: '', actedAt: '' }],
      }) as never)
    const host = mountOf(MyTodo)
    await flushPromises()
    const btn = host.el.querySelector<HTMLButtonElement>('[data-test="open-review"]')
    btn?.click()
    await flushPromises()
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain('/approval/detail?id=901')
    expect(host.el.textContent).toContain('同意')
    expect(host.el.textContent).toContain('驳回')
    teardown(host)
  })
})
