// @vitest-environment jsdom
// Z2d 结算月报族收编钉: 三件自绘壳换通用 Drawer.vue — 走通用壳(遮罩/面板特征) + 副标题在场 + 原宽度
// (2026-11-02 提示文案精简: 副标题只留数据句, ProjSettleInit 新建态说明句副标题已删, 不再钉)
// 缺省(未设 VITE_API_DOMAINS)=全实 API → settles 真轨初始空; 显式降 mock 轨让种子档可见 (z2c 同款)
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import ProjSettleInitModal from '@/components/ProjSettleInitModal.vue'

async function mount<T>(comp: T, props: Record<string, unknown>): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(comp as never, props)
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

describe('Z2d · 结算发起弹窗走 SettleWideModal 居中宽弹窗壳', () => {
  it('ProjSettleInitModal: 通用壳(遮罩) + 超大居中宽弹窗 + 标题/关闭/按钮在场', async () => {
    const m = await mount(ProjSettleInitModal, { open: true, project: null, supId: '' })
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: min(1600px, 96vw)')
    expect(m.el.querySelector('button[aria-label="关闭"]')).toBeTruthy()
    expect(m.el.textContent).toContain('发起结算申请')
    expect(m.el.textContent).toContain('取消')
    expect(m.el.textContent).toContain('提交审批')
    teardown(m)
  })
})
