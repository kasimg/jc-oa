// @vitest-environment jsdom
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import OaTable from '@/components/OaTable.vue'
import ListPane from '@/components/ListPane.vue'
import TablePager from '@/components/TablePager.vue'
import { OA_TIP_DELAY, vOaTip } from '@/components/oaTip'
import type { OaCol } from '@/components/oaTableTypes'

interface Row {
  id: string
  name: string
  note: string
}

const COLS: OaCol<Row>[] = [
  { key: 'name', title: '名称', sortable: true },
  { key: 'note', title: '备注' },
  { key: 'act', title: '操作', type: 'actions', acts: () => [{ k: 'view', t: '查看' }] },
]

const ROWS: Row[] = [
  { id: '1', name: '项目甲', note: '一段很长很长很长需要单行省略并悬浮提示的说明文字' },
  { id: '2', name: '项目乙', note: '短备注' },
]

const mainCss = readFileSync(resolve(import.meta.dirname, '../src/assets/main.css'), 'utf8')
const oaTableSrc = readFileSync(resolve(import.meta.dirname, '../src/components/OaTable.vue'), 'utf8')
const tablePagerSrc = readFileSync(resolve(import.meta.dirname, '../src/components/TablePager.vue'), 'utf8')
const listPaneSrc = readFileSync(resolve(import.meta.dirname, '../src/components/ListPane.vue'), 'utf8')

function mountWithRouter(
  comp: object,
  props: Record<string, unknown>,
  initialPath = '/suppliers',
  slots?: Record<string, unknown>,
) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/suppliers', name: 'suppliers', component: { template: '<div />' } },
      { path: '/finboard', name: 'finboard', component: { template: '<div />' } },
      { path: '/workreport', name: 'workreport', component: { template: '<div />' } },
      { path: '/personnel', name: 'personnel', component: { template: '<div />' } },
      { path: '/kbfiles', name: 'kbfiles', component: { template: '<div />' } },
      { path: '/sysadmin', name: 'sysadmin', component: { template: '<div />' } },
      { path: '/portal/orders', name: 'portal-orders', component: { template: '<div />' } },
      { path: '/onboard/abc', name: 'onboard-token', component: { template: '<div />' } },
    ],
  })
  const host = document.createElement('div')
  document.body.appendChild(host)
  const page = ref(1)
  const pageSize = ref(10)
  const app = createApp(defineComponent({
    setup: () => () => h(comp as never, {
      ...props,
      page: page.value,
      pageSize: pageSize.value,
      'onUpdate:page': (v: number) => { page.value = v },
      'onUpdate:pageSize': (v: number) => { pageSize.value = v },
    }, slots),
  }))
  app.directive('oa-tip', vOaTip)
  app.use(router)
  return router.push(initialPath).then(() => router.isReady()).then(() => {
    app.mount(host)
    return { host, router, unmount: () => { app.unmount(); host.remove() } }
  })
}

afterEach(() => {
  document.body.innerHTML = ''
  vi.useRealTimers()
})

describe('工单 04 切片 1：表格自适应高度与分页紧贴末行', () => {
  it('main.css 取消 .oa-scroll 固定 max-height: 460px，保留 .page-split-bounded 与 .oa-nocap', () => {
    expect(mainCss).not.toMatch(/\.oa-scroll\s*\{[^}]*max-height\s*:\s*460px/)
    expect(mainCss).toContain('.page-split-bounded')
    expect(mainCss).toContain('.oa-scroll.oa-nocap')
  })

  it('OaTable 移除 min-h-[160px] 与 TablePager 的 mt-auto', async () => {
    expect(oaTableSrc).not.toContain('min-h-[160px]')
    expect(oaTableSrc).not.toContain('mt-auto flex-none')
    const m = await mountWithRouter(OaTable, { cols: COLS, rows: ROWS, rowKey: (r: Row) => r.id })
    const scrollEl = m.host.querySelector('.oa-scroll')!
    expect(scrollEl.classList.contains('min-h-[160px]')).toBe(false)
    const pagerEl = m.host.querySelector('[data-test="table-pager"]')!
    expect(pagerEl.classList.contains('mt-auto')).toBe(false)
    m.unmount()
  })
})

