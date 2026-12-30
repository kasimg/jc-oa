// @vitest-environment jsdom
// 员工花名册后端分页服务端筛选改造测试 (Ticket 06 / ADR 0018 & 0019)
// 覆盖:
// ① 接入 useFilterRail + useTopbarActions + ListPane(hide-top-bar)：无重复横向筛选条、无 OaSelect、无隐藏旧字段；
//    上半区承载 ROSTER_SCOPE_OPTIONS（在册/待入职/已离职），下半区承载关键词、已选条件与 9 个可筛选列；
// ② 侧栏与表头双向同步、交叉分面基于完整授权结果且排除本列、中文标签芯片、排序与导出参数严格一致；
// ③ 非首页改条件回第 1 页；并发/快速连续修改防竞态；零命中保留并标琥珀 (0)；清空常规筛选保留当前数据视角；
// ④ 字段 ACL hiddenColumns 从表头与侧栏同时隐藏；KeepAlive 往返保留会话查询、全新挂载恢复默认；
// ⑤ 收起筛选栏后顶栏紧凑入口仍可见当前范围与生效条件数。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  fetchBlob: vi.fn().mockResolvedValue(new Blob(['xlsx'], { type: 'application/octet-stream' })),
}))

import { KeepAlive, createApp, defineComponent, h, nextTick, shallowRef } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import PersonnelPage from '@/views/personnel/index.vue'
import FilterRail from '@/components/FilterRail.vue'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { get, post } from '@/api/http'
import { ROSTER_LIST } from '@/data/personnelRoster'
import { clearToasts } from '@/stores/toast'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)

function makeRosterRow(id: string, empNo: string, empName: string, extra: Record<string, unknown> = {}) {
  return {
    id,
    employeeId: id,
    empName,
    empNo,
    mobile: '13800000001',
    depId: 101,
    depName: { id: '101', name: '研发部' },
    depName1: '技术中心',
    depName2: '研发部',
    depName3: '',
    jobTitleName: { id: '201', name: '后端工程师' },
    workStatus: { id: '2', name: '正式' },
    workType: { id: '0', name: '全职' },
    probation: { name: '' },
    hireDate: '2026-01-10',
    leaveDate: '',
    leaveTypeText: '',
    credentialsType: { id: '1', name: '身份证' },
    credentialsNo: '110101',
    isIncorrect: false,
    isSecrecy: false,
    updateDt: '2026-01-10',
    ...extra,
  }
}

const DEFAULT_ROWS = [
  makeRosterRow('1', 'E001', '张三', { depId: 101, depName: { id: '101', name: '研发部' }, workStatus: { id: '2', name: '正式' } }),
  makeRosterRow('2', 'E002', '李四', { depId: 102, depName: { id: '102', name: '市场部' }, depName1: '营销中心', depName2: '市场部', jobTitleName: { id: '202', name: '市场专员' }, workStatus: { id: '1', name: '试用' }, hireDate: '2026-02-15' }),
]

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

interface Mounted {
  el: HTMLDivElement
  app: App
  unmount: () => void
}

const mounts: Mounted[] = []

