// 可编辑格子基建刀 C-1 (2026-11-11) · OaEditableCell 纯编辑单元组件
// 钉组件对使用者承诺的回调契约 (I2 测行为): ① 点格就地 input, 回车/失焦保存走 onSave;
// ② dirty 检查 —— 值没变不发保存; ③ 保存失败回滚显示原值 + 红标 (下次交互清除);
// ④ Esc 取消; ⑤ Tab/回车 emit advance 由宿主定位下一格; ⑥ ▲历史浮层懒加载 (配置即显);
// ⑦ locked 锁态灰只读不进编辑。组件零业务词, number 编辑器交数字、空串原样交出。
// 编辑形态刀 (2026-11-29) 补: 失焦一律退出编辑态 (没改值不发保存)、编辑中再进不重置草稿、
// 回车不改值即退出、多格粘贴拦截并回调 (单值不拦截)、拦截时落点格草稿丢弃不保存。
// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import type { Component } from 'vue'
import OaEditableCell from '@/components/OaEditableCell.vue'
import type { OaCellHistoryItem } from '@/components/OaEditableCell.vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

interface CellProps {
  value: string | number
  type?: 'number' | 'text'
  locked?: boolean
  historyLoader?: () => Promise<OaCellHistoryItem[]>
  onSave?: (v: string | number) => Promise<void>
  /** C-2: 覆盖贴片标记 + 恢复回调 */
  marked?: boolean
  onRevert?: () => Promise<void>
  /** 编辑形态刀: 多格粘贴入口 */
  pasteBlock?: (text: string) => void
}

/** 仓内无 @vue/test-utils: createApp 挂宿主壳 (oa-table.test.ts 同款 jsdom 模式)。
 *  壳持有 value ref 回灌 (页面 onSave 负责行内回灌的受控语义); 缺省 onSave = 记录 + 回灌。 */
function mountCell(
  props: CellProps,
  lockRef?: ReturnType<typeof ref<boolean>>,
): {
    host: HTMLElement
    value: ReturnType<typeof ref<string | number>>
    saves: (string | number)[]
    advances: number[]
    unmount: () => void
  } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const value = ref<string | number>(props.value)
  const saves: (string | number)[] = []
  const advances: number[] = []
  const Shell = defineComponent(() => {
    return () => h(OaEditableCell as Component, {
      value: value.value,
      type: props.type,
      locked: lockRef ? lockRef.value : props.locked,
      historyLoader: props.historyLoader,
      marked: props.marked,
      onRevert: props.onRevert,
      pasteBlock: props.pasteBlock,
      onSave: props.onSave ?? (async (v: string | number) => {
        saves.push(v)
        value.value = v
      }),
      onAdvance: (dir: 1 | -1) => { advances.push(dir) },
    })
  })
  const app = createApp(Shell)
  app.mount(host)
  return { host, value, saves, advances, unmount: () => app.unmount() }
}

const cellOf = (host: HTMLElement): HTMLElement => host.querySelector<HTMLElement>('.oa-ecell')!
const flush = async (): Promise<void> => {
  await Promise.resolve()
  await nextTick()
  await nextTick()
}

