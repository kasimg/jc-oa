// @vitest-environment jsdom
// 工资项目弹窗「打开即重置」行为测试 (2026-11-13 薪酬修毛病刀, 计划档 §3.3 例子表第一/二/三行):
// 旧实现 `watch(() => props.editRow, …, { immediate: true })` 只跟 props 引用变化 —— 父层点「新建」恒传
// null, 第二次点新建引用没变 watch 不触发, 上次填了一半的表单原样残留。现改为 `useResetOnOpen(open, factory)`:
// 每次 open false→true 抹回初值, 编辑态再按 props.editRow 回填。
// 仓内无 @vue/test-utils: createApp 挂宿主壳 (render.test.ts / oa-select.test.ts 同款 jsdom 模式)。
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/http')>()
  // 弹窗打开兜的域换水 (项目/薪资组候选) 一律给空集: 本测只看表单值, 不看候选项
  return {
    ...actual,
    get: vi.fn(async () => ({ code: 'OK', message: 'ok', data: { rows: [] } })),
    post: vi.fn(async () => ({ code: 'OK', message: 'ok', data: {} })),
  }
})

import { createApp, defineComponent, h, nextTick, reactive, ref } from 'vue'
import type { Component, Ref } from 'vue'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import PayrollItemModal from '@/components/PayrollItemModal.vue'
import { type PayrollItemForm, type PayrollItemRow } from '@/data/payroll'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { oaSelectedOf, pickOa } from './helpers/oa-select'
import { flushPromises } from './helpers/flushPromises'

// jsdom 环境下 import.meta.url 不是 file: 协议, 读源码锚走 cwd (payroll-save-zero.test.ts 同款)
const WEB = process.cwd()

interface Host {
  host: HTMLElement
  open: Ref<boolean>
  editRow: Ref<PayrollItemRow | null>
  unmount: () => void
}

/** 宿主壳: 组件本体不动, 只当父层用 (open 双向 + editRow 换行都由这里驱动) */
function mountModal(): Host {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const open = ref(false)
  const editRow = ref<PayrollItemRow | null>(null)
  const Shell = defineComponent(() => () => h(PayrollItemModal as Component, {
    open: open.value,
    'onUpdate:open': (v: boolean) => { open.value = v },
    editRow: editRow.value,
  }))
  const app = createApp(Shell)
  app.mount(host)
  return { host, open, editRow, unmount: () => { app.unmount(); host.remove() } }
}

/** 项目名称输入框 (模板里唯一带这个 placeholder 的原生 input) */
function nameInput(host: HTMLElement): HTMLInputElement {
  return host.querySelector<HTMLInputElement>('input[placeholder="如 岗位津贴"]')!
}

async function typeName(host: HTMLElement, value: string): Promise<void> {
  const inp = nameInput(host)
  inp.value = value
  inp.dispatchEvent(new Event('input'))
  await nextTick()
}

/** 点页脚「取消」(Drawer 的关闭路径: open 置 false) */
async function cancel(host: HTMLElement): Promise<void> {
  const btn = [...host.querySelectorAll('button')].find((b) => b.textContent?.trim() === '取消')
  expect(btn, '未找到「取消」按钮').toBeTruthy()
  btn!.click()
  await flushPromises()
}

/** 计算类型下拉是弹窗里第一个 OaSelect, 选中词面即当前类型 */
const kindLabel = (host: HTMLElement): string => oaSelectedOf({ element: host }, '.oas')

