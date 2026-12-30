// @vitest-environment jsdom
// 计薪模板候选区「搜索 + 类别筛选 + 勾选列表」(2026-11-14 薪酬批量能力刀 · 切片 2; 计划档 §3.2 例子表):
// 候选从「+ 项目名」按钮阵换成勾选列表, 候选池 = 启用中的全部项目 (勾选态由 itemIds 决定, 取消勾选后
// 项目仍留在候选区可再勾回 —— 旧写法滤掉已选入的会让它从候选区消失)。搜索认字规则复用
// biz/selectSearch (与全站下拉同一份), 类别筛选经 numOrNull 折 number。已选列的排序/移出与 itemIds 顺序语义不变。
// 仓内无 @vue/test-utils: createApp 挂宿主壳 (payroll-item-modal-reset.test.ts 同款 jsdom 模式)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// mock 在 import 组件之前生效 (vi.mock 提升): 编辑态打开会异步拉详情。按 id 回不同 itemIds (验证换行不串),
// holdNextGet/releaseGet 用来把某一次详情响应扣住 —— 竞态用例要「旧行响应晚于新行响应」才算得出结果
const httpCtl = vi.hoisted(() => {
  const state: { holdNext: boolean, release: (() => void) | null } = { holdNext: false, release: null }
  return {
    holdNextGet(): void { state.holdNext = true },
    /** 被扣住的那次请求若还没到, 返回等待闸; 未扣则 null (立即放行) */
    gate(): Promise<void> | null {
      if (!state.holdNext) return null
      state.holdNext = false
      return new Promise<void>((resolve) => { state.release = resolve })
    },
    releaseGet(): void {
      state.release?.()
      state.release = null
    },
  }
})

vi.mock('@/api/http', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/http')>()
  const DETAIL: Record<string, string[]> = { 9: ['1', '5'], 10: ['3'] }
  return {
    ...actual,
    get: vi.fn(async (path: string) => {
      const gate = httpCtl.gate()
      if (gate) await gate
      const id = new URLSearchParams(path.split('?')[1] ?? '').get('id') ?? ''
      return {
        code: 'OK',
        message: 'ok',
        data: { rows: { id, name: `模板${id}`, itemIds: DETAIL[id] ?? [], createdAt: '' } },
      }
    }),
    post: vi.fn(async () => ({ code: 'OK', message: 'ok', data: {} })),
  }
})

import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import type { Component, Ref } from 'vue'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import PayrollTemplateModal from '@/components/PayrollTemplateModal.vue'
import { vOaTip } from '@/components/oaTip'
import { SAL_ITEMS, type PayrollItemRow, type PayrollTemplateRow } from '@/data/payroll'
import { flushPromises } from './helpers/flushPromises'
import { pickOa } from './helpers/oa-select'

// jsdom 环境下 import.meta.url 不是 file: 协议, 读源码锚走 cwd (payroll-save-zero.test.ts 同款)
const WEB = process.cwd()

/** 项目行夹具 (字段面照 PayrollItemRow; 只给本测用到的值, 其余取缺省) */
function itemRow(id: string, name: string, category: number, extra: Partial<PayrollItemRow> = {}): PayrollItemRow {
  return {
    id, name, category, categoryText: category === 1 ? '应发' : '扣项', isSystem: false,
    includeGross: true, taxable: true, includeNet: true, includeCost: false,
    sortOrder: 0, enabled: true, valueKind: 1, valueKindText: '固定值',
    fixedValueMode: 1, fixedValueModeText: '基准值',
    dayWageBaseItemIds: [], fullAttendanceItemId: '',
    sickPercent: '', seniorityPerYear: '', otHourlyWage: '',
    projectCode: '', unitPrices: [], unitFixed: [],
    rateBaseItemId: '', rate: '', groupRates: [],
    hourWageBaseItemId: '',
    statSourceItemIds: [], statOp: '',
    ...extra,
  }
}

