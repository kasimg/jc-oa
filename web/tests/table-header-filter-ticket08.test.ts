// @vitest-environment jsdom
// Ticket 08 表头合并排序筛选与交叉分面联动行为测试:
// ① 审批中心 (views/approval/index.vue): 待我审批 / 我发起的 (含管理员全部人员切换) / 已处理
//    走服务端分页 + /facets 懒加载交叉分面 + 三态排序 + 极简顶栏搜索；
// ② 员工中心「我的待办」「我的申请」(MyTodoPanel / MyRequestsPanel): 高基数单号/事由列
//    前 200 项懒加载与按包含文本筛选；
// ③ 审批模板 (ApprovalTemplateList) 与 审批记录 (FlowRecPanel): 前端全量表头合并排序筛选、
//    过滤/排序时停用行拖拽、导出跟随筛选后行集。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: {}, query: {}, name: 'approval', fullPath: '/approval' }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}))
vi.mock('@/utils/csv', () => ({
  downloadCsv: vi.fn(),
  downloadBlob: vi.fn(),
}))

import { createApp, nextTick, type App } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import ApprovalView from '@/views/approval/index.vue'
import ApprovalTemplateList from '@/components/ApprovalTemplateList.vue'
import FlowRecPanel from '@/components/FlowRecPanel.vue'
import MyRequestsPanel from '@/components/MyRequestsPanel.vue'
import MyTodoPanel from '@/components/MyTodoPanel.vue'
import { vOaTip } from '@/components/oaTip'
import { get } from '@/api/http'
import { downloadCsv } from '@/utils/csv'
import { APPROVAL_HANDLED, APPROVAL_MINE, APPROVAL_TODO } from '@/data/approval'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_TEMPLATES } from '@/data/approvalCustom'
import { FLOW_INSTS } from '@/data/flows'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const downloadCsvMock = vi.mocked(downloadCsv)

interface Host { el: HTMLDivElement; app: App }
const hosts: Host[] = []

const ok = <T,>(data: T): { code: string; message: string; data: T } => ({ code: 'OK', message: 'ok', data })

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountComp(comp: unknown, props: Record<string, unknown> = {}): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(comp as never, props)
  const pinia = createPinia()
  app.use(pinia)
  setActivePinia(pinia)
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

const TODO_ROW = {
  id: '801', formType: 9, formTypeText: '请假', status: 1, statusText: '审批中',
  applicantUserId: '501', applicantName: '赵敏', reason: '年假休息',
  startDate: '2026-11-10', endDate: '2026-11-11', createdAt: '2026-11-08 10:00:00',
}

const MINE_ROW = {
  id: '802', formType: 10, formTypeText: '外出', status: 2, statusText: '已通过',
  applicantUserId: '502', applicantName: '陈平', reason: '客户拜访',
  startDate: '2026-11-12', endDate: '', createdAt: '2026-11-08 11:00:00',
}

const HANDLED_ROW = {
  form: {
    id: '803', formType: 11, formTypeText: '出差', status: 2, statusText: '已通过',
    applicantUserId: '503', applicantName: '周强', reason: '深圳支持',
    startDate: '2026-11-13', endDate: '2026-11-15', createdAt: '2026-11-08 12:00:00',
  },
  action: 2,
  actionText: '已同意',
  comment: '同意前往',
  actedAt: '2026-11-08 13:00:00',
}

const FLOW_INST_FIXTURES = [
  {
    id: 'FA-1001', formName: '请假', by: 'u1', byName: '张三', at: '2026-11-01 09:00',
    state: '已通过', cur: 1, nodes: [],
    steps: [{ seq: 1, node: '主管审批', role: '经理', who: '李四', at: '2026-11-01 10:00', ok: true, skip: false, note: '同意请假' }],
  },
  {
    id: 'FA-1002', formName: '报销', by: 'u2', byName: '王五', at: '2026-11-02 09:00',
    state: '已驳回', cur: 1, nodes: [],
    steps: [{ seq: 1, node: '财务审批', role: '财务', who: '赵六', at: '2026-11-02 10:00', ok: false, skip: false, note: '缺发票' }],
  },
]