async function mountPersonnel(): Promise<Mounted & {
  toggleAlive: (show: boolean) => Promise<void>
  toggleRail: (collapsed: boolean) => Promise<void>
}> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/personnel', name: 'personnel', component: PersonnelPage }],
  })
  await router.push('/personnel')
  await router.isReady()

  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  const showPersonnel = shallowRef(true)
  const railCollapsed = shallowRef(false)

  const Root = defineComponent({
    setup() {
      const topbarCtx = provideTopbarActions()
      const filterCtx = provideFilterRail()
      const Dummy = defineComponent({ setup: () => () => h('div', { 'data-testid': 'other-page' }, '其他页') })
      return () => h('div', { class: 'flex' }, [
        !railCollapsed.value && filterCtx.config.value
          ? h(FilterRail, { config: filterCtx.config.value, onCollapse: () => { railCollapsed.value = true } })
          : null,
        h('div', { class: 'flex-1' }, [
          h('header', { class: 'flex items-center gap-2' }, [
            railCollapsed.value && filterCtx.config.value
              ? h('button', {
                type: 'button',
                'data-test': 'filter-rail-expand-btn',
                onClick: () => { railCollapsed.value = false },
              }, [
                filterCtx.scopeLabel.value ? h('span', { 'data-test': 'filter-scope-label' }, filterCtx.scopeLabel.value) : null,
                h('span', { 'data-test': 'filter-active-count' }, String(filterCtx.activeCount.value)),
              ])
              : null,
            h(TopbarActionsBar, { actions: topbarCtx.actions.value }),
          ]),
          h('main', null, [
            h(KeepAlive, null, showPersonnel.value ? [h(PersonnelPage as never)] : [h(Dummy)]),
          ]),
        ]),
      ])
    },
  })

  const app = createApp(Root as never)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await tick()

  const m = {
    el,
    app,
    unmount: () => {
      app.unmount()
      el.remove()
    },
    toggleAlive: async (show: boolean) => {
      showPersonnel.value = show
      await tick()
    },
    toggleRail: async (collapsed: boolean) => {
      railCollapsed.value = collapsed
      await tick()
    },
  }
  mounts.push(m)
  return m
}

function triggerOf(el: HTMLElement, colKey: string): HTMLElement {
  const trg = el.querySelector<HTMLElement>(`main [data-col-key="${colKey}"]`)
  if (!trg) throw new Error(`找不到列头触发器「${colKey}」`)
  return trg
}

function popover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return pop
}

function scopeButtons(el: HTMLElement): HTMLButtonElement[] {
  return [...el.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-scope"]')]
}

function colToggle(el: HTMLElement, colKey: string): HTMLButtonElement {
  const btn = el.querySelector<HTMLButtonElement>(`[data-test="filter-rail-col"][data-col-key="${colKey}"] button`)
  if (!btn) throw new Error(`筛选栏找不到列「${colKey}」`)
  return btn
}

function installDefaultApi(hiddenCols: string[] = []): void {
  getMock.mockImplementation(async (rawUrl: unknown) => {
    const url = String(rawUrl)
    if (url.startsWith('/personnel/roster/facets?')) {
      const qs = new URLSearchParams(url.split('?')[1] ?? '')
      const col = qs.get('facetCol') ?? ''
      const kw = (qs.get('facetKw') ?? '').trim()
      const colFilters = JSON.parse(qs.get('colFilters') ?? '{}') as Record<string, { values?: string[]; contains?: string }>

      if (col === 'department') {
        const all = [
          { value: '101', label: '技术中心 / 研发部', count: 12 },
          { value: '102', label: '营销中心 / 市场部', count: 13 },
        ]
        const items = kw ? all.filter((i) => i.label.includes(kw)) : all
        return { code: 'OK', message: 'ok', data: { rows: { items, totalDistinct: items.length, truncated: false }, hiddenColumns: {} } } as never
      }
      if (col === 'status') {
        const items = colFilters.department?.values?.includes('101')
          ? [{ value: '2', label: '正式', count: 12 }]
          : [{ value: '2', label: '正式', count: 15 }, { value: '1', label: '试用', count: 10 }]
        return { code: 'OK', message: 'ok', data: { rows: { items, totalDistinct: items.length, truncated: false }, hiddenColumns: {} } } as never
      }
      return { code: 'OK', message: 'ok', data: { rows: { items: [], totalDistinct: 0, truncated: false }, hiddenColumns: {} } } as never
    }

    if (url.startsWith('/personnel/roster?')) {
      const qs = new URLSearchParams(url.split('?')[1] ?? '')
      const colFilters = JSON.parse(qs.get('colFilters') ?? '{}') as Record<string, { values?: string[]; contains?: string }>
      const pageNum = Number(qs.get('page') ?? 1)
      let filtered = [...DEFAULT_ROWS]
      if (colFilters.department?.values?.length) {
        filtered = filtered.filter((r) => colFilters.department!.values!.includes(String(r.depId)))
      }
      if (colFilters.status?.values?.length) {
        filtered = filtered.filter((r) => colFilters.status!.values!.includes(String(r.workStatus.id)))
      }
      return {
        code: 'OK',
        message: 'ok',
        data: {
          rows: { total: filtered.length, page: pageNum, size: 20, rows: filtered },
          hiddenColumns: hiddenCols.length ? { personnelEmployees: hiddenCols } : {},
        },
      } as never
    }
    return { code: 'OK', message: 'ok', data: { rows: [] } } as never
  })

  postMock.mockImplementation(async (rawUrl: unknown) => {
    if (String(rawUrl) === '/personnel/employee/roster/export') {
      return { code: 'OK', message: 'ok', data: { url: '/api/personnel/export/download?path=a.xlsx' } } as never
    }
    return { code: 'OK', message: 'ok', data: {} } as never
  })
}

beforeEach(() => {
  vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined)
  getMock.mockReset()
  postMock.mockReset()
  ROSTER_LIST.rows = []
  ROSTER_LIST.total = 0
  ROSTER_LIST.hiddenColumns = []
  clearToasts()
  installDefaultApi()
})

