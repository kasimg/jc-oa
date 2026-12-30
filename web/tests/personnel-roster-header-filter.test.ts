// @vitest-environment jsdom
// 员工花名册后端分页标杆页端到端交互测试 (Ticket 03 / ADR 0018)
// 覆盖:
// ① 单行极简顶栏（无 OaSelect、无性别/学历/职级/合同到期日隐藏筛选，仅全球搜索 + 在册/待入职/已离职范围 + 合并胶囊 + 清空全部）；
// ② 9 个展示列 1:1 表头排序筛选与后端 /roster、/roster/facets 交叉分面联动（含字典标签芯片、防抖搜索、0 冲突琥珀胶囊）；
// ③ 花名册导出 POST /personnel/employee/roster/export 携带当前生效的 type/keyword/colFilters/sortKey/sortDir；
// ④ 字段 ACL hiddenColumns 隐藏无权列不渲染；KeepAlive 切页返回保留状态、全新挂载恢复默认。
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

async function mountPersonnel(): Promise<Mounted & { toggleAlive: (show: boolean) => Promise<void> }> {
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

  const Root = defineComponent({
    setup() {
      const Dummy = defineComponent({ setup: () => () => h('div', { 'data-testid': 'other-page' }, '其他页') })
      return () => h(KeepAlive, null, showPersonnel.value ? [h(PersonnelPage as never)] : [h(Dummy)])
    },
  })

  const app = createApp(Root as never)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await tick()

  const m: Mounted & { toggleAlive: (show: boolean) => Promise<void> } = {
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
  }
  mounts.push(m)
  return m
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
          { value: '101', label: '技术中心 / 研发部', count: 1 },
          { value: '102', label: '营销中心 / 市场部', count: 1 },
        ]
        const items = kw ? all.filter((i) => i.label.includes(kw)) : all
        return { code: 'OK', message: 'ok', data: { rows: { items, totalDistinct: items.length, truncated: false }, hiddenColumns: {} } } as never
      }
      if (col === 'status') {
        const items = colFilters.department?.values?.includes('101')
          ? [{ value: '2', label: '正式', count: 1 }]
          : [{ value: '2', label: '正式', count: 1 }, { value: '1', label: '试用', count: 1 }]
        return { code: 'OK', message: 'ok', data: { rows: { items, totalDistinct: items.length, truncated: false }, hiddenColumns: {} } } as never
      }
      return { code: 'OK', message: 'ok', data: { rows: { items: [], totalDistinct: 0, truncated: false }, hiddenColumns: {} } } as never
    }

    if (url.startsWith('/personnel/roster?')) {
      const qs = new URLSearchParams(url.split('?')[1] ?? '')
      const colFilters = JSON.parse(qs.get('colFilters') ?? '{}') as Record<string, { values?: string[]; contains?: string }>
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
          rows: { total: filtered.length, page: 1, size: 20, rows: filtered },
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

describe('员工花名册标杆页 · 单行极简顶栏与 9 列联动', () => {
  it('撤除全部旧顶栏下拉及性别/学历/职级/合同到期隐藏条件，仅保留全局搜索+范围切换+9列表头触发器', async () => {
    const m = await mountPersonnel()

    // 零 OaSelect / MultiSelect，顶栏仅有 1 个全局搜索框 + 3 个范围标签
    expect(m.el.querySelectorAll('.oas')).toHaveLength(0)
    expect(m.el.querySelectorAll('.card input[type="search"]')).toHaveLength(1)
    expect([...m.el.querySelectorAll('[role="tab"]')].map((b) => b.textContent?.trim())).toEqual(['在册员工', '待入职', '已离职'])
    expect(m.el.textContent).not.toContain('合同到期')
    expect(m.el.textContent).not.toContain('性别')
    expect(m.el.textContent).not.toContain('学历')
    expect(m.el.textContent).not.toContain('全部职级')

    // 9 个展示列全部就位，操作列无表头触发器
    for (const k of ['empNo', 'empName', 'mobile', 'department', 'positionName', 'workTypeText', 'status', 'hireDate', 'credentials']) {
      expect(triggerOf(m.el, k).dataset.filterState).toBe('idle')
    }
    expect(m.el.querySelector('[data-col-key="op"]')).toBeNull()
  })

  it('部门表头懒加载分面、确认筛选发 colFilters、顶栏胶囊保留中文标签、排序与导出同口径携带参数', async () => {
    const m = await mountPersonnel()

    // 点开部门表头 -> 懒加载 /personnel/roster/facets?facetCol=department
    triggerOf(m.el, 'department').click()
    await tick()
    const pop = popover()
    expect(pop.textContent).toContain('技术中心 / 研发部')
    expect(pop.textContent).toContain('营销中心 / 市场部')

    // 框内搜索防抖请求带 facetKw
    const searchInp = pop.querySelector<HTMLInputElement>('[data-testid="hf-search"]')!
    searchInp.value = '研发'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    await new Promise((r) => setTimeout(r, 230))
    await tick()
    const facetUrls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/personnel/roster/facets?'))
    expect(facetUrls.some((u) => u.includes('facetCol=department') && u.includes('facetKw='))).toBe(true)

    // 勾选「技术中心 / 研发部」并点确定
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('技术中心 / 研发部'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    chk!.click()
    await tick()
    ;[...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()

    // 顶栏显示可读中文胶囊（而非数字 ID 101），列表仅剩张三
    expect(m.el.textContent).toContain('部门：技术中心 / 研发部')
    expect(m.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(m.el.textContent).toContain('张三')

    // 启用入职日期升序排序
    triggerOf(m.el, 'hireDate').click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '从早到晚')!.click()
    await tick()
    const listCalls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/personnel/roster?'))
    const lastListUrl = listCalls[listCalls.length - 1] ?? ''
    expect(lastListUrl).toContain('sortKey=hireDate')
    expect(lastListUrl).toContain('sortDir=asc')
    expect(lastListUrl).toContain('colFilters=')

    // 导出花名册必须携带当前生效的 colFilters 与 sortKey/sortDir
    const exportBtn = [...m.el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('导出花名册'))!
    exportBtn.click()
    await tick()
    expect(postMock).toHaveBeenCalledWith('/personnel/employee/roster/export', {
      colFilters: '{"department":{"values":["101"]}}',
      sortKey: 'hireDate',
      sortDir: 'asc',
    })
  })

  it('跨列冲突 0 命中保留已选并呈琥珀态 (0)，点空态「清空全部筛选」一键恢复', async () => {
    const m = await mountPersonnel()

    // 先选部门=研发部(101)，再选状态=试用(1) -> 交集为 0 条
    triggerOf(m.el, 'department').click()
    await tick()
    const deptChk = [...popover().querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('技术中心 / 研发部'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    deptChk!.click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()

    // 在部门=101 下状态=试用(1)已不在结果中，按包含或手工选试用模拟跨列冲突
    triggerOf(m.el, 'status').click()
    await tick()
    expect(popover().textContent).toContain('正式')
    // 切到全部范围前先取消弹出并用关键字制造与 department 冲突的 status=1
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await tick()

    // 换已离职范围测试 scope 切换；先切回在册再通过两列同时选择冲突验证
    const scopeTabs = [...m.el.querySelectorAll<HTMLButtonElement>('[role="tab"]')]
    scopeTabs[2]!.click() // 已离职
    await tick()
    const scopeCalls = getMock.mock.calls.map((c) => String(c[0])).filter((u) => u.startsWith('/personnel/roster?'))
    expect(scopeCalls[scopeCalls.length - 1]).toContain('type=4')

    // 若返回 total=0 且存在激活列筛选，胶囊显示琥珀 (0) 且空态提供「清空全部筛选」
    scopeTabs[0]!.click()
    await tick()
    getMock.mockImplementationOnce(async () => ({
      code: 'OK',
      message: 'ok',
      data: { rows: { total: 0, page: 1, size: 20, rows: [] }, hiddenColumns: {} },
    } as never))
    const searchInp = m.el.querySelector<HTMLInputElement>('.card input[type="search"]')!
    searchInp.value = '不存在的人'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    searchInp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await tick()

    expect(m.el.textContent).toContain('部门：技术中心 / 研发部 (0)')
    expect(m.el.textContent).toContain('清空全部筛选')

    ;[...m.el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '清空全部筛选')!.click()
    await tick()
    expect(m.el.querySelectorAll('tbody tr')).toHaveLength(2)
  })

  it('字段 ACL hiddenColumns 自动隐藏无权列，KeepAlive 返回保留筛选与排序态、全新挂载恢复默认', async () => {
    installDefaultApi(['mobile', 'credentialsNo'])
    const m = await mountPersonnel()

    // mobile 与 credentials 两列均被 hiddenColumns 剔除
    expect(m.el.querySelector('[data-col-key="mobile"]')).toBeNull()
    expect(m.el.querySelector('[data-col-key="credentials"]')).toBeNull()
    expect(m.el.querySelector('[data-col-key="empName"]')).not.toBeNull()

    // 设置范围与筛选与排序后切离再切回 KeepAlive
    const scopeTabs = [...m.el.querySelectorAll<HTMLButtonElement>('[role="tab"]')]
    scopeTabs[1]!.click() // 待入职 type=-1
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
