// @vitest-environment jsdom
// Z2a 系统配置族收编钉: 三件自绘壳换通用 Drawer.vue — 走通用壳(遮罩/面板特征) + 标题在场 + 原宽度
// (2026-11-02 提示文案精简: SysTag 说明句副标题 / SysAccount 新建态说明句副标题与页脚留痕小字已删, 不再钉)
import { describe, expect, it } from 'vitest'
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { DICT_ROWS } from '@/data/system'
import SysAccountDrawer from '@/components/SysAccountDrawer.vue'
import SysDictDrawer from '@/components/SysDictDrawer.vue'
import SysTagDrawer from '@/components/SysTagDrawer.vue'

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

describe('Z2a · 三件系统配置抽屉走通用 Drawer 壳', () => {
  it('SysTagDrawer: 通用壳(遮罩) + 宽 560 + 标题在场', async () => {
    const m = await mount(SysTagDrawer, { open: true, cat: '项目标签' })
    expect(m.el.innerHTML).toContain('bg-ink/35') // 自绘遮罩已删, 只剩通用壳有
    expect(m.el.innerHTML).toContain('width: 560px')
    expect(m.el.textContent).toContain('维护标签：项目标签')
    expect(m.el.textContent).toContain('取消')
    teardown(m)
  })

  it('SysDictDrawer: 通用壳(遮罩) + 宽 560 + 副标题(编码 mono)在场', async () => {
    const dict = DICT_ROWS.find((d) => d.code === 'payWay')
    const m = await mount(SysDictDrawer, { open: true, dict })
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: 560px')
    expect(m.el.textContent).toContain('维护字典：付款周期')
    expect(m.el.innerHTML).toContain('font-mono')
    expect(m.el.textContent).toContain('保存')
    teardown(m)
  })

  it('SysAccountDrawer: 通用壳(遮罩) + 宽 560 + 新建态标题在场', async () => {
    const m = await mount(SysAccountDrawer, { open: true, account: null })
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: 560px')
    expect(m.el.textContent).toContain('新建内部账号')
    teardown(m)
  })
})