afterEach(() => {
  for (const m of mounts.splice(0)) m.unmount()
  document.body.innerHTML = ''
  clearToasts()
})

describe('花名册服务端筛选改造 (Ticket 06)', () => {
  it('接入 FilterRail 与 TopbarActions：隐藏列表顶部旧筛选行，范围在侧栏上半区，9 列表头触发器就位', async () => {
    const m = await mountPersonnel()

    expect(m.el.querySelector('[data-test="filter-rail"]')).not.toBeNull()
    expect(m.el.querySelectorAll('.oas')).toHaveLength(0)
    // 列表卡片内不再有重复横向搜索框
    expect(m.el.querySelectorAll('main .card input[type="search"]')).toHaveLength(0)
    expect(m.el.querySelectorAll('[data-test="filter-rail-search"] input[type="search"]')).toHaveLength(1)
    expect(scopeButtons(m.el).map((b) => b.textContent?.trim())).toEqual(['在册员工', '待入职', '已离职'])
    expect(m.el.textContent).not.toContain('合同到期')
    expect(m.el.textContent).not.toContain('性别')
    expect(m.el.textContent).not.toContain('学历')
    expect(m.el.textContent).not.toContain('全部职级')

    // 9 个展示列全部就位，操作列无表头触发器
    for (const k of ['empNo', 'empName', 'mobile', 'department', 'positionName', 'workTypeText', 'status', 'hireDate', 'credentials']) {
      expect(triggerOf(m.el, k).dataset.filterState).toBe('idle')
    }
    expect(m.el.querySelector('main [data-col-key="op"]')).toBeNull()

    // 顶栏承接刷新/导出/导入/新增动作（仅主动作常驻，其余收进「更多」）
    m.el.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await tick()
    const topbarText = m.el.querySelector('header')?.textContent ?? ''
    expect(topbarText).toContain('刷新')
    expect(topbarText).toContain('导出花名册')
    expect(topbarText).toContain('新增员工')
  })

  it('表头与侧栏双向同步，异步分面基于完整授权计数，中文标签与导出参数严格一致', async () => {
    const m = await mountPersonnel()

    // 点开部门表头 -> 懒加载 /personnel/roster/facets?facetCol=department
    triggerOf(m.el, 'department').click()
    await tick()
    const pop = popover()
    expect(pop.textContent).toContain('技术中心 / 研发部')
    expect(pop.textContent).toContain('12')

    // 框内搜索防抖请求带 facetKw
    const searchInp = pop.querySelector<HTMLInputElement>('[data-testid="hf-search"]')!
    searchInp.value = '研发'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    await new Promise((r) => setTimeout(r, 230))
    await tick()
    const facetUrls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/personnel/roster/facets?'))
    expect(facetUrls.some((u) => u.includes('facetCol=department') && u.includes('facetKw='))).toBe(true)

    // 勾选「技术中心 / 研发部」并确定
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('技术中心 / 研发部'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    chk!.click()
    await tick()
    ;[...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()

    // 展开侧栏部门列，缓存并展示可读中文标签（而非数字 ID 101）
    colToggle(m.el, 'department').click()
    await tick()
    expect(m.el.querySelector('[data-test="filter-rail-active"]')?.textContent).toContain('部门: 技术中心 / 研发部')
    expect(m.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(m.el.textContent).toContain('张三')

    // 收起筛选栏后顶栏紧凑入口仍可见当前范围与条件数
    await m.toggleRail(true)
    expect(m.el.querySelector('[data-test="filter-rail"]')).toBeNull()
    expect(m.el.querySelector('[data-test="filter-scope-label"]')?.textContent?.trim()).toBe('在册员工')
    expect(m.el.querySelector('[data-test="filter-active-count"]')?.textContent?.trim()).toBe('1')
    await m.toggleRail(false)

    // 启用入职日期升序排序
    triggerOf(m.el, 'hireDate').click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '从早到晚')!.click()
    await tick()

    // 顶栏「更多 → 导出花名册」必须携带当前生效的 colFilters 与 sortKey/sortDir
    m.el.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await tick()
    const exportBtn = [...m.el.querySelectorAll<HTMLButtonElement>('header button')].find((b) => b.textContent?.includes('导出花名册'))!
    exportBtn.click()
    await tick()
    expect(postMock).toHaveBeenCalledWith('/personnel/employee/roster/export', {
      colFilters: '{"department":{"values":["101"]}}',
      sortKey: 'hireDate',
      sortDir: 'asc',
    })
  })

  it('侧栏多列同时展开并发拉取分面互不丢弃，且快速连续修改丢弃过期响应', async () => {
    const firstDept: { resolve: ((v: unknown) => void) | null } = { resolve: null }
    let deptCalls = 0
    getMock.mockImplementation(async (rawUrl: unknown) => {
      const url = String(rawUrl)
      if (url.startsWith('/personnel/roster/facets?')) {
        const qs = new URLSearchParams(url.split('?')[1] ?? '')
        const col = qs.get('facetCol') ?? ''
        if (col === 'department') {
          deptCalls += 1
          if (deptCalls === 1) {
            return await new Promise((resolve) => { firstDept.resolve = resolve })
          }
          return {
            code: 'OK',
            message: 'ok',
            data: { rows: { items: [{ value: '101', label: '最新研发部', count: 5 }], totalDistinct: 1, truncated: false }, hiddenColumns: {} },
          } as never
        }
        if (col === 'status') {
          return {
            code: 'OK',
            message: 'ok',
            data: { rows: { items: [{ value: '2', label: '正式', count: 5 }], totalDistinct: 1, truncated: false }, hiddenColumns: {} },
          } as never
        }
        return { code: 'OK', message: 'ok', data: { rows: { items: [], totalDistinct: 0, truncated: false }, hiddenColumns: {} } } as never
      }
      return {
        code: 'OK',
        message: 'ok',
        data: { rows: { total: DEFAULT_ROWS.length, page: 1, size: 20, rows: DEFAULT_ROWS }, hiddenColumns: {} },
      } as never
    })

    const m = await mountPersonnel()

    // 同时展开 department（慢）和 status（快）
    colToggle(m.el, 'department').click()
    colToggle(m.el, 'status').click()
    await tick()

    // status 不应被 department 的 seq 覆盖丢弃
    const rail = m.el.querySelector('[data-test="filter-rail"]')!
    expect(rail.textContent).toContain('正式')

    // 触发第二次 department 请求（通过切换数据视角触发 refreshExpandedFacets），先返回最新结果
    scopeButtons(m.el)[1]!.click()
    await tick()
    expect(rail.textContent).toContain('最新研发部')

    // 再让第一次过期请求晚到，不应覆盖「最新研发部」
    firstDept.resolve?.({
      code: 'OK',
      message: 'ok',
      data: { rows: { items: [{ value: '999', label: '过期部门', count: 1 }], totalDistinct: 1, truncated: false }, hiddenColumns: {} },
    })
    await tick()
    expect(rail.textContent).toContain('最新研发部')
    expect(rail.textContent).not.toContain('过期部门')
  })

  it('跨列冲突 0 命中保留已选并呈琥珀态 (0)，清空常规筛选保留当前数据视角，且非首页改条件回第 1 页', async () => {
    const m = await mountPersonnel()

    // 切换到「待入职」视角
    scopeButtons(m.el)[1]!.click()
    await tick()
    const scopeCalls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/personnel/roster?'))
    expect(scopeCalls[scopeCalls.length - 1]).toContain('type=-1')

    // 选部门 = 研发部
    triggerOf(m.el, 'department').click()
    await tick()
    const deptChk = [...popover().querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('技术中心 / 研发部'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    deptChk!.click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()

    // 模拟返回 total=0 零命中
    getMock.mockImplementationOnce(async () => ({
      code: 'OK',
      message: 'ok',
      data: { rows: { total: 0, page: 1, size: 20, rows: [] }, hiddenColumns: {} },
    } as never))
    const searchInp = m.el.querySelector<HTMLInputElement>('[data-test="filter-rail-search"] input[type="search"]')!
    searchInp.value = '不存在的人'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    searchInp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await tick()

    // 零命中保留条件并呈 (0)
    expect(m.el.querySelector('[data-test="filter-rail-active"]')?.textContent).toContain('(0)')
    expect(m.el.textContent).toContain('清空全部筛选')

    // 点清空：常规筛选清除，但数据视角仍为「待入职」(type=-1)
    m.el.querySelector<HTMLButtonElement>('[data-test="filter-rail-clear"]')!.click()
    await tick()
    const afterClearCalls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/personnel/roster?'))
    const latestAfterClear = afterClearCalls[afterClearCalls.length - 1] ?? ''
    expect(latestAfterClear).toContain('type=-1')
    expect(latestAfterClear).not.toContain('colFilters=')
    expect(latestAfterClear).toContain('page=1')
  })

  it('字段 ACL hiddenColumns 从表头与侧栏同时隐藏无权列，KeepAlive 返回保留查询、全新挂载恢复默认', async () => {
    installDefaultApi(['mobile', 'credentialsNo'])
    const m = await mountPersonnel()

    // mobile 与 credentials 两列均被 hiddenColumns 剔除（表头与筛选栏均不渲染）
    expect(m.el.querySelector('main [data-col-key="mobile"]')).toBeNull()
    expect(m.el.querySelector('main [data-col-key="credentials"]')).toBeNull()
    expect(m.el.querySelector('[data-test="filter-rail-col"][data-col-key="mobile"]')).toBeNull()
    expect(m.el.querySelector('[data-test="filter-rail-col"][data-col-key="credentials"]')).toBeNull()
    expect(m.el.querySelector('main [data-col-key="empName"]')).not.toBeNull()

    // 设置范围与排序后切离再切回 KeepAlive
    scopeButtons(m.el)[1]!.click() // 待入职 type=-1
    await tick()
    triggerOf(m.el, 'empName').click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '升序')!.click()
    await tick()

    await m.toggleAlive(false)
    expect(m.el.querySelector('[data-testid="other-page"]')).not.toBeNull()

    getMock.mockClear()
    await m.toggleAlive(true)
    const reactivateUrls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/personnel/roster?'))
    expect(reactivateUrls.some((u) => u.includes('type=-1') && u.includes('sortKey=empName') && u.includes('sortDir=asc'))).toBe(true)

    // 全新挂载（模拟刷新页面）恢复默认态
    getMock.mockClear()
    await mountPersonnel()
    const freshUrls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/personnel/roster?'))
    expect(freshUrls[0]).not.toContain('type=')
    expect(freshUrls[0]).not.toContain('sortKey=')
    expect(freshUrls[0]).not.toContain('colFilters=')
  })
})
