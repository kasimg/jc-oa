// @vitest-environment jsdom
// Ticket 09 表头合并排序筛选与交叉分面联动行为测试:
// ① 需求管理 (views/demand/index.vue): 单行极简顶栏 + 10 列触发器 + /demand/facets & /demand 联动 +
//    日期双分签互斥 + 跨列 0 冲突琥珀胶囊与一键清空 + 切子签重置；
// ② 工作汇报提交列表 (WorkReportList) 与 日报结算 (ReportSettlePanel): 多值汇报人拆分与数值列排序筛选；
// ③ 组织架构岗位列表 (OrgPositionPanel / OrgDeptPositionPanel): 服务端 /org/positions/facets 联动与直属部门隔离；
// ④ 职务 (OrgJobPositionPanel)、员工标签 (orglabels/index.vue) 与工作地点 (WorkplaceListPane): 表头筛选可用。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn(),
}))

const routerMock = vi.hoisted(() => ({ push: vi.fn(), replace: vi.fn() }))
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: {}, query: {}, name: 'demand', fullPath: '/demand' }),
  useRouter: () => routerMock,
}))

import { createApp, defineComponent, h, nextTick, type App } from 'vue'
import { createPinia } from 'pinia'
import DemandPage from '@/views/demand/index.vue'
import WorkReportList from '@/components/WorkReportList.vue'
import ReportSettlePanel from '@/components/ReportSettlePanel.vue'
import OrgPositionPanel from '@/components/OrgPositionPanel.vue'
import OrgDeptPositionPanel from '@/components/OrgDeptPositionPanel.vue'
import OrgJobPositionPanel from '@/components/OrgJobPositionPanel.vue'
import OrgLabelsPage from '@/views/orglabels/index.vue'
import WorkplaceListPane from '@/views/orgworkplace/WorkplaceListPane.vue'
import { vOaTip } from '@/components/oaTip'
import { get } from '@/api/http'
import { DEMAND_ROWS, DEMAND_TOTAL } from '@/data/demand'
import { MY_REPORTS, RECEIVED_REPORTS } from '@/data/report'
import { ORG_EMPLOYEE_LABELS, ORG_JOB_POSITIONS, ORG_POSITIONS, ORG_WORK_PLACES } from '@/data/org'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string; message: string; data: T } => ({ code: 'OK', message: 'ok', data })

interface Host { el: HTMLDivElement; app: App }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountComp(comp: unknown, props: Record<string, unknown> = {}, points: string[] = []): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  const Root = defineComponent({
    setup() {
      const auth = useAuthStore()
      if (points.length) {
        auth.account = { user: 'admin', name: '管理员', role: '管理员', base: 'admin', can: points }
      }
      return () => h(comp as never, props)
    },
  })
  const app = createApp(Root)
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

async function checkAndConfirm(el: HTMLElement, colKey: string, labelText: string): Promise<void> {
  triggerOf(el, colKey).click()
  await tick()
  const pop = popover()
  const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
    .find((l) => l.textContent?.includes(labelText))
    ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
  if (!chk) throw new Error(`找不到候选项「${labelText}」; 实有: ${pop.textContent}`)
  chk.click()
  await tick()
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => b.textContent?.trim() === '确定')
  okBtn!.click()
  await tick()
}

const DEMAND_FIXTURES = [
  {
    id: '1', code: 'XQ-20260301-001', title: '接口性能优化', description: '慢查询',
    category: '系统优化', priority: 1, priorityText: '高', dueDate: '2026-03-15',
    submitterUserId: '10', submitterName: '张三', handlerUserId: '20', handlerName: '李四',
    status: 2, statusText: '待验收', submittedAt: '2026-03-01 10:00:00',
    acceptedAt: '', finishedAt: '', verifiedAt: '', closedAt: '',
    workload: null, workloadText: '', proxy: false, overdueVerify: true,
  },
  {
    id: '2', code: 'XQ-20260302-001', title: '导出列名调整', description: '补充列',
    category: '数据导出', priority: 3, priorityText: '低', dueDate: '',
    submitterUserId: '10', submitterName: '张三', handlerUserId: '21', handlerName: '王五',
    status: 1, statusText: '处理中', submittedAt: '2026-03-02 10:00:00',
    acceptedAt: '', finishedAt: '', verifiedAt: '', closedAt: '',
    workload: null, workloadText: '', proxy: false, overdueVerify: false,
  },
]

