// @vitest-environment jsdom
// OaSearch 落值时机契约 (样式组件统一刀2): 输入防抖 300ms 单源; 回车/失焦/清空立即落值;
// 外部程序改 model 只回显同步, 不反向触发落值。全部按用户动作驱动 (I2: 断言 model 落点, 不碰组件内部 ref)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import OaSearch from '@/components/OaSearch.vue'

/**
 * 仓内无 @vue/test-utils: createApp 挂受控宿主壳 (照 tests/oa-select.test.ts)。
 * modelValue 走宿主 ref + onUpdate 写回并记流水 —— 落值次数与顺序即用户/消费者可见面。
 */
function mountSearch(initial = '', extra: Record<string, unknown> = {}): {
  host: HTMLElement
  picked: ReturnType<typeof ref<string>>
  updates: string[]
  input: () => HTMLInputElement
  type: (v: string) => Promise<void>
  unmount: () => void
} {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const picked = ref(initial)
  const updates: string[] = []
  const Shell = defineComponent(() => () => h(OaSearch, {
    ...extra,
    modelValue: picked.value,
    'onUpdate:modelValue': (v: string) => {
      updates.push(v)
      picked.value = v
    },
  }))
  const app = createApp(Shell)
  app.mount(host)
  const input = (): HTMLInputElement => host.querySelector('input') as HTMLInputElement
  return {
    host,
    picked,
    updates,
    input,
    async type(v: string) {
      input().value = v
      input().dispatchEvent(new Event('input'))
      await nextTick()
    },
    unmount: () => { app.unmount(); host.remove() },
  }
}

describe('OaSearch 落值时机', () => {
  beforeEach(() => { vi.useFakeTimers() })
  afterEach(() => {
    vi.useRealTimers()
    document.body.innerHTML = ''
  })

  it('连续输入 299ms 内只落最后值一次', async () => {
    const m = mountSearch()
    await m.type('a')
    await vi.advanceTimersByTimeAsync(299)
    await m.type('ab')
    await vi.advanceTimersByTimeAsync(299)
    expect(m.updates).toEqual([]) // 未静默满 300ms: 不落中间值
    await vi.advanceTimersByTimeAsync(1)
    expect(m.updates).toEqual(['ab']) // 静默满 300ms: 只落最后值一次
    await vi.advanceTimersByTimeAsync(300)
    expect(m.updates).toEqual(['ab'])
    expect(m.picked.value).toBe('ab')
    m.unmount()
  })

  it('回车立即落值且 pending 取消 (不二次落值)', async () => {
    const m = mountSearch()
    await m.type('abc')
    m.input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await nextTick()
    expect(m.updates).toEqual(['abc'])
    await vi.advanceTimersByTimeAsync(300)
    expect(m.updates).toEqual(['abc'])
    m.unmount()
  })

  it('失焦立即落值', async () => {
    const m = mountSearch()
    await m.type('xy')
    m.input().dispatchEvent(new Event('blur'))
    await nextTick()
    expect(m.updates).toEqual(['xy'])
    await vi.advanceTimersByTimeAsync(300)
    expect(m.updates).toEqual(['xy'])
    m.unmount()
  })

  it('清空立即落空串: 删光与 × 钮都不等 300ms, 且 pending 不复活旧值', async () => {
    const m = mountSearch()
    await m.type('abc')
    await vi.advanceTimersByTimeAsync(300) // 先落一次旧值, 清空才有可落的非空 model
    expect(m.updates).toEqual(['abc'])
    await m.type('abcd') // pending 旧值
    await m.type('') // 原生搜索清除钮/删光同走 input 空串
    expect(m.updates).toEqual(['abc', '']) // 立即落空串, 不等 300ms
    await vi.advanceTimersByTimeAsync(300)
    expect(m.updates).toEqual(['abc', '']) // pending 已取消, 不复活 'abcd'
    m.unmount()

    const c = mountSearch('abc', { clearable: true })
    const clearBtn = c.host.querySelector<HTMLButtonElement>('button[aria-label="清空"]')
    expect(clearBtn).not.toBeNull()
    clearBtn!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(c.updates).toEqual([''])
    expect(c.input().value).toBe('')
    c.unmount()
  })

  it('输入法组词期间不落中间值, 组词结束按防抖落一次; 组词中回车不提交', async () => {
    const m = mountSearch()
    m.input().dispatchEvent(new CompositionEvent('compositionstart'))
    m.input().value = 'zhong'
    m.input().dispatchEvent(new Event('input')) // 组词期 input 被忽略
    await vi.advanceTimersByTimeAsync(300)
    expect(m.updates).toEqual([])
    m.input().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', isComposing: true, bubbles: true }))
    await nextTick()
    expect(m.updates).toEqual([]) // 选词回车不算提交
    m.input().value = '中文'
    m.input().dispatchEvent(new CompositionEvent('compositionend'))
    await vi.advanceTimersByTimeAsync(299)
    expect(m.updates).toEqual([])
    await vi.advanceTimersByTimeAsync(1)
    expect(m.updates).toEqual(['中文'])
    m.unmount()
  })

  it('外部改 model 回显同步且不反向触发落值', async () => {
    const m = mountSearch()
    await m.type('abc') // pending 中
    m.picked.value = '重置词'
    await nextTick()
    expect(m.input().value).toBe('重置词') // 草稿回显同步
    await vi.advanceTimersByTimeAsync(300)
    expect(m.updates).toEqual([]) // pending 已取消, 不落旧草稿

    await m.type('abc')
    await vi.advanceTimersByTimeAsync(300)
    expect(m.updates).toEqual(['abc'])
    m.picked.value = ''
    await nextTick()
    expect(m.input().value).toBe('')
    await vi.advanceTimersByTimeAsync(300)
    expect(m.updates).toEqual(['abc']) // 外部同步不产生落值
    m.unmount()
  })
})