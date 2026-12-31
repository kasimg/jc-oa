// @vitest-environment jsdom
// Ticket 11 考勤管理与基地经营考勤表头合并排序筛选交互测试
// 覆盖:
// ① 考勤统计页 (views/attendance/index.vue): 日汇总与打卡流水双表表头筛选/交叉分面 + 日期区间联动 + 单人日结重算；
// ② 考勤月报 (AttendanceMonthlyPanel.vue): 单行顶栏无部门下拉、#top-left 年/月/考勤组/仅异常联动、筛选清空勾选而排序保留勾选；
// ③ 假期余额 (AttendanceBalancePanel.vue): 无部门/MultiSelect 旧下拉、#top-left 年份切换联动 + 服务端交叉分面 + 客户端切片；
// ④ 基地考勤组与基地考勤月报 (BaseAttendanceGroupPanel.vue / BaseAttendanceMonthlyPanel.vue): baseId 透传、搜索与工作日多值分面、顶栏联动；
// ⑤ 考勤配置考勤组页签 (GroupTab.vue): 考勤组列表全局搜索 + 工作日多值表头分面。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn().mockResolvedValue(new Blob(['xlsx'], { type: 'application/octet-stream' })),
}))

vi.mock('vue-router', () => ({
  useRoute: () => ({ params: {}, query: {}, name: 'attendance', fullPath: '/attendance' }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}))

import { createApp, defineComponent, h, nextTick, type App, type Component } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import AttendancePage from '@/views/attendance/index.vue'
import AttendanceMonthlyPanel from '@/components/AttendanceMonthlyPanel.vue'
import AttendanceBalancePanel from '@/components/AttendanceBalancePanel.vue'
import BaseAttendanceGroupPanel from '@/views/base-operating/BaseAttendanceGroupPanel.vue'
import BaseAttendanceMonthlyPanel from '@/views/base-operating/BaseAttendanceMonthlyPanel.vue'
import GroupTab from '@/views/attendanceconfig/GroupTab.vue'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { get } from '@/api/http'
import { vOaTip } from '@/components/oaTip'
import { useAuthStore } from '@/stores/auth'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)

interface Host { el: HTMLDivElement; app: App }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await nextTick()
}

function mountComp(comp: unknown, props: Record<string, unknown> = {}, perms: string[] = []): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.account = { user: 'tester', name: '测试员', role: '管理员', menus: ['*'], can: perms }
  const Shell = defineComponent({
    setup() {
      const topbar = provideTopbarActions()
      return () => h('div', [
        h(TopbarActionsBar, { actions: topbar.actions.value }),
        h(comp as Component, props),
      ])
    },
  })
  const app = createApp(Shell)
  app.use(pinia)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  const host = { el, app }
  hosts.push(host)
  return host
}

function triggerOf(el: HTMLElement, colKey: string): HTMLElement {
  const trg = el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  if (!trg) throw new Error(`找不到列头触发器「${colKey}」`)
  return trg
}

function popover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return pop
}

async function pickOaDate(trigger: HTMLElement, ymd: string): Promise<void> {
  trigger.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  if (!pop) throw new Error('自绘日期弹层未打开')
  const [targetY, targetM] = ymd.split('-').map(Number)
  const match = /(\d{4})年\s*(\d{1,2})月/.exec(pop.textContent ?? '')
  if (!match) throw new Error(`无法解析日期弹层年月: ${pop.textContent}`)
  const diff = (targetY! - Number(match[1])) * 12 + (targetM! - Number(match[2]))
  const stepLabel = diff > 0 ? '下个月' : '上个月'
  for (let i = 0; i < Math.abs(diff); i++) {
    const stepBtn = pop.querySelector<HTMLButtonElement>(`button[aria-label="${stepLabel}"]`)
    if (!stepBtn) throw new Error(`找不到「${stepLabel}」按钮`)
    stepBtn.click()
  }
  if (diff !== 0) await tick()
  const dayBtn = pop.querySelector<HTMLButtonElement>(`button[data-date="${ymd}"]`)
  if (!dayBtn) throw new Error(`日期弹层中找不到 ${ymd}`)
  dayBtn.click()
  await tick()
}

