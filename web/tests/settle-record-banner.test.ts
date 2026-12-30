// @vitest-environment jsdom
import { createApp, h, nextTick, ref, type App } from 'vue'
import { afterEach, describe, expect, it } from 'vitest'
import SettleRecordBanner from '@/components/SettleRecordBanner.vue'
import type { SettleApply } from '@/data/settles'

function mkApply(id: string): SettleApply {
  return { id } as SettleApply
}

function mountBanner(initial: SettleApply[], unit?: '张' | '条') {
  const rows = ref(initial)
  const opened: string[] = []
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app: App = createApp({
    render: () => h(SettleRecordBanner, {
      rows: rows.value,
      unit,
      onOpen: (id: string) => { opened.push(id) },
    }),
  })
  app.mount(el)
  return {
    el,
    rows,
    opened,
    unmount: () => {
      app.unmount()
      el.remove()
    },
  }
}

describe('SettleRecordBanner 折叠压缩', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('空列表不渲染提示条', () => {
    const m = mountBanner([])
    expect(m.el.querySelector('[role="alert"]')).toBeNull()
    m.unmount()
  })

  it('不超过 3 张时直接全列，不显示展开按钮或「等共」', () => {
    const m = mountBanner([mkApply('SA-2612-001'), mkApply('SA-2612-002'), mkApply('SA-2612-003')])
    const text = m.el.textContent ?? ''
    expect(text).toContain('有 3 张结算申请等待你处理')
    for (const id of ['SA-2612-001', 'SA-2612-002', 'SA-2612-003']) expect(text).toContain(id)
    expect(text).not.toContain('等共')
    expect(text).not.toContain('展开全部')
    expect(text).not.toContain('收起')
    m.unmount()
  })

  it('超过 3 张时默认只列前 3 个单号与「等共 N 张」，支持展开全部与收起', async () => {
    const ids = ['SA-2612-001', 'SA-2612-002', 'SA-2612-003', 'SA-2612-004', 'SA-2612-005']
    const m = mountBanner(ids.map(mkApply))
    const collapsed = m.el.textContent ?? ''
    expect(collapsed).toContain('有 5 张结算申请等待你处理')
    for (const id of ids.slice(0, 3)) expect(collapsed).toContain(id)
    for (const id of ids.slice(3)) expect(collapsed).not.toContain(id)
    expect(collapsed).toContain('等共 5 张')

    const toggle = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '展开全部')
    expect(toggle).toBeTruthy()
    toggle!.click()
    await nextTick()

    const expanded = m.el.textContent ?? ''
    for (const id of ids) expect(expanded).toContain(id)
    expect(expanded).not.toContain('等共')
    const collapseBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '收起')
    expect(collapseBtn).toBeTruthy()

    const id4Btn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'SA-2612-004')
    id4Btn!.click()
    expect(m.opened).toEqual(['SA-2612-004'])

    collapseBtn!.click()
    await nextTick()
    expect(m.el.textContent).not.toContain('SA-2612-004')
    expect(m.el.textContent).toContain('等共 5 张')
    m.unmount()
  })

  it('支持指定量词「条」（项目详情内嵌复用口径）', () => {
    const ids = ['SA-2612-001', 'SA-2612-002', 'SA-2612-003', 'SA-2612-004']
    const m = mountBanner(ids.map(mkApply), '条')
    const text = m.el.textContent ?? ''
    expect(text).toContain('有 4 条结算申请等待你处理')
    expect(text).toContain('等共 4 条')
    m.unmount()
  })

  it('列表从超过 3 条缩减至不超过 3 条后，自动回到全列且不留展开/收起按钮', async () => {
    const ids = ['SA-2612-001', 'SA-2612-002', 'SA-2612-003', 'SA-2612-004']
    const m = mountBanner(ids.map(mkApply))
    const toggle = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '展开全部')
    toggle!.click()
    await nextTick()
    m.rows.value = ids.slice(0, 2).map(mkApply)
    await nextTick()
    expect(m.el.textContent).not.toContain('展开全部')
    expect(m.el.textContent).not.toContain('收起')
    expect(m.el.textContent).not.toContain('等共')
    m.unmount()
  })
})
