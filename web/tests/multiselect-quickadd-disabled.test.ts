// @vitest-environment jsdom
// 样式组件统一刀5: MultiSelect 两处增强的行为钉 —— disabled 候选不可选 (点击/键盘都不落),
// quickAdd 底部新增项把输入交给 act 并在成功后清空输入 (照 OaSelect 语义)。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick, shallowRef, type App } from 'vue'
import MultiSelect from '../src/components/MultiSelect.vue'

const apps: App[] = []

afterEach(() => {
  apps.splice(0).forEach((a) => a.unmount())
  document.body.innerHTML = ''
})

function mountPick(quickAdd?: { text?: string, act: (q: string) => Promise<void> }): {
  el: HTMLElement
  picked: () => string[]
} {
  const picked = shallowRef<string[]>([])
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp({
    render: () => h(MultiSelect, {
      options: [{ v: 'a', t: '甲' }, { v: 'b', t: '乙', disabled: true }],
      modelValue: picked.value,
      quickAdd,
      'onUpdate:modelValue': (v: string[]) => { picked.value = v },
    }),
  })
  app.mount(el)
  apps.push(app)
  return { el, picked: () => picked.value }
}

function popOf(shell: Element | null | undefined): Element | null {
  const id = shell?.getAttribute('aria-controls')
  return (id ? document.getElementById(id) : null) ?? shell?.querySelector('.oa-pop') ?? null
}

function opt(el: HTMLElement, text: string): HTMLElement {
  const pop = popOf(el.querySelector('.ppk')) ?? el
  const found = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.includes(text))
  if (!found) throw new Error(`候选项「${text}」不在场`)
  return found
}

describe('MultiSelect · option disabled / quickAdd (刀5)', () => {
  it('disabled 候选点击不落值, 可选候选正常落值', async () => {
    const { el, picked } = mountPick()
    el.querySelector<HTMLElement>('.ppk')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    opt(el, '乙').dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    expect(picked()).toEqual([])
    opt(el, '甲').dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    expect(picked()).toEqual(['a'])
  })

  it('quickAdd 只在有输入时出, 成功后 act 吃到去空格输入且输入清空', async () => {
    const act = vi.fn(async () => {})
    const { el } = mountPick({ act })
    const inp = el.querySelector<HTMLInputElement>('.ppk-inp')!
    inp.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const ppk = el.querySelector('.ppk')
    expect((popOf(ppk) ?? el).querySelector('.oa-add')).toBeNull()
    inp.value = ' 新项 '
    inp.dispatchEvent(new Event('input'))
    await nextTick()
    ;(popOf(ppk) ?? el).querySelector<HTMLElement>('.oa-add')!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    await Promise.resolve()
    expect(act).toHaveBeenCalledWith('新项')
    expect(inp.value).toBe('')
  })
})