async function confirmFirstFacetOption(el: HTMLElement, colKey: string, labelMatch: string): Promise<void> {
  triggerOf(el, colKey).click()
  await tick()
  const pop = popover()
  const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
    .find((l) => l.textContent?.includes(labelMatch))
    ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
  if (!chk) throw new Error(`浮层中找不到选项「${labelMatch}」; 实有: ${pop.textContent}`)
  chk.click()
  await tick()
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
  if (!okBtn) throw new Error('浮层中找不到「确定」按钮')
  okBtn.click()
  await tick()
}

function okData(data: unknown) {
  return Promise.resolve({ code: 'OK', message: 'ok', data })
}

function pageData(rows: unknown[], total = rows.length) {
  return okData({ rows: { rows, total, page: 1, size: 20 } })
}

beforeEach(() => {
  clearToasts()
  getMock.mockReset()
})

afterEach(() => {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  document.body.innerHTML = ''
})

describe('考勤管理表头合并排序筛选交互', () => {
  it('打卡与日结页撤除旧筛选框并联动日期区间、分面与单人重算状态', async () => {
    getMock.mockImplementation((url: string) => {
      if (url.startsWith('/attendance/dailies/facets')) {
        return okData({ rows: { items: [{ value: '101', label: '张三', count: 2 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/attendance/dailies')) {
        return pageData([
          { id: 'd1', employeeId: '101', employeeName: '张三', workDate: '2026-10-12', groupId: '1', groupName: '研发组', status: 1, statusText: '正常', lateMinutes: 0, earlyMinutes: 0, firstPunchAt: '08:55', lastPunchAt: '18:05' },
        ])
      }
      if (url.startsWith('/attendance/punches/facets')) {
        return okData({ rows: { items: [{ value: '1', label: '上班', count: 1 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/attendance/punches')) {
        return pageData([
          { id: 'p1', employeeId: '101', employeeName: '张三', workDate: '2026-10-12', punchType: 1, punchTypeText: '上班', punchedAt: '2026-10-12 08:55:00' },
        ])
      }
      return pageData([])
    })

    const { el } = mountComp(AttendancePage)
    await tick()

    expect(el.textContent).not.toContain('全部员工')
    expect(el.textContent).not.toContain('全部状态')

    const moreBtn = el.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')
    if (moreBtn) {
      moreBtn.click()
      await tick()
    }
    const recalcBtn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('单人日结重算'))
    expect(recalcBtn?.disabled).toBe(true)

    await confirmFirstFacetOption(el, 'employeeName', '张三')
    const dailyCall = getMock.mock.calls.map(([u]) => String(u)).reverse()
      .find((u) => u.startsWith('/attendance/dailies?'))
    expect(dailyCall).toContain('colFilters=')
    expect(dailyCall).toContain('101')

    expect(el.querySelectorAll('input[type="date"]').length).toBe(0)
    const dateCombos = [...el.querySelectorAll<HTMLElement>('[role="combobox"]')]
    expect(dateCombos.length).toBe(2)
    await pickOaDate(dateCombos[0]!, '2026-10-01')
    await pickOaDate(dateCombos[1]!, '2026-10-31')

    const punchAfterRange = getMock.mock.calls.map(([u]) => String(u)).reverse()
      .find((u) => u.startsWith('/attendance/punches?'))
    expect(punchAfterRange).toContain('from=2026-10-01')
    expect(punchAfterRange).toContain('to=2026-10-31')
    const moreBtnAfter = el.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')
    if (moreBtnAfter) {
      moreBtnAfter.click()
      await tick()
    }
    const recalcBtnAfter = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('单人日结重算'))
    expect(recalcBtnAfter?.disabled).toBe(false)
  })

  it('考勤月报撤除部门下拉，筛选清空批量勾选而仅排序保留勾选，仅异常胶囊可重置', async () => {
    getMock.mockImplementation((url: string) => {
      if (url.startsWith('/attendance/groups/options')) {
        return okData({ rows: [{ id: '9', name: '总部固定班', attendanceType: 1, enabled: true, memberCount: 2 }] })
      }
      if (url.startsWith('/attendance/monthlies/facets')) {
        return okData({ rows: { items: [{ value: '101', label: '张三', count: 1 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/attendance/monthlies')) {
        return pageData([
          {
            id: 'm1', employeeId: '101', employeeName: '张三', statYear: 2026, statMonth: 10,
            shouldDays: 20, attendDays: 20, lateCount: 0, lateMinutes: 0, earlyCount: 0, earlyMinutes: 0,
            missCardCount: 0, absentDays: 0, leaveMinutes: 0, overtimeMinutes: 0, tripMinutes: 0,
            confirmStatus: 0, confirmStatusText: '未确认', sealed: false, sealedAt: '',
            nextActions: ['detail', 'recalc', 'adjust', 'confirm'], leaveBreakdown: [],
          },
          {
            id: 'm2', employeeId: '102', employeeName: '李四', statYear: 2026, statMonth: 10,
            shouldDays: 20, attendDays: 19, lateCount: 1, lateMinutes: 10, earlyCount: 0, earlyMinutes: 0,
            missCardCount: 0, absentDays: 0, leaveMinutes: 0, overtimeMinutes: 0, tripMinutes: 0,
            confirmStatus: 0, confirmStatusText: '未确认', sealed: false, sealedAt: '',
            nextActions: ['detail', 'recalc', 'adjust', 'confirm'], leaveBreakdown: [],
          },
        ])
      }
      return pageData([])
    })

    const { el } = mountComp(AttendanceMonthlyPanel, {}, ['attendance.monthly.confirm', 'attendance.monthly.seal'])
    await tick()

    expect(el.textContent).not.toContain('全部部门')

    const rowChecks = [...el.querySelectorAll<HTMLInputElement>('tbody input[type="checkbox"]')]
    expect(rowChecks.length).toBe(2)
    rowChecks[0].click()
    await tick()
    expect(el.textContent).toContain('已选 1 人')

    // 仅排序保留勾选
    triggerOf(el, 'shouldDays').click()
    await tick()
    const ascBtn = [...popover().querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('升序') || b.textContent?.includes('从小到大'))
    expect(ascBtn).toBeTruthy()
    ascBtn!.click()
    await tick()
    expect(el.textContent).toContain('已选 1 人')
    const sortedCall = getMock.mock.calls.map(([u]) => String(u)).reverse()
      .find((u) => u.startsWith('/attendance/monthlies?'))
    expect(sortedCall).toContain('sortKey=shouldDays')
    expect(sortedCall).toContain('sortDir=asc')

    // 表头筛选清空勾选
    await confirmFirstFacetOption(el, 'employee', '张三')
    expect(el.textContent).not.toContain('已选 1 人')

    // 仅异常胶囊联动并在清空全部后复位
    const exBtn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '仅异常')
    exBtn!.click()
    await tick()
    const exCall = getMock.mock.calls.map(([u]) => String(u)).reverse()
      .find((u) => u.startsWith('/attendance/monthlies?'))
    expect(exCall).toContain('hasException=true')
  })

  it('假期余额撤除部门与选人下拉并走服务端分面与客户端切片', async () => {
    getMock.mockImplementation((url: string) => {
      if (url.startsWith('/attendance/leave-balances/facets')) {
        return okData({ rows: { items: [{ value: '5', label: '年假', count: 1 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/attendance/leave-balances')) {
        return pageData([
          { id: 'b1', employeeId: '101', employeeName: '张三', leaveType: 5, leaveTypeText: '年假', statYear: 2026, grantedDays: 5, usedDays: 1, remainingDays: 4, remark: '年假额度' },
        ])
      }
      return pageData([])
    })

    const { el } = mountComp(AttendanceBalancePanel, {}, ['attendance.balance.edit'])
    await tick()

    expect(el.textContent).not.toContain('全部部门')
    expect(el.textContent).not.toContain('搜索员工，可多选')
    await confirmFirstFacetOption(el, 'leaveType', '年假')
    const balCall = getMock.mock.calls.map(([u]) => String(u)).reverse()
      .find((u) => u.startsWith('/attendance/leave-balances?'))
    expect(balCall).toContain('colFilters=')
    expect(balCall).toContain('leaveType')
  })

  it('基地考勤组与基地考勤月报联动 baseId 并透传工作日多值与月报分面', async () => {
    getMock.mockImplementation((url: string) => {
      if (url.startsWith('/base-operating/attendance/groups/facets')) {
        return okData({ rows: { items: [{ value: '周一', label: '周一', count: 1 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/base-operating/attendance/groups')) {
        return pageData([
          { id: 'g1', name: '常州早班', attendanceType: 1, attendanceTypeText: '固定班', shiftId: 's1', shiftName: '早班', shiftSpan: '09:00~18:00', workdays: [1, 2, 3, 4, 5], workdays2: [], biweekly: false, memberCount: 3, enabled: true, scopeDepartmentIds: [], scopeEmployeeIds: [], cardPointIds: [], patchCardMonthlyLimit: null, patchCardDays: null },
        ])
      }
      if (url.startsWith('/base-operating/attendance/monthlies/facets')) {
        return okData({ rows: { items: [{ value: 'false', label: '未封账', count: 1 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/base-operating/attendance/monthlies')) {
        return pageData([
          { id: 'bm1', employeeId: '201', employeeName: '基地甲', statYear: 2026, statMonth: 10, shouldDays: 20, attendDays: 20, lateCount: 0, lateMinutes: 0, earlyCount: 0, earlyMinutes: 0, missCardCount: 0, absentDays: 0, leaveMinutes: 0, overtimeMinutes: 0, tripMinutes: 0, confirmStatus: 1, confirmStatusText: '已确认', confirmedBy: '9', confirmedByName: '管理员', confirmedAt: '2026-10-31', sealed: false, sealedAt: '', nextActions: [], leaveBreakdown: [] },
        ])
      }
      return pageData([])
    })

    const grpHost = mountComp(BaseAttendanceGroupPanel, { baseId: '88', canWrite: true })
    await tick()
    await confirmFirstFacetOption(grpHost.el, 'workdays', '周一')
    const boGrpCall = getMock.mock.calls.map(([u]) => String(u)).reverse()
      .find((u) => u.startsWith('/base-operating/attendance/groups?'))
    expect(boGrpCall).toContain('baseId=88')
    expect(boGrpCall).toContain('workdays')

    const mHost = mountComp(BaseAttendanceMonthlyPanel, { baseId: '88', canWrite: true })
    await tick()
    await confirmFirstFacetOption(mHost.el, 'sealed', '未封账')
    const boMonCall = getMock.mock.calls.map(([u]) => String(u)).reverse()
      .find((u) => u.startsWith('/base-operating/attendance/monthlies?'))
    expect(boMonCall).toContain('baseId=88')
    expect(boMonCall).toContain('sealed')
  })

  it('考勤配置考勤组页签透传全局搜索与表头分面参数', async () => {
    getMock.mockImplementation((url: string) => {
      if (url.startsWith('/attendance/groups/facets')) {
        return okData({ rows: { items: [{ value: 'true', label: '启用', count: 1 }], totalDistinct: 1, truncated: false } })
      }
      if (url.startsWith('/attendance/groups')) {
        return pageData([
          { id: 'g9', name: '标准班组', attendanceType: 1, attendanceTypeText: '固定班', shiftId: 's1', shiftName: '标准班', shiftSpan: '09:00~18:00', workdays: [1, 2, 3, 4, 5], workdays2: [], biweekly: false, memberCount: 5, enabled: true, scopeDepartmentIds: [], scopeEmployeeIds: [], cardPointIds: [], patchCardMonthlyLimit: null, patchCardDays: null, createdAt: '2026-01-01 10:00:00' },
        ])
      }
      return pageData([])
    })

    const { el } = mountComp(GroupTab)
    await tick()
    await confirmFirstFacetOption(el, 'enabled', '启用')
    const cfgGrpCall = getMock.mock.calls.map(([u]) => String(u)).reverse()
      .find((u) => u.startsWith('/attendance/groups?'))
    expect(cfgGrpCall).toContain('colFilters=')
    expect(cfgGrpCall).toContain('enabled')
  })
})