describe('工单 04 切片 2：单行紧凑省略与溢出悬浮提示', () => {
  it('默认文本格渲染单行省略包装 span，复合插槽列保持原结构', async () => {
    const m = await mountWithRouter(
      OaTable,
      { cols: COLS, rows: ROWS, rowKey: (r: Row) => r.id },
      '/suppliers',
      {
        'cell-name': ({ row }: { row: Row }) => h('div', { class: 'custom-slot' }, [
          h('strong', row.name),
          h('small', '副标题'),
        ]),
      },
    )
    const firstRowTds = m.host.querySelectorAll('tbody tr:first-child td')
    // 自定义插槽列保留原结构，不包 oa-cell-text
    expect(firstRowTds[0].querySelector('.custom-slot')).not.toBeNull()
    expect(firstRowTds[0].querySelector('.oa-cell-text')).toBeNull()
    // 默认文本列包单行省略 span
    const noteSpan = firstRowTds[1].querySelector('.oa-cell-text')
    expect(noteSpan).not.toBeNull()
    expect(noteSpan!.textContent?.trim()).toBe(ROWS[0].note)
    m.unmount()
  })

  it('v-oa-tip.overflow 仅在 scrollWidth > clientWidth 溢出时显示提示', () => {
    vi.useFakeTimers()
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp(defineComponent({
      setup: () => () => h('span', { class: 'overflow-target' }, '超长内容'),
    }))
    // 直接在组件模板通过 directive 测试
    app.unmount()
    const app2 = createApp({
      directives: { oaTip: vOaTip },
      data: () => ({ text: '超长内容测试' }),
      template: '<span v-oa-tip.overflow="text" class="t">{{ text }}</span>',
    })
    app2.mount(host)
    const el = host.querySelector('.t') as HTMLElement

    // 未溢出：不弹 tip
    Object.defineProperty(el, 'scrollWidth', { configurable: true, get: () => 100 })
    Object.defineProperty(el, 'clientWidth', { configurable: true, get: () => 100 })
    el.dispatchEvent(new Event('mouseenter'))
    vi.advanceTimersByTime(OA_TIP_DELAY + 20)
    expect(document.body.querySelector('.oa-tip')).toBeNull()

    // 溢出：弹 tip
    Object.defineProperty(el, 'scrollWidth', { configurable: true, get: () => 220 })
    Object.defineProperty(el, 'clientWidth', { configurable: true, get: () => 100 })
    el.dispatchEvent(new Event('mouseenter'))
    vi.advanceTimersByTime(OA_TIP_DELAY + 20)
    const tipEl = document.body.querySelector('.oa-tip')
    expect(tipEl).not.toBeNull()
    expect(tipEl!.textContent).toBe('超长内容测试')

    app2.unmount()
    host.remove()
  })
})

describe('工单 04 切片 3：表头列宽拖拽与防误触点击', () => {
  it('非勾选非操作列渲染拖拽把手，拖拽调宽并抑制同次表头点击排序', async () => {
    const onSort = vi.fn()
    const m = await mountWithRouter(OaTable, {
      cols: COLS,
      rows: ROWS,
      selectable: true,
      rowKey: (r: Row) => r.id,
      onSort,
    })
    const ths = m.host.querySelectorAll('thead th')
    // 0: 勾选列, 1: 名称, 2: 备注, 3: 操作
    expect(ths[0].querySelector('[data-test="col-resize"]')).toBeNull()
    expect(ths[1].querySelector('[data-test="col-resize"]')).not.toBeNull()
    expect(ths[2].querySelector('[data-test="col-resize"]')).not.toBeNull()
    expect(ths[3].querySelector('[data-test="col-resize"]')).toBeNull()

    const nameTh = ths[1] as HTMLElement
    vi.spyOn(nameTh, 'getBoundingClientRect').mockReturnValue({
      width: 140, height: 36, top: 0, left: 0, right: 140, bottom: 36, x: 0, y: 0, toJSON: () => ({}),
    })
    const handle = nameTh.querySelector('[data-test="col-resize"]') as HTMLElement
    handle.dispatchEvent(new MouseEvent('mousedown', { clientX: 140, bubbles: true, cancelable: true }))
    document.dispatchEvent(new MouseEvent('mousemove', { clientX: 200, bubbles: true }))
    document.dispatchEvent(new MouseEvent('mouseup', { clientX: 200, bubbles: true }))
    await nextTick()

    expect(nameTh.style.width).toBe('200px')
    // 紧随拖拽后的表头 click 不得误触排序
    nameTh.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    expect(onSort).not.toHaveBeenCalled()

    // 后续正常点击应恢复触发
    nameTh.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    expect(onSort).toHaveBeenCalledTimes(1)

    // 最小宽度保护（60px）
    handle.dispatchEvent(new MouseEvent('mousedown', { clientX: 200, bubbles: true, cancelable: true }))
    document.dispatchEvent(new MouseEvent('mousemove', { clientX: 20, bubbles: true }))
    document.dispatchEvent(new MouseEvent('mouseup', { clientX: 20, bubbles: true }))
    await nextTick()
    expect(nameTh.style.width).toBe('60px')

    m.unmount()
  })
})

