// @vitest-environment jsdom
// 通用抽屉壳参数钉: Z1 (#subtitle 具名插槽 + zIndex prop) + K1 (size 三档档位表 + 窄窗保护进壳)
import { describe, expect, it } from 'vitest'
import type { App, VNode } from 'vue'
import { createApp, h, nextTick } from 'vue'
import Drawer from '@/components/Drawer.vue'

function mountDrawer(props: { open: boolean, title: string, size?: 'sm' | 'md' | 'lg', zIndex?: string, panelClass?: string, closeOnBackdrop?: boolean, dirty?: boolean | (() => boolean), busy?: boolean }, slots: Record<string, () => VNode>): { app: App, el: HTMLDivElement } {
  const app = createApp({ render: () => h(Drawer, props, slots) })
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  return { app, el }
}

function teardown(app: App, el: HTMLDivElement): void {
  app.unmount()
  el.remove()
}

describe('Drawer.vue 壳参数 (Z1)', () => {
  it('#subtitle 插槽渲染在标题行下方, 不传则不出副标题行', async () => {
    const withSub = mountDrawer(
      { open: true, title: '维护字典：渠道' },
      { subtitle: () => h('span', '编码 chn'), default: () => h('div', '内容') },
    )
    await nextTick()
    expect(withSub.el.innerHTML).toContain('维护字典：渠道')
    expect(withSub.el.innerHTML).toContain('编码 chn')
    expect(withSub.el.innerHTML).toContain('mt-1 text-[12.5px] text-ink-3')
    teardown(withSub.app, withSub.el)

    const noSub = mountDrawer(
      { open: true, title: '编辑映射' },
      { default: () => h('div', '内容') },
    )
    await nextTick()
    expect(noSub.el.innerHTML).toContain('编辑映射')
    expect(noSub.el.innerHTML).not.toContain('mt-1 text-[12.5px]')
    teardown(noSub.app, noSub.el)
  })

  it('zIndex 传 z-60 生效, 缺省仍 z-50 (存量零感知)', async () => {
    const z60 = mountDrawer(
      { open: true, title: '过一关', zIndex: 'z-60' },
      { default: () => h('div', '内容') },
    )
    await nextTick()
    expect(z60.el.innerHTML).toContain('fixed inset-0 z-60')
    expect(z60.el.innerHTML).not.toContain('z-50')
    teardown(z60.app, z60.el)

    const def = mountDrawer(
      { open: true, title: '新建项目' },
      { default: () => h('div', '内容') },
    )
    await nextTick()
    expect(def.el.innerHTML).toContain('fixed inset-0 z-50')
    teardown(def.app, def.el)
  })

  it('panelClass 透传进面板 div (Z2e 扩参, 小屏封顶保真), 缺省不出现', async () => {
    const capped = mountDrawer(
      { open: true, title: '编辑消息模板', panelClass: 'max-w-[96vw]' },
      { default: () => h('div', '内容') },
    )
    await nextTick()
    expect(capped.el.innerHTML).toContain('max-w-[96vw]')
    teardown(capped.app, capped.el)

    const def = mountDrawer(
      { open: true, title: '新建项目' },
      { default: () => h('div', '内容') },
    )
    await nextTick()
    // K1 后壳内恒有窄窗保护 max-w-[calc(100vw-2rem)], 此处只钉消费方不再自带封顶类
    expect(def.el.innerHTML).not.toContain('max-w-[96vw]')
    teardown(def.app, def.el)
  })
})