const FIXTURES = (): PayrollItemRow[] => [
  itemRow('1', '基本工资', 1),
  itemRow('2', '岗位津贴', 1),
  itemRow('3', '岗位考核扣款', 2),
  itemRow('4', '迟到扣款', 2),
  itemRow('6', 'KPI奖金', 1),
  itemRow('5', '停用岗位补助', 1, { enabled: false }), // 停用不进候选 (现状语义)
]

interface Host {
  host: HTMLElement
  open: Ref<boolean>
  editRow: Ref<PayrollTemplateRow | null>
  unmount: () => void
}

/** 宿主壳: 组件本体不动, 只当父层用 (open 与 editRow 都由这里驱动) */
function mountModal(editRow: PayrollTemplateRow | null = null): Host {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const open = ref(false)
  const row = ref<PayrollTemplateRow | null>(editRow)
  const Shell = defineComponent(() => () => h(PayrollTemplateModal as Component, {
    open: open.value,
    'onUpdate:open': (v: boolean) => { open.value = v },
    editRow: row.value,
  }))
  const app = createApp(Shell)
  app.directive('oaTip', vOaTip)
  app.mount(host)
  return { host, open, editRow: row, unmount: () => { app.unmount(); host.remove() } }
}

const candRows = (host: HTMLElement): HTMLElement[] =>
  [...host.querySelectorAll<HTMLElement>('[data-test="tpl-candidates"] li')]

/** 行内名称 (候选行与已选行都用 span.flex-1 承载项目名; 徽标是 span.badge 不混进来) */
const rowName = (li: HTMLElement): string => li.querySelector('.flex-1')?.textContent?.trim() ?? ''

const candNames = (host: HTMLElement): string[] => candRows(host).map(rowName)

const selectedNames = (host: HTMLElement): string[] =>
  [...host.querySelectorAll<HTMLElement>('[data-test="tpl-selected"] li')].map(rowName)

async function setSearch(host: HTMLElement, value: string): Promise<void> {
  const inp = host.querySelector<HTMLInputElement>('input[placeholder="搜索项目名称"]')
  expect(inp, '未找到候选区搜索框').toBeTruthy()
  inp!.value = value
  inp!.dispatchEvent(new Event('input'))
  inp!.dispatchEvent(new Event('blur')) // 刀2 起 OaSearch 输入防抖 300ms: 失焦立即落值
  await nextTick()
}

/** 勾/取消勾某个候选行 (复选行是受控的: :checked 由 itemIds 决定, 事件只驱动 toggleItem) */
async function toggle(host: HTMLElement, id: string, checked: boolean): Promise<void> {
  const li = host.querySelector<HTMLElement>(`[data-test="tpl-candidates"] li[data-item-id="${id}"]`)
  expect(li, `候选区没有项目 ${id}`).toBeTruthy()
  const cb = li!.querySelector<HTMLInputElement>('input[type="checkbox"]')
  expect(cb, `项目 ${id} 没有勾选框`).toBeTruthy()
  cb!.checked = checked
  cb!.dispatchEvent(new Event('change'))
  await nextTick()
}

/** 拖拽已选列第 from 行到行高坐标 y 处松手 (jsdom 无布局: rect 按渲染序 mock 成 36px 竖排) */
async function dragRow(host: HTMLElement, from: number, y: number): Promise<void> {
  const rows = [...host.querySelectorAll<HTMLElement>('[data-test="tpl-selected"] li')]
  rows.forEach((li, i) => { li.getBoundingClientRect = () => new DOMRect(0, i * 36, 200, 36) })
  const handle = rows[from]?.querySelector<HTMLElement>('[data-test="drag-handle"]')
  expect(handle, `已选列第 ${from} 行没有拖拽手柄`).toBeTruthy()
  handle!.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, button: 0 }))
  window.dispatchEvent(new PointerEvent('pointerup', { clientY: y }))
  await nextTick()
}

async function openModal(m: Host): Promise<void> {
  m.open.value = true
  await flushPromises()
}

beforeEach(() => {
  SAL_ITEMS.splice(0, SAL_ITEMS.length, ...FIXTURES())
})