describe('工单 04 切片 4：6 大模块色主题与门户独立', () => {
  const cases: Array<[string, string]> = [
    ['/workreport', 'personal'],
    ['/suppliers', 'business'],
    ['/finboard', 'finance'],
    ['/kbfiles', 'admin'],
    ['/personnel', 'hr'],
    ['/sysadmin', 'system'],
  ]

  it.each(cases)('路由 %s 映射模块色 %s 到 ListPane / OaTable / TablePager', async (path, expectedKey) => {
    const m = await mountWithRouter(ListPane, {
      cols: COLS,
      rows: ROWS,
      rowKey: (r: Row) => r.id,
    }, path)
    const pane = m.host.querySelector('[data-test="list-pane"]') as HTMLElement
    const tblWrap = m.host.querySelector('[data-test="oa-table-root"]') as HTMLElement
    const pager = m.host.querySelector('[data-test="table-pager"]') as HTMLElement
    expect(pane.getAttribute('data-module-color')).toBe(expectedKey)
    expect(tblWrap.getAttribute('data-module-color')).toBe(expectedKey)
    expect(pager.getAttribute('data-module-color')).toBe(expectedKey)
    expect(pane.style.getPropertyValue('--tbl-mod')).toBe(`var(--color-mod-${expectedKey})`)
    m.unmount()
  })

  it('门户与匿名入职页保持独立，不注入主站模块色', async () => {
    for (const path of ['/portal/orders', '/onboard/abc']) {
      const m = await mountWithRouter(ListPane, {
        cols: COLS,
        rows: ROWS,
        rowKey: (r: Row) => r.id,
      }, path)
      const pane = m.host.querySelector('[data-test="list-pane"]') as HTMLElement
      const tblWrap = m.host.querySelector('[data-test="oa-table-root"]') as HTMLElement
      const pager = m.host.querySelector('[data-test="table-pager"]') as HTMLElement
      expect(pane.getAttribute('data-module-color')).toBeNull()
      expect(tblWrap.getAttribute('data-module-color')).toBeNull()
      expect(pager.getAttribute('data-module-color')).toBeNull()
      m.unmount()
    }
  })

  it('显式 moduleColor prop 可覆盖路由映射', async () => {
    const m = await mountWithRouter(OaTable, {
      cols: COLS,
      rows: ROWS,
      rowKey: (r: Row) => r.id,
      moduleColor: 'finance',
    }, '/suppliers')
    const tblWrap = m.host.querySelector('[data-test="oa-table-root"]') as HTMLElement
    expect(tblWrap.getAttribute('data-module-color')).toBe('finance')
    m.unmount()
  })

  it('样式规则包含表头 10% 轻染实底 + 32% 底线 + 松墨粗字、页脚 5% 微染底 + 方圆页码 + 模块色当前页、ListPane 18% 微晕阴影', () => {
    // OaTable 吸顶与冻结表头实底 10% + 32% 底线 + --color-ink
    expect(oaTableSrc).toContain('color-mix(in srgb, var(--tbl-mod) 10%, var(--color-bg))')
    expect(oaTableSrc).toContain('color-mix(in srgb, var(--tbl-mod) 32%,')
    expect(oaTableSrc).toContain('var(--color-ink)')
    // TablePager 5% 微染浅底 + 顶线 + 描边方圆页码 + 模块色实心当前页
    expect(tablePagerSrc).toContain('color-mix(in srgb, var(--tbl-mod) 5%, var(--color-bg))')
    expect(tablePagerSrc).toContain('background: var(--tbl-mod)')
    // ListPane 18% 模块色柔影
    expect(listPaneSrc).toContain('color-mix(in srgb, var(--tbl-mod) 18%,')
  })

  it('TablePager 单独挂载也能按路由应用模块色', async () => {
    const m = await mountWithRouter(TablePager, { total: 45 }, '/finboard')
    const pager = m.host.querySelector('[data-test="table-pager"]') as HTMLElement
    expect(pager.getAttribute('data-module-color')).toBe('finance')
    m.unmount()
  })
})