/** 编辑行夹具 (字段面照 PayrollItemRow; 只给本测用到的值, 其余取初值) */
function rowOf(id: string, name: string, extra: Partial<PayrollItemRow> = {}): PayrollItemRow {
  return {
    id, name, category: 1, categoryText: '应发', isSystem: false,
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

afterEach(() => {
  document.body.innerHTML = ''
})

describe('PayrollItemModal 打开即重置 (计划档 §3.3 例子表)', () => {
  it('新建 → 填名字和类型 → 取消 → 再点新建 = 空白', async () => {
    const m = mountModal()
    m.open.value = true
    await flushPromises()
    await typeName(m.host, '岗位津贴')
    await pickOa({ element: m.host }, '.oas', '工龄工资')
    expect(nameInput(m.host).value).toBe('岗位津贴')
    expect(kindLabel(m.host)).toBe('工龄工资')

    await cancel(m.host)
    expect(m.open.value).toBe(false)

    m.open.value = true
    await flushPromises()
    expect(m.host.textContent).toContain('新建工资项目') // editRow 为 null → 标题回新建
    expect(nameInput(m.host).value).toBe('') // 第二行的关键: 名字不残留
    expect(kindLabel(m.host)).toBe('固定值') // 类型也回初值
    m.unmount()
  })

  it('新建 → 填一半 → 关 → 再开 = 空白 (不做草稿保留)', async () => {
    const m = mountModal()
    m.open.value = true
    await flushPromises()
    await typeName(m.host, '半截草稿')
    m.open.value = false // 直接关 (× / 遮罩外任何路径最终都是 open→false)
    await flushPromises()

    m.open.value = true
    await flushPromises()
    expect(nameInput(m.host).value).toBe('')
    m.unmount()
  })

  it('编辑 A → 关 → 编辑 B = 显示 B, 不残留 A', async () => {
    const m = mountModal()
    m.editRow.value = rowOf('1', '项目A')
    m.open.value = true
    await flushPromises()
    expect(nameInput(m.host).value).toBe('项目A')
    expect(m.host.textContent).toContain('编辑工资项目')

    await cancel(m.host)
    m.editRow.value = rowOf('2', '项目B')
    m.open.value = true
    await flushPromises()
    expect(nameInput(m.host).value).toBe('项目B')
    m.unmount()
  })

  it('编辑 A 改一半 → 关 → 再点新建 = 空白 (editRow 回 null 也不残留)', async () => {
    const m = mountModal()
    m.editRow.value = rowOf('1', '项目A')
    m.open.value = true
    await flushPromises()
    await typeName(m.host, 'A 改了一半')

    await cancel(m.host)
    m.editRow.value = null
    m.open.value = true
    await flushPromises()
    expect(nameInput(m.host).value).toBe('')
    expect(m.host.textContent).toContain('新建工资项目')
    m.unmount()
  })
})

describe('固定值归类开关 (V281 · 基准值/每月手填)', () => {
  const radios = (host: HTMLElement): HTMLInputElement[] =>
    [...host.querySelectorAll<HTMLInputElement>('input[type=radio]')]

  it('新建默认基准值; 编辑回填 2; 切走固定值再切回 = 静默归基准值', async () => {
    const m = mountModal()
    m.open.value = true
    await flushPromises()
    expect(radios(m.host)[0]?.checked).toBe(true) // 新建默认 1 (基准值)
    expect(radios(m.host)[1]?.checked).toBe(false)

    m.open.value = false
    await flushPromises()
    m.editRow.value = rowOf('1', '项目A', { fixedValueMode: 2 })
    m.open.value = true
    await flushPromises()
    expect(radios(m.host)[1]?.checked).toBe(true) // 编辑回填 2 (每月手填)

    await pickOa({ element: m.host }, '.oas', '工龄工资') // 非固定值: 归类段收起
    await nextTick()
    await pickOa({ element: m.host }, '.oas', '固定值')
    await nextTick()
    expect(radios(m.host)[0]?.checked).toBe(true) // 切走时已归 1, 不留残值 2
    expect(radios(m.host)[1]?.checked).toBe(false)
    m.unmount()
  })
})

describe('嵌套数组/对象的二次打开清空 (深拷, 不残留上一单加的行)', () => {
  it('useResetOnOpen + reactive 表单: 加过的单位行/组覆写二次打开归零', async () => {
    const open = ref(false)
    // 与组件 emptyForm() 同形状的初值 (只做本测断言基准; 组件本体用真工厂)
    const blank = (): PayrollItemForm => ({
      id: '', name: '', category: 1,
      includeGross: true, taxable: true, includeNet: true, includeCost: false, sortOrder: 0,
      valueKind: 1, fixedValueMode: 1, dayWageBaseItemIds: [], fullAttendanceItemId: '',
      sickPercent: '', seniorityPerYear: '', otHourlyWage: '',
      projectCode: '', unitPrices: [], unitFixed: [],
      rateBaseItemId: '', rate: '', groupRates: [],
      hourWageBaseItemId: '',
      statSourceItemIds: [], statOp: '',
    })
    const form = reactive<PayrollItemForm>(blank())
    useResetOnOpen(open, () => Object.assign(form, blank()))

    open.value = true
    await nextTick()
    form.name = '填了一半'
    form.dayWageBaseItemIds.push('11')
    form.unitPrices.push({ unit: '天', price: '100' })
    form.groupRates.push({ groupId: 'g1', rate: '0.08' })

    open.value = false
    await nextTick()
    open.value = true // 保存成功自动关闭后再次打开也走这条路径
    await nextTick()
    expect(form).toEqual(blank()) // 嵌套件全部回空, 不是「只清了标量」
    expect(form.unitPrices).toEqual([])
    expect(form.groupRates).toEqual([])
  })

  it('组件实现锁: 走 useResetOnOpen + 每次新造的 emptyForm(), 不是共享常量也不是旧 watch', () => {
    const src = readFileSync(join(WEB, 'src/components/PayrollItemModal.vue'), 'utf8')
    expect(src).toContain('useResetOnOpen(open,')
    expect(src).toContain('Object.assign(form, emptyForm())') // 工厂逐次调用 = 嵌套件新拷
    expect(src).not.toContain('Object.assign(form, EMPTY)') // 共享常量 = 浅拷老坑
    expect(src).not.toContain('watch(() => props.editRow') // 旧实现: 同引用不触发, 二次打开残留
  })
})
