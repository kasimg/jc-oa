// @vitest-environment jsdom
// Z2c 结算明细族收编钉: 三件自绘壳换通用 Drawer.vue — 走通用壳(遮罩/面板特征) + 副标题在场 + 原宽度
// 缺省(未设 VITE_API_DOMAINS)=全实 API → settles 真轨初始空; 显式降 mock 轨让种子档可见 (biz-acct 先例)
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createPinia, setActivePinia } from 'pinia'
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'

async function mount<T>(comp: T, props: Record<string, unknown>): Promise<{ app: App, el: HTMLDivElement }> {
  // 刀5-F1 起两件明细抽屉 setup 期取 auth store (按钮点闸), 裸 app 挂载先备 pinia
  setActivePinia(createPinia())
  const app = createApp(comp as never, props)
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { app, el }
}

function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

describe('Z2c · 三件结算明细抽屉走通用 Drawer 壳', () => {
  it('SettleDetailModal: 通用壳(遮罩) + 宽 880 + 副标题在场', async () => {
    const a = SETTLE_APPLIES[0]!
    const m = await mount(SettleDetailModal, { apply: a })
    expect(m.el.innerHTML).toContain('bg-ink/35') // 自绘遮罩已删, 只剩通用壳有
    expect(m.el.innerHTML).toContain('width: 880px')
    expect(m.el.innerHTML).toContain('mt-1 text-[12.5px] text-ink-3')
    expect(m.el.textContent).toContain(`结算申请 ${a.id}`)
    expect(m.el.textContent).toContain(a.month) // 副标题 = 项目 · 供应商 · 周期 · 状态
    expect(m.el.textContent).toContain('关闭')
    teardown(m)
  })

  it('SettleBillDetailModal: 通用壳(遮罩) + 宽 1120 + 副标题(付款月/补结算)在场', async () => {
    const b = SETTLE_BILLS[0]!
    const m = await mount(SettleBillDetailModal, { bill: b })
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: 1120px')
    expect(m.el.textContent).toContain(`结算单 ${b.id}`)
    expect(m.el.textContent).toContain(`付款月 ${b.payMonth}`)
    expect(m.el.innerHTML).toContain('mt-1 text-[12.5px] text-ink-3')
    expect(m.el.textContent).toContain('关闭')
    teardown(m)
  })
})