describe('OaEditableCell 态机与保存', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('点格进编辑出 input 并带原值; 输入回车保存走 onSave 并回显新值', async () => {
    const m = mountCell({ value: '100' })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    expect(input.value).toBe('100')
    input.value = '120'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flush()
    expect(m.saves).toEqual(['120'])
    expect(m.host.querySelector('input')).toBeNull()
    expect(m.host.textContent).toContain('120') // 宿主回灌后显示新值
    m.unmount()
  })

  it('dirty 检查: 进编辑不改值就失焦, 退出编辑态且 onSave 不发; 改了才发', async () => {
    const m = mountCell({ value: '100' })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    input.dispatchEvent(new FocusEvent('blur'))
    await flush()
    expect(m.saves).toEqual([])
    expect(m.host.querySelector('input')).toBeNull() // 失焦一律退出编辑态 (D1)
    cellOf(m.host).click() // 失焦退出后重新点格进编辑再改值
    await nextTick()
    const input2 = m.host.querySelector<HTMLInputElement>('input')!
    input2.value = '120'
    input2.dispatchEvent(new Event('input'))
    input2.dispatchEvent(new FocusEvent('blur'))
    await flush()
    expect(m.saves).toEqual(['120'])
    m.unmount()
  })

  it('编辑中再点输入框: 冒泡到根节点不重置草稿', async () => {
    const m = mountCell({ value: '100' })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    input.value = '120'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new MouseEvent('click', { bubbles: true })) // 冒泡到 .oa-ecell 根
    await nextTick()
    expect(m.host.querySelector<HTMLInputElement>('input')!.value).toBe('120')
    input.dispatchEvent(new FocusEvent('blur'))
    await flush()
    expect(m.saves).toEqual(['120'])
    m.unmount()
  })

  it('Esc 取消: 回显原值, onSave 不发', async () => {
    const m = mountCell({ value: '100' })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    input.value = '120'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await nextTick()
    expect(m.host.querySelector('input')).toBeNull()
    expect(m.host.textContent).toContain('100')
    expect(m.saves).toEqual([])
    m.unmount()
  })

  it('number 编辑器: input type=number, onSave 交数字; 清空交空串原样', async () => {
    const m = mountCell({ value: 100, type: 'number' })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    expect(input.type).toBe('number')
    input.value = '120.5'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flush()
    expect(m.saves).toEqual([120.5])
    cellOf(m.host).click()
    await nextTick()
    const inp2 = m.host.querySelector<HTMLInputElement>('input')!
    inp2.value = ''
    inp2.dispatchEvent(new Event('input'))
    inp2.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flush()
    expect(m.saves).toEqual([120.5, ''])
    m.unmount()
  })

  it('Tab/回车 emit advance; Shift+Tab 为 -1; dirty 时先发起保存再 advance', async () => {
    const m = mountCell({ value: '1' })
    cellOf(m.host).click()
    await nextTick()
    let input = m.host.querySelector<HTMLInputElement>('input')!
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flush()
    expect(m.advances).toEqual([1])
    expect(m.saves).toEqual([]) // 没改不保存, 但 advance 照发 (跳格不等值变)
    expect(m.host.querySelector('input')).toBeNull() // 回车不改值同样退出编辑态

    cellOf(m.host).click()
    await nextTick()
    input = m.host.querySelector<HTMLInputElement>('input')!
    input.value = '2'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab' }))
    await flush()
    expect(m.advances).toEqual([1, 1])
    expect(m.saves).toEqual(['2'])

    cellOf(m.host).click()
    await nextTick()
    input = m.host.querySelector<HTMLInputElement>('input')!
    input.value = '3'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true }))
    await flush()
    expect(m.advances).toEqual([1, 1, -1])
    expect(m.saves).toEqual(['2', '3'])
    m.unmount()
  })
})

describe('OaEditableCell 失败回滚与红态', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('保存失败: 回滚显示原值 + 红标; 下次点击进编辑红标清除', async () => {
    const m = mountCell({ value: '100', onSave: async () => { throw new Error('保存被拒') } })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    input.value = '120'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flush()
    expect(m.host.textContent).toContain('100') // 回滚原值
    expect(cellOf(m.host).className).toContain('fail')
    cellOf(m.host).click() // 下次交互清除红
    await nextTick()
    expect(cellOf(m.host).className).not.toContain('fail')
    m.unmount()
  })

  it('红态随宿主值更新清除 (失败后他处回灌同格)', async () => {
    const m = mountCell({ value: '100', onSave: async () => { throw new Error('拒') } })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    input.value = '120'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flush()
    expect(cellOf(m.host).className).toContain('fail')
    m.value.value = '99'
    await nextTick()
    expect(cellOf(m.host).className).not.toContain('fail')
    m.unmount()
  })

  it('保存中防重入: input 禁用, 点击不重进编辑; 成功后恢复', async () => {
    let resolveSave!: () => void
    const pending = new Promise<void>((r) => { resolveSave = r })
    const m = mountCell({ value: '1', onSave: () => pending })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    input.value = '2'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await nextTick()
    const savingInput = m.host.querySelector<HTMLInputElement>('input')!
    expect(savingInput.disabled).toBe(true)
    m.host.querySelector<HTMLElement>('.oa-ecell')!.click() // saving 中点击不重置
    await nextTick()
    expect(m.host.querySelector<HTMLInputElement>('input')!.disabled).toBe(true)
    resolveSave()
    await flush()
    expect(m.host.querySelector('input')).toBeNull()
    m.unmount()
  })
})