describe('Drawer.vue 壳 K1 档位化', () => {
  it('size 三档映射 SIZES 表 (sm=560 / md=880 / lg=1120), 消费方永不写 px', async () => {
    const cases: Array<['sm' | 'md' | 'lg', string]> = [
      ['sm', 'width: 560px'],
      ['md', 'width: 880px'],
      ['lg', 'width: 1120px'],
    ]
    for (const [size, px] of cases) {
      const m = mountDrawer(
        { open: true, title: '档位抽屉', size },
        { default: () => h('div', '内容') },
      )
      await nextTick()
      expect(m.el.innerHTML).toContain(px)
      teardown(m.app, m.el)
    }
  })

  it('缺省 size=md (未传 width 的存量用点零改动落 880px)', async () => {
    const def = mountDrawer(
      { open: true, title: '新建项目' },
      { default: () => h('div', '内容') },
    )
    await nextTick()
    expect(def.el.innerHTML).toContain('width: 880px')
    teardown(def.app, def.el)
  })

  it('窄窗保护进壳: max-w-[calc(100vw-2rem)] 恒在场, lg 档窄窗不横向溢出', async () => {
    const m = mountDrawer(
      { open: true, title: '流程节点编辑', size: 'lg' },
      { default: () => h('div', '内容') },
    )
    await nextTick()
    expect(m.el.innerHTML).toContain('max-w-[calc(100vw-2rem)]')
    teardown(m.app, m.el)
  })
})

