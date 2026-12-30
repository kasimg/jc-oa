// @vitest-environment jsdom
// Z2e 消息/权限族收编钉: 两件自绘壳换通用 Drawer.vue — 走通用壳(遮罩/面板特征) + 副标题在场 + 原宽度 + 小屏封顶 panelClass
// (原第三件 SysFieldModal 随 M1 字段管理注水页签退役删除)
// 缺省(未设 VITE_API_DOMAINS)=全实 API → 真轨初始空; 显式降 mock 轨让种子档可见 (z2c/d 同款)
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import SysMsgTplModal from '@/components/SysMsgTplModal.vue'
import SysPermPanel from '@/components/SysPermPanel.vue'
import { mockMsgTplRows } from '@/data/system'
import { SYS_ROLES } from '@/data/sysadmin'
import { injectSystemBaseline } from './fixtures/system-baseline'

// 角色表出厂恒空 (2026-10-21 演示行清出 src): SysPermPanel 取不到角色时整块不渲染, 模块顶层灌夹具基线
injectSystemBaseline()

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

describe('Z2e · 两件消息/权限抽屉走通用 Drawer 壳', () => {
  it('SysMsgTplModal: 通用壳(遮罩) + 宽 880(size=md) + 副标题(编码/类型句)在场, 小屏封顶已进壳不再自带 96vw', async () => {
    const tpl = mockMsgTplRows()[0]!
    const m = await mount(SysMsgTplModal, { tpl })
    expect(m.el.innerHTML).toContain('bg-ink/35') // 自绘遮罩已删, 只剩通用壳有
    expect(m.el.innerHTML).toContain('width: 880px')
    expect(m.el.innerHTML).not.toContain('max-w-[96vw]') // K1: 窄窗封顶进壳 (calc(100vw-2rem)), 消费方不再自带
    expect(m.el.innerHTML).toContain('truncate text-[12px] text-ink-3')
    expect(m.el.textContent).toContain(`编辑消息模板： ${tpl.name}`) // 头字号随壳 20px 系 (原 22px 统一)
    expect(m.el.textContent).toContain(`${tpl.k} · 消息类型「${tpl.type}」`)
    expect(m.el.textContent).toContain('取消')
    expect(m.el.textContent).toContain('保存并生效')
    teardown(m)
  })

  it('SysPermPanel: 通用壳(遮罩) + 宽 880 + 副标题(继承/勾选句)在场', async () => {
    const role = SYS_ROLES.find((r) => r.code === 'business')!
    const m = await mount(SysPermPanel, { open: true, role })
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: 880px')
    expect(m.el.innerHTML).toContain('truncate text-[12px] text-ink-3')
    expect(m.el.textContent).toContain(`权限配置：${role.name}`)
    expect(m.el.textContent).toContain('勾选功能点，保存即生效') // parent=null 支文案
    expect(m.el.textContent).toContain('关闭')
    expect(m.el.textContent).toContain('保存')
    teardown(m)
  })
})