describe('OaEditableCell ▲历史浮层 (懒加载, 轻浮层)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('未配 historyLoader 无 ▲', () => {
    const m = mountCell({ value: '1' })
    expect(m.host.querySelector('[aria-label="修改历史"]')).toBeNull()
    m.unmount()
  })

  it('配置即显 ▲; 点开懒加载渲染条目; 再开重拉 (打开即取数)', async () => {
    const loader = vi.fn(async (): Promise<OaCellHistoryItem[]> => [
      { time: '11-11 10:00', text: '100 → 120' },
    ])
    const m = mountCell({ value: '120', historyLoader: loader })
    expect(m.host.querySelector('[aria-label="修改历史"]')).not.toBeNull()
    m.host.querySelector<HTMLButtonElement>('[aria-label="修改历史"]')!.click()
    await flush()
    expect(loader).toHaveBeenCalledTimes(1)
    expect(m.host.textContent).toContain('11-11 10:00')
    expect(m.host.textContent).toContain('100 → 120')
    m.host.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    expect(m.host.textContent).not.toContain('100 → 120') // Esc 关浮层
    m.host.querySelector<HTMLButtonElement>('[aria-label="修改历史"]')!.click()
    await flush()
    expect(loader).toHaveBeenCalledTimes(2) // 再开重拉, 不吃旧缓存
    m.unmount()
  })

  it('loader 失败浮层显错误文案; 空历史显「暂无修改记录」', async () => {
    const m = mountCell({ value: '1', historyLoader: async () => { throw new Error('历史加载失败') } })
    m.host.querySelector<HTMLButtonElement>('[aria-label="修改历史"]')!.click()
    await flush()
    expect(m.host.textContent).toContain('历史加载失败')
    m.unmount()
    const empty = mountCell({ value: '1', historyLoader: async () => [] })
    empty.host.querySelector<HTMLButtonElement>('[aria-label="修改历史"]')!.click()
    await flush()
    expect(empty.host.textContent).toContain('暂无修改记录')
    empty.unmount()
  })
})

describe('OaEditableCell 锁态', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('locked: 灰显只读, 点击不进编辑', async () => {
    const m = mountCell({ value: '100', locked: true })
    cellOf(m.host).click()
    await nextTick()
    expect(m.host.querySelector('input')).toBeNull()
    expect(cellOf(m.host).className).toContain('locked')
    m.unmount()
  })

  it('locked 格 ▲ 历史仍可查 (锁只锁编辑不锁留痕)', async () => {
    const loader = vi.fn(async (): Promise<OaCellHistoryItem[]> => [{ time: 't', text: '1 → 2' }])
    const m = mountCell({ value: '2', locked: true, historyLoader: loader })
    m.host.querySelector<HTMLButtonElement>('[aria-label="修改历史"]')!.click()
    await flush()
    expect(loader).toHaveBeenCalledTimes(1)
    expect(m.host.textContent).toContain('1 → 2')
    m.unmount()
  })

  it('locked 变真: 编辑中立刻回 idle (切查看锁格联动)', async () => {
    const lock = ref(false)
    const m = mountCell({ value: '100' }, lock)
    cellOf(m.host).click()
    await nextTick()
    expect(m.host.querySelector('input')).not.toBeNull()
    lock.value = true
    await nextTick()
    expect(m.host.querySelector('input')).toBeNull()
    expect(m.saves).toEqual([])
    m.unmount()
  })
})