// 2026-12-22 抽屉遮罩判脏刀 (翻 0923-3#3 旧契约): 点遮罩/× 统一判脏 ——
//   clean 直接关; dirty 弹 ConfirmBox (继续编辑 / 放弃并关闭); busy 拦; closeOnBackdrop 无条件关例外。
describe('Drawer.vue 关闭路径 (判脏契约 2026-12-22)', () => {
  type ShellProps = { open: boolean, title: string, closeOnBackdrop?: boolean, dirty?: boolean | (() => boolean), busy?: boolean, onClose?: () => void, 'onUpdate:open'?: () => void }
  const mount = (props: ShellProps): { app: App, el: HTMLDivElement } => mountDrawer(props, { default: () => h('div', '内容') })
  const closeBtn = (el: HTMLElement): HTMLButtonElement => {
    const btn = el.querySelector<HTMLButtonElement>('button.icon-btn')
    if (!btn) throw new Error('× 钮未渲染')
    return btn
  }
  const backdrop = (el: HTMLElement): HTMLElement => {
    const hit = [...el.querySelectorAll<HTMLElement>('div')].find((d) => d.className.includes('bg-ink/35'))
    if (!hit) throw new Error('遮罩未渲染')
    return hit
  }
  const confirmBtn = (el: HTMLElement, text: string): HTMLButtonElement => {
    const btn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === text)
    if (!btn) throw new Error(`确认框钮未渲染: ${text}`)
    return btn
  }

  it('① 单向 :open 且父级不回写: 点 × 后壳本地隐藏 (漏绑 @close 兜底), 同时仍 emit close', async () => {
    const closed: number[] = []
    const m = mount({ open: true, title: '参保方案', onClose: () => closed.push(1) })
    await nextTick()
    expect(m.el.innerHTML).toContain('参保方案')

    closeBtn(m.el).click()
    await nextTick()
    expect(closed.length).toBe(1)
    expect(m.el.innerHTML).not.toContain('参保方案')
    teardown(m.app, m.el)
  })

  it('② 有 onUpdate:open 且父级不落态: 壳不擅自关 (父级仍说了算)', async () => {
    const m = mount({ open: true, title: '编辑中', 'onUpdate:open': () => {} })
    await nextTick()

    closeBtn(m.el).click()
    await nextTick()
    expect(m.el.innerHTML).toContain('编辑中')
    teardown(m.app, m.el)
  })

  it('③ clean: 点遮罩直接关; 点 × 也直接关 (无改动不打扰)', async () => {
    const backdropCase = mount({ open: true, title: '新建项目' })
    await nextTick()
    backdrop(backdropCase.el).click()
    await nextTick()
    expect(backdropCase.el.innerHTML).not.toContain('新建项目')
    teardown(backdropCase.app, backdropCase.el)

    const xCase = mount({ open: true, title: '新建项目' })
    await nextTick()
    closeBtn(xCase.el).click()
    await nextTick()
    expect(xCase.el.innerHTML).not.toContain('新建项目')
    teardown(xCase.app, xCase.el)
  })

  it('④ dirty: 点遮罩/× 都弹 ConfirmBox; 继续编辑留原地, 放弃并关闭才关', async () => {
    for (const trigger of ['backdrop', 'x'] as const) {
      const closed: number[] = []
      const m = mount({ open: true, title: '维护基础信息', dirty: true, onClose: () => closed.push(1) })
      await nextTick()

      if (trigger === 'backdrop') backdrop(m.el).click()
      else closeBtn(m.el).click()
      await nextTick()
      expect(m.el.innerHTML).toContain('放弃未保存的修改？')
      expect(m.el.innerHTML).toContain('关闭后本次填写的内容将丢失。')
      expect(closed.length).toBe(0)
      expect(m.el.innerHTML).toContain('维护基础信息')

      confirmBtn(m.el, '继续编辑').click()
      await nextTick()
      expect(m.el.innerHTML).not.toContain('放弃未保存的修改？')
      expect(m.el.innerHTML).toContain('维护基础信息')

      if (trigger === 'backdrop') backdrop(m.el).click()
      else closeBtn(m.el).click()
      await nextTick()
      confirmBtn(m.el, '放弃并关闭').click()
      await nextTick()
      expect(m.el.innerHTML).not.toContain('维护基础信息')
      expect(closed.length).toBe(1)
      teardown(m.app, m.el)
    }
  })

  it('⑤ busy: 点遮罩/× 一律拦住 (clean 与 dirty 都不关不弹确认)', async () => {
    for (const dirty of [false, true]) {
      const closed: number[] = []
      const m = mount({ open: true, title: '保存中表格', dirty, busy: true, onClose: () => closed.push(1) })
      await nextTick()

      backdrop(m.el).click()
      closeBtn(m.el).click()
      await nextTick()
      expect(m.el.innerHTML).toContain('保存中表格')
      expect(m.el.innerHTML).not.toContain('放弃未保存的修改？')
      expect(closed.length).toBe(0)
      teardown(m.app, m.el)
    }
  })

  it('⑥ closeOnBackdrop 例外: dirty 也点遮罩无条件关 (FlowNodeDrawer 旧语义); busy 仍拦', async () => {
    const opt = mount({ open: true, title: '流程节点', closeOnBackdrop: true, dirty: true })
    await nextTick()
    backdrop(opt.el).click()
    await nextTick()
    expect(opt.el.innerHTML).not.toContain('流程节点')
    expect(opt.el.innerHTML).not.toContain('放弃未保存的修改？')
    teardown(opt.app, opt.el)

    const busyOpt = mount({ open: true, title: '流程节点', closeOnBackdrop: true, busy: true })
    await nextTick()
    backdrop(busyOpt.el).click()
    await nextTick()
    expect(busyOpt.el.innerHTML).toContain('流程节点')
    teardown(busyOpt.app, busyOpt.el)
  })

  it('⑦ dirty 函数按需求值: 挂载时不调用, 点关闭时才调一次 (不跑常驻响应式比较)', async () => {
    let calls = 0
    let flag = false
    const closed: number[] = []
    const m = mount({ open: true, title: '按需判脏', dirty: () => { calls += 1; return flag }, onClose: () => closed.push(1) })
    await nextTick()
    expect(calls).toBe(0)

    backdrop(m.el).click()
    await nextTick()
    expect(calls).toBe(1)
    expect(closed.length).toBe(1)
    teardown(m.app, m.el)

    calls = 0
    flag = true
    const m2 = mount({ open: true, title: '按需判脏2', dirty: () => { calls += 1; return flag } })
    await nextTick()
    expect(calls).toBe(0)
    backdrop(m2.el).click()
    await nextTick()
    expect(calls).toBe(1)
    expect(m2.el.innerHTML).toContain('放弃未保存的修改？')
    teardown(m2.app, m2.el)
  })
})