afterEach(() => {
  document.body.innerHTML = ''
  SAL_ITEMS.splice(0, SAL_ITEMS.length)
})

describe('PayrollTemplateModal 候选区 — 搜索与类别筛选 (计划档 §3.2)', () => {
  it('搜索「岗位」: 候选只剩名字含「岗位」的启用项 (停用项不进候选)', async () => {
    const m = mountModal()
    await openModal(m)
    expect(candNames(m.host)).toEqual(['基本工资', '岗位津贴', '岗位考核扣款', '迟到扣款', 'KPI奖金'])

    await setSearch(m.host, '岗位')
    expect(candNames(m.host)).toEqual(['岗位津贴', '岗位考核扣款'])
    m.unmount()
  })

  it('搜索不区分大小写 (kpi → KPI奖金)', async () => {
    const m = mountModal()
    await openModal(m)
    await setSearch(m.host, 'kpi')
    expect(candNames(m.host)).toEqual(['KPI奖金'])
    m.unmount()
  })

  it('类别筛选「应发」: 候选只剩应发项', async () => {
    const m = mountModal()
    await openModal(m)
    await pickOa({ element: m.host }, '.oas', '应发')
    expect(candNames(m.host)).toEqual(['基本工资', '岗位津贴', 'KPI奖金'])
    m.unmount()
  })

  it('搜索 + 类别叠加: 「岗位」∩「应发」只剩岗位津贴', async () => {
    const m = mountModal()
    await openModal(m)
    await setSearch(m.host, '岗位')
    await pickOa({ element: m.host }, '.oas', '应发')
    expect(candNames(m.host)).toEqual(['岗位津贴'])
    m.unmount()
  })

  it('空态说真话: 搜索无匹配与「还没有启用中的项目」是两句不同的话', async () => {
    const m = mountModal()
    await openModal(m)
    await setSearch(m.host, '不存在的项目名')
    expect(m.host.textContent).toContain('没有匹配的项目（当前搜索词或类别筛选下无候选）')

    await setSearch(m.host, '')
    SAL_ITEMS.splice(0, SAL_ITEMS.length, ...SAL_ITEMS.map((i) => ({ ...i, enabled: false })))
    await nextTick()
    expect(m.host.textContent).toContain('还没有启用中的工资项目')
    m.unmount()
  })
})

describe('PayrollTemplateModal 候选区 — 勾选语义', () => {
  it('勾选加入已选列; 取消勾选从已选列移出, 其余项目相对顺序不变且可再勾回', async () => {
    const m = mountModal()
    await openModal(m)

    await toggle(m.host, '1', true)
    await toggle(m.host, '2', true)
    await toggle(m.host, '3', true)
    expect(selectedNames(m.host)).toEqual(['基本工资', '岗位津贴', '岗位考核扣款'])

    await toggle(m.host, '2', false)
    expect(selectedNames(m.host)).toEqual(['基本工资', '岗位考核扣款'])
    // 关键: 取消勾选的项目仍在候选区 (旧的 availableItems 会把它过滤掉, 勾不回来)
    expect(candNames(m.host)).toContain('岗位津贴')

    await toggle(m.host, '2', true)
    expect(selectedNames(m.host)).toEqual(['基本工资', '岗位考核扣款', '岗位津贴'])
    m.unmount()
  })

  it('重复勾选已在已选列的项目: 不重复追加', async () => {
    const m = mountModal()
    await openModal(m)
    await toggle(m.host, '1', true)
    await toggle(m.host, '1', true) // 二次勾选 (防御: 事件重复触发)
    expect(selectedNames(m.host)).toEqual(['基本工资'])
    m.unmount()
  })

  it('已选列拖拽换序: 顺序即 itemIds 顺序', async () => {
    const m = mountModal()
    await openModal(m)
    await toggle(m.host, '1', true)
    await toggle(m.host, '2', true)
    await toggle(m.host, '3', true)

    // 行高 36: 拖第 2 行 (岗位津贴) 到首行中点之上 = 首位
    await dragRow(m.host, 1, 10)
    expect(selectedNames(m.host)).toEqual(['岗位津贴', '基本工资', '岗位考核扣款'])

    // 再把它拖到末行中点之下 = 末位
    await dragRow(m.host, 0, 120)
    expect(selectedNames(m.host)).toEqual(['基本工资', '岗位考核扣款', '岗位津贴'])
    m.unmount()
  })

  it('二次打开搜索词/类别筛选归零 (useResetOnOpen 的 factory 一并清)', async () => {
    const m = mountModal()
    await openModal(m)
    await setSearch(m.host, '岗位')
    await pickOa({ element: m.host }, '.oas', '应发')

    m.open.value = false
    await flushPromises()
    await openModal(m)

    const inp = m.host.querySelector<HTMLInputElement>('input[placeholder="搜索项目名称"]')
    expect(inp!.value).toBe('')
    expect(candNames(m.host)).toHaveLength(5) // 类别筛选也回「全部」
    m.unmount()
  })

  it('组件实现锁: 走 useResetOnOpen (旧 watch 已删), 候选池不滤已选入', () => {
    const src = readFileSync(join(WEB, 'src/components/PayrollTemplateModal.vue'), 'utf8')
    expect(src).toContain('useResetOnOpen(open,')
    expect(src).not.toContain('watch(() => props.editRow')
    expect(src).not.toContain('!form.itemIds.includes(i.id)')
    expect(src).toContain("from '@/biz/selectSearch'") // 搜索认字规则复用全站下拉同一份
  })
})

