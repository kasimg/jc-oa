// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import OaTable from '@/components/OaTable.vue'
import TablePager from '@/components/TablePager.vue'
import { vOaTip } from '@/components/oaTip'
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
  { id: '1', name: '项目甲', note: '说明文字甲' },
  { id: '2', name: '项目乙', note: '说明文字乙' },
]

async function mountTable(props: Record<string, unknown>, initialPath = '/suppliers') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/suppliers', name: 'suppliers', component: { template: '<div />' } },
      { path: '/projects', name: 'projects', component: { template: '<div />' } },
    ],
  })
  const host = document.createElement('div')
  document.body.appendChild(host)
  const page = ref(1)
  const pageSize = ref(10)
  const app = createApp(defineComponent({
    setup: () => () => h(OaTable as never, {
      cols: COLS,
      rows: ROWS,
      rowKey: (r: Row) => r.id,
      ...props,
      page: page.value,
      pageSize: pageSize.value,
      'onUpdate:page': (v: number) => { page.value = v },
      'onUpdate:pageSize': (v: number) => { pageSize.value = v },
    }),
  }))
  app.directive('oa-tip', vOaTip)
  app.use(router)
  await router.push(initialPath)
  await router.isReady()
  app.mount(host)
  return {
    host,
    router,
    unmount: () => {
      app.unmount()
      host.remove()
    },
  }
}

function dragResize(th: HTMLElement, fromX: number, toX: number, currentWidth = 140) {
  vi.spyOn(th, 'getBoundingClientRect').mockReturnValue({
    width: currentWidth,
    height: 36,
    top: 0,
    left: 0,
    right: currentWidth,
    bottom: 36,
    x: 0,
    y: 0,
    toJSON: () => ({}),
  })
  const handle = th.querySelector('[data-test="col-resize"]') as HTMLElement
  handle.dispatchEvent(new MouseEvent('mousedown', { clientX: fromX, bubbles: true, cancelable: true }))
  document.dispatchEvent(new MouseEvent('mousemove', { clientX: toX, bubbles: true }))
  document.dispatchEvent(new MouseEvent('mouseup', { clientX: toX, bubbles: true }))
}

function findSavedMap(keyContains: string): { key: string; value: Record<string, number> } | null {
  for (let i = 0; i < localStorage.length; i++) {
    const k = localStorage.key(i)
    if (k && k.includes(keyContains)) {
      return { key: k, value: JSON.parse(localStorage.getItem(k)!) as Record<string, number> }
    }
  }
  return null
}

beforeEach(() => {
  localStorage.clear()
})

afterEach(() => {
  document.body.innerHTML = ''
  localStorage.clear()
  vi.restoreAllMocks()
})