const POS_FIXTURES = [
  {
    id: '11', name: '后端架构师', jobTitleNumber: 'POS-01', alias: '架构',
    jobTitleGroupId: '101', jobTitleGroupFullname: '技术类 / 研发',
    departmentId: '10', departmentName: '技术部',
    isManagement: true, isKeyRole: true, isDeveloper: true,
    status: 1, defaultJobLevelId: '', jobLevelTopId: '', jobLevelFloorId: '',
    postRoleName: '研发主管', currentEmpCount: 3,
  },
  {
    id: '12', name: '市场专员', jobTitleNumber: 'POS-02', alias: '',
    jobTitleGroupId: '', jobTitleGroupFullname: '未分类',
    departmentId: '20', departmentName: '市场部',
    isManagement: false, isKeyRole: false, isDeveloper: false,
    status: 2, defaultJobLevelId: '', jobLevelTopId: '', jobLevelFloorId: '',
    postRoleName: '', currentEmpCount: 0,
  },
]

beforeEach(() => {
  vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined)
  getMock.mockReset()
  DEMAND_ROWS.splice(0)
  DEMAND_TOTAL.total = 0
  DEMAND_TOTAL.hiddenColumns = []
  MY_REPORTS.splice(0)
  RECEIVED_REPORTS.splice(0)
  ORG_POSITIONS.rows = []
  ORG_POSITIONS.total = 0
  ORG_POSITIONS.hiddenColumns = []
  ORG_JOB_POSITIONS.splice(0)
  ORG_EMPLOYEE_LABELS.splice(0)
  ORG_WORK_PLACES.splice(0)
})

afterEach(() => {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  document.body.innerHTML = ''
})

describe('Ticket 09 · 需求管理表头合并排序筛选与分面联动', () => {
  it('单行极简顶栏 + 10 列联动 + 冲突 (0) 琥珀胶囊与清空全部 + 切子签重置', async () => {
    getMock.mockImplementation((async (rawUrl: unknown) => {
      const url = String(rawUrl)
      if (url.startsWith('/demand/facets?')) {
        const qs = new URLSearchParams(url.split('?')[1] ?? '')
        const col = qs.get('facetCol') ?? ''
        if (col === 'category') {
          return ok({
            rows: {
              items: [
                { value: '系统优化', label: '系统优化', count: 1 },
                { value: '数据导出', label: '数据导出', count: 1 },
              ],
              totalDistinct: 2,
              truncated: false,
            },
          })
        }
        return ok({ rows: { items: [], totalDistinct: 0, truncated: false } })
      }
      if (url.startsWith('/demand?')) {
        const qs = new URLSearchParams(url.split('?')[1] ?? '')
        const cf = JSON.parse(qs.get('colFilters') ?? '{}') as Record<string, { values?: string[]; dateMode?: string }>
        const kw = (qs.get('keyword') ?? '').trim()
        let list = [...DEMAND_FIXTURES]
        if (kw) list = list.filter((r) => r.title.includes(kw))
        if (cf.category?.values?.length) list = list.filter((r) => cf.category!.values!.includes(r.category))
        return ok({ rows: { total: list.length, page: 1, size: 20, rows: list }, hiddenColumns: {} })
      }
      return ok({ rows: [] })
    }) as typeof get)

    const host = mountComp(DemandPage, {}, ['demand.use', 'demand.manage'])
    await tick()

    expect(host.el.querySelectorAll('.oas')).toHaveLength(0)
    for (const k of ['code', 'title', 'category', 'priority', 'status', 'submitter', 'handler', 'dueDate', 'overdue', 'submittedAt']) {
      expect(triggerOf(host.el, k).dataset.filterState).toBe('idle')
    }
    expect(host.el.querySelector('[data-col-key="acts"]')).toBeNull()

    // 点开 category 懒加载分面并勾选「系统优化」
    await checkAndConfirm(host.el, 'category', '系统优化')
    expect(host.el.textContent).toContain('分类：系统优化')
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.textContent).toContain('接口性能优化')

    // 全局搜制造 0 命中冲突 -> 保留胶囊并标 (0) + 空态「清空全部筛选」一键恢复
    const searchInp = host.el.querySelector<HTMLInputElement>('.card input[type="search"]')!
    searchInp.value = '不存在'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    searchInp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await tick()
    expect(host.el.textContent).toContain('分类：系统优化 (0)')
    expect(host.el.textContent).toContain('清空全部筛选')

    ;[...host.el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '清空全部筛选')!.click()
    await tick()
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(2)

    // 日期列双分签互斥 (按月勾选提交)
    triggerOf(host.el, 'dueDate').click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('按月勾选'))!.click()
    await tick()
    const minInp = popover().querySelector<HTMLInputElement>('input[type="date"]')
    expect(minInp).toBeNull()
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await tick()

    // 切子签「指派给我的」同表列表视角保留有效列筛选（仅复位页码）
    await checkAndConfirm(host.el, 'category', '数据导出')
    expect(host.el.textContent).toContain('分类：数据导出')
    ;[...host.el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '指派给我的')!.click()
    await tick()
    expect(host.el.textContent).toContain('分类：数据导出')
  })
})