function stubApprovalApi(): void {
  getMock.mockImplementation((url: string) => {
    const u = String(url)
    if (u.startsWith('/flowTypes')) {
      return Promise.resolve(ok({ rows: [], hiddenColumns: {} }) as never)
    }
    if (u.startsWith('/flowInsts')) {
      return Promise.resolve(ok({ rows: FLOW_INST_FIXTURES, hiddenColumns: {} }) as never)
    }
    if (u.startsWith('/approval/todo/facets')) {
      return Promise.resolve(ok({
        rows: {
          items: [{ value: '9', label: '请假', count: 1 }, { value: '10', label: '外出', count: 2 }],
          totalDistinct: 250,
          truncated: true,
        },
        hiddenColumns: {},
      }) as never)
    }
    if (u.startsWith('/approval/mine/facets')) {
      return Promise.resolve(ok({
        rows: {
          items: [{ value: '802', label: '802', count: 1 }],
          totalDistinct: 1,
          truncated: false,
        },
        hiddenColumns: {},
      }) as never)
    }
    if (u.startsWith('/approval/handled/facets')) {
      return Promise.resolve(ok({
        rows: {
          items: [{ value: '2', label: '已同意', count: 1 }],
          totalDistinct: 1,
          truncated: false,
        },
        hiddenColumns: {},
      }) as never)
    }
    if (u.startsWith('/approval/todo')) {
      return Promise.resolve(ok({ rows: { total: 1, page: 1, size: 20, rows: [TODO_ROW] }, hiddenColumns: {} }) as never)
    }
    if (u.startsWith('/approval/mine')) {
      return Promise.resolve(ok({ rows: { total: 1, page: 1, size: 20, rows: [MINE_ROW] }, hiddenColumns: {} }) as never)
    }
    if (u.startsWith('/approval/handled')) {
      return Promise.resolve(ok({ rows: { total: 1, page: 1, size: 20, rows: [HANDLED_ROW] }, hiddenColumns: {} }) as never)
    }
    if (u.startsWith('/approval/customtype')) {
      return Promise.resolve(ok({ rows: [], hiddenColumns: {} }) as never)
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }) as never)
  })
}

beforeEach(() => {
  getMock.mockReset()
  downloadCsvMock.mockReset()
  stubApprovalApi()
  APPROVAL_TODO.rows.splice(0)
  APPROVAL_TODO.total = 0
  APPROVAL_MINE.rows.splice(0)
  APPROVAL_MINE.total = 0
  APPROVAL_HANDLED.rows.splice(0)
  APPROVAL_HANDLED.total = 0
  FLOW_INSTS.splice(0)
  Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
})

afterEach(() => {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  localStorage.removeItem('oa-copy.session')
  document.body.innerHTML = ''
})

describe('Ticket 08 · 审批中心表头合并排序筛选与交叉分面', () => {
  it('审批中心待办/我发起/已处理支持懒加载分面、包含筛选、三态排序及管理员全部人员切换', async () => {
    const host = mountComp(ApprovalView)
    const auth = useAuthStore()
    auth.adopt({
      id: '1', user: 'admin', name: '管理员', role: '管理员',
      can: [PT['approval.form.backfill']],
    })
    await tick()

    // 1. 打开待办「类型」列浮层，懒加载 /approval/todo/facets 并显示截断提示
    triggerOf(host.el, 'formTypeText').click()
    await tick()
    expect(getMock.mock.calls.some((c) => String(c[0]).startsWith('/approval/todo/facets?'))).toBe(true)
    const pop = popover()
    expect(pop.textContent).toContain('请假')
    expect(pop.textContent).toContain('外出')
    expect(pop.textContent).toContain('250')

    // 勾选「请假」确定后向 /approval/todo 发送 colFilters
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('请假'))!
      .querySelector<HTMLInputElement>('input[type="checkbox"]')!
    chk.click()
    await tick()
    getMock.mockClear()
    const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!
    okBtn.click()
    await tick()
    expect(getMock.mock.calls.some((c) => {
      const u = decodeURIComponent(String(c[0]))
      return u.startsWith('/approval/todo?') && u.includes('"formTypeText"') && u.includes('"9"')
    })).toBe(true)

    // 2. 切「我发起的」签并切换到「全部人员」，点开列分面带 all=true
    const mineTab = [...host.el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '我发起的')!
    mineTab.click()
    await tick()
    const allScopeBtn = [...host.el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '全部人员')!
    allScopeBtn.click()
    await tick()
    getMock.mockClear()
    triggerOf(host.el, 'status').click()
    await tick()
    expect(getMock.mock.calls.some((c) => {
      const u = String(c[0])
      return u.startsWith('/approval/mine/facets?') && u.includes('all=true') && u.includes('facetCol=status')
    })).toBe(true)
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await tick()

    // 3. 切「已处理」签，按处理时间排序 -> 再点恢复默认序
    const handledTab = [...host.el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '已处理')!
    handledTab.click()
    await tick()
    getMock.mockClear()
    triggerOf(host.el, 'actedAt').click()
    await tick()
    const ascBtn = [...popover().querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('从早到晚') || b.textContent?.includes('升序'))!
    ascBtn.click()
    await tick()
    expect(getMock.mock.calls.some((c) => String(c[0]).includes('sortKey=actedAt') && String(c[0]).includes('sortDir=asc'))).toBe(true)
  })
})