describe('OaEditableCell 覆盖贴片格 (C-2: marked 徽标 + ↺ 恢复)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  function revertBtnOf(host: HTMLElement): HTMLButtonElement | null {
    return host.querySelector<HTMLButtonElement>('[aria-label="恢复原值"]')
  }

  it('marked 染色标记 (贴片徽标); 未 marked 无标记', async () => {
    const plain = mountCell({ value: '100' })
    expect(cellOf(plain.host).className).not.toContain('marked')
    plain.unmount()
    const marked = mountCell({ value: '100', marked: true })
    expect(cellOf(marked.host).className).toContain('marked')
    marked.unmount()
  })

  it('marked + onRevert 显 ↺ 恢复钮, 点击走 onRevert 且不进编辑', async () => {
    const reverts: number[] = []
    const m = mountCell({ value: '120', marked: true, onRevert: async () => { reverts.push(1) } })
    const btn = revertBtnOf(m.host)
    expect(btn).not.toBeNull()
    btn!.click()
    await flush()
    expect(reverts).toEqual([1])
    expect(m.host.querySelector('input')).toBeNull() // 点恢复不进编辑态
    m.unmount()
  })

  it('非贴片格或未配 onRevert 不出恢复钮', () => {
    const noMark = mountCell({ value: '1', onRevert: async () => {} })
    expect(revertBtnOf(noMark.host)).toBeNull()
    noMark.unmount()
    const noFn = mountCell({ value: '1', marked: true })
    expect(revertBtnOf(noFn.host)).toBeNull()
    noFn.unmount()
  })

  it('locked 贴片格不出恢复钮 (写动作随锁走 SAL-1043, ▲ 留痕仍可查)', async () => {
    const loader = vi.fn(async (): Promise<OaCellHistoryItem[]> => [{ time: 't', text: '1 → 2' }])
    const m = mountCell({ value: '120', marked: true, locked: true, onRevert: async () => {}, historyLoader: loader })
    expect(revertBtnOf(m.host)).toBeNull()
    expect(m.host.querySelector('[aria-label="修改历史"]')).not.toBeNull()
    m.unmount()
  })
})

describe('OaEditableCell 多格粘贴 (编辑形态刀: 只拦块, 单值照常进输入框)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  /** jsdom 无 ClipboardEvent: 假事件对象带 clipboardData.getData */
  function pasteEvent(text: string): Event {
    const e = new Event('paste', { bubbles: true, cancelable: true })
    Object.defineProperty(e, 'clipboardData', { value: { getData: (): string => text } })
    return e
  }

  it('单值粘贴不拦截 (末尾换行去掉后无 tab/换行), 回调不发', async () => {
    const cb = vi.fn()
    const m = mountCell({ value: '100', pasteBlock: cb })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    const e = pasteEvent('120\n')
    input.dispatchEvent(e)
    await flush()
    expect(e.defaultPrevented).toBe(false)
    expect(cb).not.toHaveBeenCalled()
    expect(m.host.querySelector('input')).not.toBeNull()
    m.unmount()
  })

  it('多格粘贴拦截并回调原文, 格子退出编辑态', async () => {
    const cb = vi.fn()
    const m = mountCell({ value: '100', pasteBlock: cb })
    cellOf(m.host).click()
    await nextTick()
    const e = pasteEvent('120\t130\n140\t150\n')
    m.host.querySelector<HTMLInputElement>('input')!.dispatchEvent(e)
    await flush()
    expect(e.defaultPrevented).toBe(true)
    expect(cb).toHaveBeenCalledWith('120\t130\n140\t150')
    expect(m.host.querySelector('input')).toBeNull()
    m.unmount()
  })

  it('拦截时落点格未保存草稿丢弃, 不自动保存', async () => {
    const cb = vi.fn()
    const m = mountCell({ value: '100', pasteBlock: cb })
    cellOf(m.host).click()
    await nextTick()
    const input = m.host.querySelector<HTMLInputElement>('input')!
    input.value = '999'
    input.dispatchEvent(new Event('input'))
    input.dispatchEvent(pasteEvent('1\t2'))
    await flush()
    expect(m.saves).toEqual([])
    expect(cb).toHaveBeenCalledTimes(1)
    m.unmount()
  })
})