describe('Ticket 09 · 工作汇报提交列表与日报结算表头筛选', () => {
  it('WorkReportList: 多值汇报人拆单值进候选并跨列筛选', async () => {
    RECEIVED_REPORTS.push(
      {
        id: '1', periodDate: '2026-03-10', reporterName: '甲', today: '完成接口',
        plan: '', others: '', receivers: [{ id: '1', name: '主管张' }, { id: '2', name: '总监李' }],
        attachments: [{ id: 'a', name: 'a.pdf', size: 10, type: '', path: '/a', at: '', by: '' }],
        updatedAt: '2026-03-10 18:00:00', departmentName: '研发部',
      },
      {
        id: '2', periodDate: '2026-03-11', reporterName: '乙', today: '写单测',
        plan: '', others: '', receivers: [{ id: '2', name: '总监李' }],
        attachments: [], updatedAt: '2026-03-11 18:00:00', departmentName: '市场部',
      },
    )
    const host = mountComp(WorkReportList, { mode: 'received' })
    await tick()

    triggerOf(host.el, 'receivers').click()
    await tick()
    const pop = popover()
    expect(pop.textContent).toContain('主管张')
    expect(pop.textContent).toContain('总监李')
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('主管张'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    chk!.click()
    await tick()
    ;[...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.textContent).toContain('完成接口')
  })

  it('ReportSettlePanel: 表头数值排序与姓名筛选生效', async () => {
    const settleView = {
      year: 2026, month: 3, startMonth: '2026-01', currentMonth: false, confirmed: false,
      statusText: '待确认',
      rows: [
        {
          rowId: 'r1', employeeId: '1', employeeName: '张三', shouldDays: 20, onTimeDays: 18,
          lateCount: 2, missCount: 0, adjLate: 0, adjMiss: 0, settleLateCount: 2, settleMissCount: 0,
          lateAmount: '40', missAmount: '0', totalAmount: '40', pendingCount: 0, unscheduledCount: 0,
          lateDates: [], missDates: [], adjusts: [],
        },
        {
          rowId: 'r2', employeeId: '2', employeeName: '李四', shouldDays: 20, onTimeDays: 15,
          lateCount: 1, missCount: 2, adjLate: 0, adjMiss: 0, settleLateCount: 1, settleMissCount: 2,
          lateAmount: '10', missAmount: '70', totalAmount: '80', pendingCount: 0, unscheduledCount: 0,
          lateDates: [], missDates: [], adjusts: [],
        },
      ],
    }
    getMock.mockImplementation((async (rawUrl: unknown) => {
      if (String(rawUrl) === '/attendance/groups/options') {
        return ok({
          rows: [{
            id: 'g1', name: '总部考勤组', attendanceType: 1, enabled: true, memberCount: 2,
          }],
        })
      }
      return ok({ rows: [settleView] })
    }) as never)

    const host = mountComp(ReportSettlePanel, {}, ['report.settle.view'])
    await tick()

    triggerOf(host.el, 'totalAmount').click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('从大到小'))!.click()
    await tick()
    const firstRowText = host.el.querySelector('tbody tr')?.textContent ?? ''
    expect(firstRowText).toContain('李四')

    await checkAndConfirm(host.el, 'employeeName', '张三')
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.textContent).toContain('张三')
  })
})