describe('PayrollTemplateModal — 编辑态回填与停用项目 (现状语义不变)', () => {
  it('编辑态: 同步回填行 itemIds, 详情异步返回后以详情为准 (详情含停用项 5)', async () => {
    const m = mountModal({ id: '9', name: '模板X', itemIds: ['1'], createdAt: '' })
    await openModal(m)
    // 详情回包 (mock) 是 ['1','5'] —— 5 是停用项, 已选列照旧显示 (不进候选区)
    expect(selectedNames(m.host)).toEqual(['基本工资', '停用岗位补助'])
    expect(candNames(m.host)).not.toContain('停用岗位补助')
    expect(candNames(m.host)).toHaveLength(5)
    m.unmount()
  })

  it('换行重开: 第二次打开按新行回填, 不残留上一行的已选列', async () => {
    const m = mountModal({ id: '9', name: '模板X', itemIds: ['1'], createdAt: '' })
    await openModal(m)
    expect(selectedNames(m.host)).toEqual(['基本工资', '停用岗位补助'])
    m.open.value = false
    await flushPromises()

    m.editRow.value = { id: '10', name: '模板Y', itemIds: [], createdAt: '' }
    await openModal(m)
    expect(m.host.textContent).toContain('编辑计薪模板')
    expect(m.host.querySelector<HTMLInputElement>('input[placeholder="如 销售提成工资表"]')!.value).toBe('模板Y')
    expect(selectedNames(m.host)).toEqual(['岗位考核扣款']) // 详情 mock id=10 → ['3'], 旧行的 1/5 不残留
    m.unmount()
  })

  it('竞态: 旧行的详情响应晚到, 不覆盖新行的已选列 (reqSeq 守卫)', async () => {
    const m = mountModal({ id: '9', name: '模板X', itemIds: ['1'], createdAt: '' })
    httpCtl.holdNextGet() // 扣住行 9 的详情响应
    await openModal(m)
    expect(selectedNames(m.host)).toEqual(['基本工资']) // 同步回填已生效, 详情还没回

    m.open.value = false
    await flushPromises()
    m.editRow.value = { id: '10', name: '模板Y', itemIds: [], createdAt: '' }
    await openModal(m) // 行 10 的详情立刻回 ['3']
    expect(selectedNames(m.host)).toEqual(['岗位考核扣款'])

    httpCtl.releaseGet() // 行 9 的旧响应现在才到
    await flushPromises()
    expect(selectedNames(m.host)).toEqual(['岗位考核扣款']) // 新行不被旧响应改写
    m.unmount()
  })
})