describe('OaTable 列宽持久化与重置 (ADR 0029)', () => {
  it('拖拽列宽仅持久化拖过的列，重挂载后按路由与 tableKey 自动恢复', async () => {
    const m1 = await mountTable({ tableKey: 'supplier-main' }, '/suppliers')
    expect(m1.host.querySelector('[data-test="reset-col-widths"]')).toBeNull()

    const ths1 = m1.host.querySelectorAll('thead th')
    const nameTh1 = ths1[0] as HTMLElement
    dragResize(nameTh1, 140, 220, 140)
    await nextTick()

    expect(nameTh1.style.width).toBe('220px')
    const saved = findSavedMap('supplier-main')
    expect(saved).not.toBeNull()
    expect(saved!.key).toContain('/suppliers')
    expect(saved!.value).toEqual({ name: 220 })
    // 未拖拽的 note 列不应出现在持久化对象中
    expect(saved!.value).not.toHaveProperty('note')
    m1.unmount()

    // 同路由 + 同 tableKey 重新挂载应恢复列宽
    const m2 = await mountTable({ tableKey: 'supplier-main' }, '/suppliers')
    const nameTh2 = m2.host.querySelectorAll('thead th')[0] as HTMLElement
    expect(nameTh2.style.width).toBe('220px')
    expect(m2.host.querySelector('[data-test="reset-col-widths"]')).not.toBeNull()
    m2.unmount()

    // 不同路由不串扰
    const m3 = await mountTable({ tableKey: 'supplier-main' }, '/projects')
    const nameTh3 = m3.host.querySelectorAll('thead th')[0] as HTMLElement
    expect(nameTh3.style.width).toBe('')
    expect(m3.host.querySelector('[data-test="reset-col-widths"]')).toBeNull()
    m3.unmount()

    // 同路由不同 tableKey 不串扰
    const m4 = await mountTable({ tableKey: 'supplier-other' }, '/suppliers')
    const nameTh4 = m4.host.querySelectorAll('thead th')[0] as HTMLElement
    expect(nameTh4.style.width).toBe('')
    m4.unmount()
  })

  it('未传 tableKey 时按列 key 签名自动隔离存储键', async () => {
    const m1 = await mountTable({}, '/suppliers')
    const nameTh1 = m1.host.querySelectorAll('thead th')[0] as HTMLElement
    dragResize(nameTh1, 140, 210, 140)
    await nextTick()
    expect(nameTh1.style.width).toBe('210px')
    m1.unmount()

    const m2 = await mountTable({}, '/suppliers')
    const nameTh2 = m2.host.querySelectorAll('thead th')[0] as HTMLElement
    expect(nameTh2.style.width).toBe('210px')
    m2.unmount()
  })

  it('双击表头列宽拖拽线还原该列默认宽度并更新 localStorage', async () => {
    const m = await mountTable({ tableKey: 'dbl-test' }, '/suppliers')
    const ths = m.host.querySelectorAll('thead th')
    const nameTh = ths[0] as HTMLElement
    const noteTh = ths[1] as HTMLElement

    dragResize(nameTh, 140, 220, 140)
    dragResize(noteTh, 140, 260, 140)
    await nextTick()

    expect(nameTh.style.width).toBe('220px')
    expect(noteTh.style.width).toBe('260px')

    // 双击 name 列拖拽线：仅还原 name，保留 note
    const nameHandle = nameTh.querySelector('[data-test="col-resize"]') as HTMLElement
    nameHandle.dispatchEvent(new MouseEvent('dblclick', { bubbles: true, cancelable: true }))
    await nextTick()

    expect(nameTh.style.width).toBe('')
    expect(noteTh.style.width).toBe('260px')
    expect(findSavedMap('dbl-test')?.value).toEqual({ note: 260 })
    // 仍有自定义列宽，重置按钮保持可见
    expect(m.host.querySelector('[data-test="reset-col-widths"]')).not.toBeNull()

    // 双击 note 列拖拽线：清空最后一列后删除 localStorage 键并隐藏重置按钮
    const noteHandle = noteTh.querySelector('[data-test="col-resize"]') as HTMLElement
    noteHandle.dispatchEvent(new MouseEvent('dblclick', { bubbles: true, cancelable: true }))
    await nextTick()

    expect(noteTh.style.width).toBe('')
    expect(findSavedMap('dbl-test')).toBeNull()
    expect(m.host.querySelector('[data-test="reset-col-widths"]')).toBeNull()
    m.unmount()
  })

  it('点击 TablePager 右侧「重置列宽」一键清空全部自定义列宽并清除 localStorage 键', async () => {
    const m = await mountTable({ tableKey: 'reset-btn-test' }, '/suppliers')
    const ths = m.host.querySelectorAll('thead th')
    const nameTh = ths[0] as HTMLElement
    const noteTh = ths[1] as HTMLElement

    // 初始无自定义列宽时不显示重置按钮
    expect(m.host.querySelector('[data-test="reset-col-widths"]')).toBeNull()

    dragResize(nameTh, 140, 200, 140)
    dragResize(noteTh, 140, 250, 140)
    await nextTick()

    const resetBtn = m.host.querySelector('[data-test="reset-col-widths"]') as HTMLButtonElement
    expect(resetBtn).not.toBeNull()
    expect(resetBtn.textContent?.trim()).toBe('重置列宽')

    resetBtn.click()
    await nextTick()

    expect(nameTh.style.width).toBe('')
    expect(noteTh.style.width).toBe('')
    expect(findSavedMap('reset-btn-test')).toBeNull()
    expect(m.host.querySelector('[data-test="reset-col-widths"]')).toBeNull()
    m.unmount()
  })

  it('localStorage 读写抛出异常（无痕/禁存储）时静默降级不崩溃', async () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('SecurityError')
    })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('QuotaExceededError')
    })
    vi.spyOn(Storage.prototype, 'removeItem').mockImplementation(() => {
      throw new Error('SecurityError')
    })

    const m = await mountTable({ tableKey: 'blocked-storage' }, '/suppliers')
    const nameTh = m.host.querySelectorAll('thead th')[0] as HTMLElement
    dragResize(nameTh, 140, 230, 140)
    await nextTick()
    expect(nameTh.style.width).toBe('230px')

    const resetBtn = m.host.querySelector('[data-test="reset-col-widths"]') as HTMLButtonElement
    expect(resetBtn).not.toBeNull()
    resetBtn.click()
    await nextTick()
    expect(nameTh.style.width).toBe('')
    m.unmount()
  })
})

describe('TablePager 重置列宽按钮契约', () => {
  it('默认隐藏；showResetColWidths=true 时在页脚右侧渲染并触发 resetColWidths 事件', async () => {
    const onReset = vi.fn()
    const host = document.createElement('div')
    document.body.appendChild(host)
    const show = ref(false)
    const app = createApp(defineComponent({
      setup: () => () => h(TablePager as never, {
        total: 20,
        showResetColWidths: show.value,
        onResetColWidths: onReset,
      }),
    }))
    app.mount(host)

    expect(host.querySelector('[data-test="reset-col-widths"]')).toBeNull()

    show.value = true
    await nextTick()
    const btn = host.querySelector('[data-test="reset-col-widths"]') as HTMLButtonElement
    expect(btn).not.toBeNull()
    btn.click()
    expect(onReset).toHaveBeenCalledTimes(1)

    app.unmount()
    host.remove()
  })
})