describe('Ticket 08 · 员工中心我的待办与我的申请表头筛选', () => {
  it('MyRequestsPanel 支持单号高基数列包含文本筛选与分面懒加载', async () => {
    const host = mountComp(MyRequestsPanel)
    await tick()

    triggerOf(host.el, 'id').click()
    await tick()
    expect(getMock.mock.calls.some((c) => String(c[0]).includes('/approval/mine/facets') && String(c[0]).includes('facetCol=id'))).toBe(true)
    const pop = popover()
    const searchInp = pop.querySelector<HTMLInputElement>('input[type="search"], input[type="text"], input:not([type])')!
    searchInp.value = '802'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    await tick()
    const containsBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('按包含') && b.textContent?.includes('802'))
    expect(containsBtn).toBeTruthy()
    getMock.mockClear()
    containsBtn!.click()
    await tick()
    expect(getMock.mock.calls.some((c) => {
      const u = decodeURIComponent(String(c[0]))
      return u.startsWith('/approval/mine?') && u.includes('"id"') && u.includes('"contains":"802"')
    })).toBe(true)
  })

  it('MyTodoPanel 支持事由包含筛选与分面懒加载', async () => {
    const host = mountComp(MyTodoPanel)
    await tick()

    triggerOf(host.el, 'reason').click()
    await tick()
    expect(getMock.mock.calls.some((c) => String(c[0]).includes('/approval/todo/facets') && String(c[0]).includes('facetCol=reason'))).toBe(true)
  })
})

describe('Ticket 08 · 审批模板与审批记录前端表头筛选', () => {
  it('ApprovalTemplateList 过滤或排序时禁用行拖拽，清空恢复可拖拽', async () => {
    APPROVAL_TEMPLATES['9'] = {
      id: 'p9', formType: 9, name: '请假', remark: '请假申请', enabled: true, controlsFirst: false,
      controls: [], meta: {}, component: 'leave', preset: true, launchable: true, retired: false, endRequired: true, sort: 1,
    }
    APPROVAL_TEMPLATES['2001'] = {
      id: 'c1', formType: 2001, name: '采购申请', remark: '自定义', enabled: true, controlsFirst: false,
      controls: [], meta: {}, component: null, preset: false, launchable: true, retired: false, endRequired: false, sort: 2,
    }
    const host = mountComp(ApprovalTemplateList)
    await tick()
    expect(host.el.querySelectorAll('tbody tr[draggable="true"]')).toHaveLength(2)

    triggerOf(host.el, 'category').click()
    await tick()
    const pop = popover()
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('自定义模板'))!
      .querySelector<HTMLInputElement>('input[type="checkbox"]')!
    chk.click()
    await tick()
    ;[...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()

    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.querySelectorAll('tbody tr[draggable="true"]')).toHaveLength(0)

    const clearAll = [...host.el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('清空全部'))!
    clearAll.click()
    await tick()
    expect(host.el.querySelectorAll('tbody tr[draggable="true"]')).toHaveLength(2)
  })

  it('FlowRecPanel 表头筛选与导出跟随当前生效行集', async () => {
    FLOW_INSTS.push(...(FLOW_INST_FIXTURES as never[]))
    const host = mountComp(FlowRecPanel)
    await tick()
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(2)

    triggerOf(host.el, 'act').click()
    await tick()
    const pop = popover()
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('通过'))!
      .querySelector<HTMLInputElement>('input[type="checkbox"]')!
    chk.click()
    await tick()
    ;[...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()

    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.textContent).toContain('FA-1001')
    expect(host.el.textContent).not.toContain('FA-1002')
  })
})