describe('Ticket 09 · 组织架构岗位与配置列表表头筛选', () => {
  it('OrgPositionPanel & OrgDeptPositionPanel: 服务端分面联动与部门范围传参', async () => {
    getMock.mockImplementation((async (rawUrl: unknown) => {
      const url = String(rawUrl)
      if (url === '/org/departments' || url === '/org/job-categories' || url === '/org/job-levels'
        || url === '/org/job-channels' || url === '/org/job-groups' || url === '/org/job-positions') {
        return ok({ rows: [] })
      }
      if (url.startsWith('/org/positions/facets?')) {
        const qs = new URLSearchParams(url.split('?')[1] ?? '')
        if (qs.get('facetCol') === 'marks') {
          return ok({
            rows: {
              items: [
                { value: '管理岗', label: '管理岗', count: 1 },
                { value: '关键岗', label: '关键岗', count: 1 },
              ],
              totalDistinct: 2,
              truncated: false,
            },
          })
        }
        return ok({ rows: { items: [], totalDistinct: 0, truncated: false } })
      }
      if (url.startsWith('/org/positions?')) {
        const qs = new URLSearchParams(url.split('?')[1] ?? '')
        const deptId = qs.get('departmentId') ?? ''
        const rows = deptId ? POS_FIXTURES.filter((r) => r.departmentId === deptId) : POS_FIXTURES
        return ok({ rows: { total: rows.length, page: 1, size: 20, rows }, hiddenColumns: {} })
      }
      return ok({ rows: [] })
    }) as typeof get)

    const host = mountComp(OrgPositionPanel, {}, ['org.position.role'])
    await tick()
    expect(host.el.querySelectorAll('.oas')).toHaveLength(0)
    await checkAndConfirm(host.el, 'marks', '关键岗')
    const posCalls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/org/positions?'))
    expect(posCalls[posCalls.length - 1]).toContain('colFilters=')

    const deptHost = mountComp(OrgDeptPositionPanel, { departmentId: '10' })
    await tick()
    expect(deptHost.el.querySelectorAll('.oas')).toHaveLength(0)
    expect(deptHost.el.textContent).toContain('后端架构师')
    expect(deptHost.el.textContent).not.toContain('市场专员')
    triggerOf(deptHost.el, 'jobTitleGroupFullname').click()
    await tick()
    const facetCalls = getMock.mock.calls.map((c) => String(c[0]))
      .filter((u) => u.startsWith('/org/positions/facets?'))
    expect(facetCalls.some((u) => u.includes('departmentId=10') && u.includes('facetCol=jobTitleGroupFullname'))).toBe(true)
  })

  it('OrgJobPositionPanel / OrgLabels / WorkplaceListPane 启用 header-filter', async () => {
    getMock.mockResolvedValue(ok({ rows: [] }) as never)
    ORG_JOB_POSITIONS.push({
      id: '1', name: '高级工程师', serialNo: 'JP-1', description: '核心研发',
      competence: '架构设计', empCount: 5, sort: 1, sortText: '001', addById: '1', addDt: 1700000000000,
    })
    ORG_EMPLOYEE_LABELS.push({
      id: '1', labelName: '核心骨干', employeeNumber: 4, disabled: false, sort: 1, addDt: 1700000000000,
    })
    ORG_WORK_PLACES.push({
      id: '1', name: '常州总部', provinceId: '320000', provinceName: '江苏',
      cityId: '320400', cityName: '常州', address: '新北区', sort: 1,
    })

    const jp = mountComp(OrgJobPositionPanel)
    const lb = mountComp(OrgLabelsPage)
    const wp = mountComp(WorkplaceListPane)
    await tick()

    expect(triggerOf(jp.el, 'name').dataset.filterState).toBe('idle')
    expect(triggerOf(lb.el, 'labelName').dataset.filterState).toBe('idle')
    expect(triggerOf(wp.el, 'provinceName').dataset.filterState).toBe('idle')
  })
})
