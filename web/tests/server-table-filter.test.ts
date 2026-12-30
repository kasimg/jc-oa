// @vitest-environment jsdom
// 服务端分页表头筛选协作器与协议序列化测试 (Ticket 03 / ADR 0018)
// 覆盖: URL/Body 参数序列化、queryServerFacets、useServerTableFilter 懒加载与竞态丢弃、
// 字典标签缓存保留、0 冲突补齐与琥珀态、筛选清勾选/排序保勾选、字段 ACL hiddenColumns 剔除。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, defineComponent, h, nextTick, shallowRef } from 'vue'
import type { Component } from 'vue'
import { get } from '@/api/http'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { vOaTip } from '@/components/oaTip'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  filterVisibleCols,
  serializeColFilters,
  tableFilterPayload,
  type FacetResult,
} from '@/biz/tableFilter'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)

interface SrvRow {
  id: string
  name: string
  deptId: string
  deptName: string
  amount: number
}

const COLS: OaCol<SrvRow>[] = [
  { key: 'name', title: '姓名', filterType: 'text', aclFields: ['name'] },
  { key: 'department', title: '部门', filterType: 'enum', text: (r) => r.deptName, aclFields: ['department', 'depName'] },
  { key: 'amount', title: '金额', num: true, filterType: 'num', aclFields: ['amount'] },
  { key: 'op', title: '操作', type: 'actions', acts: () => [{ k: 'view', t: '查看', icon: 'eye' }] },
]

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function popover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return pop
}

function triggerOf(host: HTMLElement, colKey: string): HTMLElement {
  const el = host.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  if (!el) throw new Error(`找不到列头触发器: ${colKey}`)
  return el
}

describe('tableFilter 服务端协议序列化与字段 ACL 工具', () => {
  it('serializeColFilters / appendTableFilterParams / tableFilterPayload 忽略空态并正确序列化', () => {
    expect(serializeColFilters({})).toBeUndefined()
    expect(serializeColFilters({ name: { values: [], contains: '  ' } })).toBeUndefined()

    const params = appendTableFilterParams(
      new URLSearchParams({ page: '1', size: '20' }),
      { department: { values: ['101'] }, name: { contains: '张' } },
      { key: 'name', dir: 'asc' },
    )
    expect(params.get('sortKey')).toBe('name')
    expect(params.get('sortDir')).toBe('asc')
    expect(JSON.parse(params.get('colFilters') ?? '{}')).toEqual({
      department: { values: ['101'] },
      name: { contains: '张' },
    })

    const emptyParams = appendTableFilterParams(new URLSearchParams(), {}, { key: 'name', dir: '' })
    expect(emptyParams.has('colFilters')).toBe(false)
    expect(emptyParams.has('sortKey')).toBe(false)

    expect(tableFilterPayload({ department: { values: ['101'] } }, { key: 'amount', dir: 'desc' })).toEqual({
      colFilters: '{"department":{"values":["101"]}}',
      sortKey: 'amount',
      sortDir: 'desc',
    })
  })

  it('filterVisibleCols 按 col.key 与 aclFields 过滤被后端 hiddenColumns 隐藏的列', () => {
    const visible = filterVisibleCols(COLS, ['depName', 'amount'])
    expect(visible.map((c) => c.key)).toEqual(['name', 'op'])
  })

  it('queryServerFacets 请求分面端点并解析标准 ReadGate 响应', async () => {
    getMock.mockResolvedValueOnce({
      code: 'OK',
      message: 'ok',
      data: {
        rows: {
          items: [{ value: '101', label: '研发部', count: 4 }],
          totalDistinct: 1,
          truncated: false,
        },
        hiddenColumns: {},
      },
    } as never)

    const res = await queryServerFacets(
      '/personnel/roster/facets',
      'department',
      '研发',
      { status: { values: ['2'] } },
      { type: '1', keyword: '张' },
    )
    expect(res).toEqual({
      items: [{ value: '101', label: '研发部', count: 4 }],
      totalDistinct: 1,
      truncated: false,
    })
    const url = String(getMock.mock.calls[0]?.[0])
    expect(url).toContain('/personnel/roster/facets?')
    expect(url).toContain('facetCol=department')
    expect(url).toContain('facetKw=%E7%A0%94%E5%8F%91')
    expect(url).toContain('limit=200')
    expect(url).toContain('type=1')
    expect(url).toContain('colFilters=')
  })
})

