// @vitest-environment jsdom
// 催促弹窗的渲染契约 (diff-R13 §6 44, F85)：说明按有无牵连等待两副预填；渠道恒为站内消息, 弹窗不给选。
// 2026-11-07 起催办真发站内信: 预览 = 服务端组装的原文 (data/settles urgePreview, 与实发同一组装函数),
// 弹窗只展示不拼; 说明停顿后重取, 预览对上当前说明才放行「确定」, 并把看过的预览随 save 带走对账。
import { createApp, h, nextTick } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const preview = vi.hoisted(() => vi.fn())
vi.mock('@/data/settles', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/data/settles')>()),
  urgePreview: preview,
}))

import SettleUrgeModal from '@/components/SettleUrgeModal.vue'
import type { SettleApply, UrgeMessage, UrgeRow } from '@/data/settles'

/** 假服务端: 按传入说明组装 (真实组装在后端, 这里只模拟「回什么就展示什么」) */
const serverMsg = (note: string): UrgeMessage => ({
  note, title: '结算申请催办：2026-12', body: `周敏 催你尽快完成 2026-12 的结算申请：还有 1 张未完成（成都云标）。${note}`,
})

function mkRow(p: Partial<UrgeRow> & { pm: string }): UrgeRow {
  const a = { id: 'SA-T-001', sup: 'S001', state: '审批中' } as SettleApply
  return { undone: [a], total: 3, heldSups: [], ...p } as UrgeRow
}

function mount(row: UrgeRow | null, error?: string): {
  el: HTMLDivElement,
  saved: Array<{ note: string, preview: UrgeMessage | null }>,
  text: () => string,
  errLine: () => string,
  previewText: () => string,
  okBtn: () => HTMLButtonElement,
  typeNote: (v: string) => Promise<void>,
} {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const saved: Array<{ note: string, preview: UrgeMessage | null }> = []
  const app = createApp({
    render: () => h(SettleUrgeModal, {
      row,
      month: '2026-12',
      error,
      onSave: (note: string, p: UrgeMessage | null) => saved.push({ note, preview: p }),
    }),
  })
  app.mount(el)
  return {
    el,
    saved,
    text: () => el.textContent ?? '',
    errLine: () => el.querySelector('.text-danger')?.textContent?.trim() ?? '',
    previewText: () => el.querySelector('[data-test="urge-preview"]')?.textContent?.replace(/\s+/g, ' ').trim() ?? '',
    okBtn: () => [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '确定')!,
    async typeNote(v: string) {
      const ta = el.querySelector('textarea') as HTMLTextAreaElement
      ta.value = v
      ta.dispatchEvent(new Event('input'))
      await nextTick()
    },
  }
}

/** 推进去抖并等预览请求落地 */
async function settle(ms = 0): Promise<void> {
  await vi.advanceTimersByTimeAsync(ms)
  await nextTick()
  await nextTick()
}

describe('SettleUrgeModal 催促弹窗', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    preview.mockReset()
    preview.mockImplementation(async (_r: UrgeRow, _m: string, note: string) => serverMsg(note.trim()))
  })
  afterEach(() => {
    vi.useRealTimers()
  })

  it('标题点明催谁，副题点明哪个月几张；底部只有取消 / 确定；不给选渠道', async () => {
    const m = mount(mkRow({ pm: '白慧娟' }))
    await settle()
    expect(m.text()).toContain('催促 白慧娟')
    expect(m.text()).toContain('2026-12 · 未完成 1 张')
    expect([...m.el.querySelectorAll('button')].map((b) => b.textContent?.trim())).toEqual(expect.arrayContaining(['取消', '确定']))
    expect(m.el.querySelector('.oas')).toBeNull()
    expect(m.text()).not.toContain('外部渠道')
    expect(m.text()).not.toContain('企业微信')
  })
  it('没选中行就不渲染弹窗（看板页签没开时不留一层遮罩）, 也不去取预览', async () => {
    const m = mount(null)
    await settle()
    expect(m.el.querySelector('textarea')).toBeNull()
    expect(preview).not.toHaveBeenCalled()
  })
  it('说明预填两副口径：有牵连等待点名在等的供应商，没有就一句「请尽快完成本月结算申请」', async () => {
    const held = mount(mkRow({ pm: '白慧娟', heldSups: ['成都云标'] }))
    await settle()
    expect((held.el.querySelector('textarea') as HTMLTextAreaElement).value).toBe('成都云标 的结算单生成正在等待你的申请完成')
    const plain = mount(mkRow({ pm: '白慧娟' }))
    await settle()
    expect((plain.el.querySelector('textarea') as HTMLTextAreaElement).value).toBe('请尽快完成本月结算申请')
  })
  it('预览 = 服务端组装原文, 一字不差展示 (前端不拼正文); 开弹窗立即取一次', async () => {
    const m = mount(mkRow({ pm: '白慧娟' }))
    await settle()
    expect(preview).toHaveBeenCalledTimes(1)
    const want = serverMsg('请尽快完成本月结算申请')
    expect(m.previewText()).toContain('发给 白慧娟 的站内消息')
    expect(m.el.querySelector('[data-test="urge-preview-title"]')?.textContent?.trim()).toBe(want.title)
    expect(m.el.querySelector('[data-test="urge-preview-body"]')?.textContent?.trim()).toBe(want.body)
  })
  it('改说明: 停顿后重取预览; 取回前「确定」置灰, 取回后放行并把看过的预览随 save 带走', async () => {
    const m = mount(mkRow({ pm: '白慧娟' }))
    await settle()
    await m.typeNote('这个月务必结完。')
    expect(m.okBtn().disabled).toBe(true) // 预览还是旧说明的, 不许发
    await settle(400)
    expect(preview).toHaveBeenCalledTimes(2)
    expect(m.previewText()).toContain('这个月务必结完。')
    expect(m.okBtn().disabled).toBe(false)
    m.okBtn().click()
    await nextTick()
    expect(m.saved).toEqual([{ note: '这个月务必结完。', preview: serverMsg('这个月务必结完。') }])
  })
  it('预览被拒 (如当月没东西可催): 拒因在弹窗里说, 「确定」置灰', async () => {
    preview.mockRejectedValue(new Error('白慧娟 在 2026-12 没有未完成的结算申请，不用催办'))
    const m = mount(mkRow({ pm: '白慧娟' }))
    await settle()
    expect(m.errLine()).toBe('白慧娟 在 2026-12 没有未完成的结算申请，不用催办')
    expect(m.okBtn().disabled).toBe(true)
    expect(m.el.querySelector('[data-test="urge-preview"]')).toBeNull()
  })
  it('发送失败 (error 由父页给): 那句话显出来、弹窗还在, 并立刻按最新数据重取预览', async () => {
    const m = mount(mkRow({ pm: '白慧娟' }), '催办消息内容刚刚有变化，请确认新的预览后再发送')
    await settle()
    expect(m.errLine()).toBe('催办消息内容刚刚有变化，请确认新的预览后再发送')
    expect(m.el.querySelector('textarea')).not.toBeNull()
  })
})