describe('useServerTableFilter + ListPane/OaTable 服务端双轨行为', () => {
  beforeEach(() => {
    getMock.mockReset()
  })

  afterEach(() => {
    document.body.innerHTML = ''
  })

  function mountServerShell(opts: {
    loadPageImpl?: (q: unknown) => Promise<{ rows: SrvRow[]; total: number }>
    loadFacetsImpl?: (colKey: string, kw: string) => Promise<FacetResult>
    hiddenColumns?: string[]
  } = {}) {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const rows = shallowRef<SrvRow[]>([
      { id: '1', name: '张三', deptId: '101', deptName: '研发部', amount: 10 },
      { id: '2', name: '李四', deptId: '102', deptName: '市场部', amount: 20 },
    ])
    const total = shallowRef(2)
    const search = shallowRef('')
    const hidden = shallowRef<string[]>(opts.hiddenColumns ?? [])

    const loadPageSpy = vi.fn(async (q: unknown) => {
      if (opts.loadPageImpl) {
        const res = await opts.loadPageImpl(q)
        rows.value = res.rows
        total.value = res.total
      }
    })
    const loadFacetsSpy = vi.fn(async (colKey: string, kw: string) => {
      if (opts.loadFacetsImpl) return opts.loadFacetsImpl(colKey, kw)
      return {
        items: [{ value: '101', label: '研发部', count: 1 }],
        totalDistinct: 1,
        truncated: false,
      }
    })

    let api!: ReturnType<typeof useServerTableFilter<SrvRow>>

    const Shell = defineComponent({
      setup() {
        api = useServerTableFilter<SrvRow>({
          cols: () => COLS,
          total: () => total.value,
          hiddenColumns: () => hidden.value,
          topFilterKey: () => search.value,
          initialPageSize: 10,
          immediate: true,
          loadPage: loadPageSpy,
          loadFacets: (colKey, kw) => loadFacetsSpy(colKey, kw),
        })
        return () => h(ListPane as Component, {
          headerFilter: true,
          searchEnabled: true,
          selectable: true,
          cols: api.visibleCols.value,
          rows: rows.value,
          total: total.value,
          rowKey: (r: SrvRow) => r.id,
          facetLoader: api.facetLoader,
          conflictCols: api.conflictCols.value,
          filterEpoch: api.filterEpoch.value,
          page: api.page.value,
          pageSize: api.pageSize.value,
          selected: api.selected.value,
          search: search.value,
          colFilters: api.colFilters.value,
          sort: api.sort.value,
          'onUpdate:page': (v: number) => { api.page.value = v },
          'onUpdate:pageSize': (v: number) => { api.pageSize.value = v },
          'onUpdate:selected': (v: (string | number)[]) => { api.selected.value = v },
          'onUpdate:search': (v: string) => { search.value = v },
          'onUpdate:colFilters': (v: typeof api.colFilters.value) => { api.colFilters.value = v },
          'onUpdate:sort': (v: typeof api.sort.value) => { api.sort.value = v },
        })
      },
    })

    const app = createApp(Shell)
    app.directive('oa-tip', vOaTip)
    app.mount(host)

    return {
      host,
      rows,
      total,
      search,
      hidden,
      api,
      loadPageSpy,
      loadFacetsSpy,
      unmount: () => {
        app.unmount()
        host.remove()
      },
    }
  }

  it('仅点开列头时懒加载分面，缓存字典标签并在 0 命中冲突时补齐 count:0 与琥珀胶囊', async () => {
    let facetCall = 0
    const m = mountServerShell({
      loadPageImpl: async (q) => {
        const query = q as { colFilters: Record<string, unknown> }
        if (Object.keys(query.colFilters).length >= 2) {
          return { rows: [], total: 0 }
        }
        return {
          rows: [{ id: '1', name: '张三', deptId: '101', deptName: '研发部', amount: 10 }],
          total: 1,
        }
      },
      loadFacetsImpl: async (colKey) => {
        facetCall += 1
        if (colKey === 'department' && facetCall === 1) {
          return {
            items: [{ value: '101', label: '研发部', count: 3 }],
            totalDistinct: 1,
            truncated: false,
          }
        }
        if (colKey === 'name') {
          return {
            items: [{ value: '王五', label: '王五', count: 1 }],
            totalDistinct: 1,
            truncated: false,
          }
        }
        // 冲突后重新打开 department，后端返回空集合
        return { items: [], totalDistinct: 0, truncated: false }
      },
    })
    await tick()
    expect(m.loadFacetsSpy).not.toHaveBeenCalled()

    // 点开 department 选择「研发部」(value=101)
    triggerOf(m.host, 'department').click()
    await tick()
    expect(m.loadFacetsSpy).toHaveBeenCalledTimes(1)
    const chk = [...popover().querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('研发部'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    chk!.click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()

    // 顶栏胶囊应展示中文标签「部门：研发部」而非原始 ID 101
    expect(m.host.textContent).toContain('部门：研发部')

    // 再筛选 name = 王五 撞出 total === 0 冲突
    triggerOf(m.host, 'name').click()
    await tick()
    const nameChk = [...popover().querySelectorAll<HTMLLabelElement>('label')]
      .find((l) => l.textContent?.includes('王五'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    nameChk!.click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()

    expect(m.api.conflictCols.value.has('department')).toBe(true)
    expect(m.api.conflictCols.value.has('name')).toBe(true)
    expect(m.host.textContent).toContain('部门：研发部 (0)')
    expect(m.host.textContent).toContain('姓名：王五 (0)')
    expect(m.host.textContent).toContain('清空全部筛选')

    // 再次点开 department 浮层，应以保留的中文标签补齐 count: 0 置灰项
    triggerOf(m.host, 'department').click()
    await tick()
    expect(popover().textContent).toContain('研发部')
    expect(popover().textContent).toContain('(0)')
    m.unmount()
  })

  it('筛选变更回第 1 页并清空勾选，仅改排序回第 1 页但保留勾选，且只触发单次重查', async () => {
    const m = mountServerShell()
    await tick()
    m.loadPageSpy.mockClear()

    m.api.page.value = 3
    m.api.selected.value = ['1', '2']
    await tick()
    m.loadPageSpy.mockClear()

    // 仅改排序 -> page=1, selected 保留
    m.api.sort.value = { key: 'name', dir: 'asc' }
    await tick()
    expect(m.api.page.value).toBe(1)
    expect(m.api.selected.value).toEqual(['1', '2'])
    expect(m.loadPageSpy).toHaveBeenCalledTimes(1)
    expect(m.loadPageSpy).toHaveBeenLastCalledWith({
      page: 1,
      pageSize: 10,
      colFilters: {},
      sort: { key: 'name', dir: 'asc' },
    })

    // 切到第 2 页后改筛选 -> page=1 且清空 selected
    m.api.page.value = 2
    await tick()
    m.loadPageSpy.mockClear()

    m.api.colFilters.value = { name: { contains: '张' } }
    await tick()
    expect(m.api.page.value).toBe(1)
    expect(m.api.selected.value).toEqual([])
    expect(m.loadPageSpy).toHaveBeenCalledTimes(1)
    expect(m.loadPageSpy).toHaveBeenLastCalledWith({
      page: 1,
      pageSize: 10,
      colFilters: { name: { contains: '张' } },
      sort: { key: 'name', dir: 'asc' },
    })
    m.unmount()
  })

  it('晚到过期列表响应不覆盖新请求的 total 冲突判定，且 hiddenColumns 自动隐藏无权列并清理筛选', async () => {
    let resolveFirst!: (val: { rows: SrvRow[]; total: number }) => void
    let callIdx = 0
    const m = mountServerShell({
      loadPageImpl: async () => {
        callIdx += 1
        if (callIdx === 1) {
          return { rows: [{ id: '1', name: '张三', deptId: '101', deptName: '研发部', amount: 10 }], total: 1 }
        }
        if (callIdx === 2) {
          return new Promise((r) => { resolveFirst = r })
        }
        return { rows: [], total: 0 }
      },
    })
    await tick()

    // 发起第 2 次请求（挂起），随后立刻发起第 3 次请求（返回 total=0）
    m.api.colFilters.value = { name: { contains: 'A' } }
    await tick()
    m.api.colFilters.value = { name: { contains: 'B' } }
    await tick()
    expect(m.api.conflictCols.value.has('name')).toBe(true)

    // 晚到的第 2 次请求返回 total=1，不应覆盖第 3 次请求的 total=0
    resolveFirst({ rows: [{ id: '1', name: '张三', deptId: '101', deptName: '研发部', amount: 10 }], total: 1 })
    await tick()
    expect(m.api.conflictCols.value.has('name')).toBe(true)

    // 后端字段 ACL 隐藏 amount 列后，触发器消失且既有筛选/排序清理
    m.api.colFilters.value = { amount: { min: '100' } }
    m.api.sort.value = { key: 'amount', dir: 'desc' }
    await tick()
    m.hidden.value = ['amount']
    await tick()
    expect(m.host.querySelector('[data-col-key="amount"]')).toBeNull()
    expect(m.api.colFilters.value.amount).toBeUndefined()
    expect(m.api.sort.value).toEqual({ key: '', dir: '' })
    m.unmount()
  })
})
