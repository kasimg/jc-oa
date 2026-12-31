// @vitest-environment jsdom
// Z3 views 内联自绘壳收编钉: 页面内联抽屉壳换通用 Drawer.vue — 走通用壳(遮罩/面板特征) + 原宽度 + 副标题/滚动/层级保真
// 挂载形态照 tests/render.test.ts 的 renderAtClicks(整页 + 点按钮开抽屉), stubEnv 显式降 mock 轨 (z2c-f 同款)
// (2026-11-02 提示文案精简: coacct/suppliers/invoices 说明句副标题已删不再钉; reim 发起抽屉随刀3切片②写端点退役, 格随之删)
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createPinia } from 'pinia'
import { createApp } from 'vue'
import App from '@/App.vue'
import { router } from '@/router'
import { flushPromises } from './helpers/flushPromises'

const SESSION = JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' })

async function renderAtClicks(path: string, clickTexts: string[]): Promise<string> {
  localStorage.setItem('oa-copy.session', SESSION)
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const el = document.createElement('div')
  document.body.appendChild(el)
  await router.push(path)
  await router.isReady()
  app.mount(el)
  await flushPromises()
  for (const t of clickTexts) {
    let btn = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(t) || b.getAttribute('aria-label') === t)
    if (!btn) {
      const more = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('更多') || b.getAttribute('aria-label') === '更多操作')
      if (more) {
        more.click()
        await flushPromises()
        btn = [...document.body.querySelectorAll('button')].find((b) => b.textContent?.includes(t) || b.getAttribute('aria-label') === t)
      }
    }
    expect(btn, `未找到文案为「${t}」的按钮`).toBeTruthy()
    btn?.click()
    await flushPromises()
  }
  const html = el.innerHTML
  app.unmount()
  el.remove()
  return html
}

describe('Z3 · views 七处内联抽屉壳走通用 Drawer', () => {
  it('contracts: 通用壳(遮罩) + 宽 880 + 副标题(客户)在场 + 滚动归壳无双层内滚', async () => {
    const html = await renderAtClicks('/contracts', ['全部', '明细'])
    expect(html).toContain('bg-ink/35')
    expect(html).toContain('width: 880px')
    expect(html).toContain('truncate text-[12px] text-ink-3') // 副标题 = contractCustomerLabel(detail)
    expect(html).not.toContain('max-h-full overflow-y-auto') // 滚动统一归弹窗壳，不再内包自滚容器
    expect(html).toContain('收款节点')
  })

  it('messages: 通用壳(遮罩) + 宽 560 + 副标题(类型 · 时间)在场 + footer(关闭/去处理)进 #footer', async () => {
    localStorage.setItem('oa-copy.session', SESSION)
    const app = createApp(App)
    app.use(createPinia())
    app.use(router)
    const el = document.createElement('div')
    document.body.appendChild(el)
    await router.push('/messages')
    await router.isReady()
    app.mount(el)
    await flushPromises()
    const row = el.querySelector('[data-test="msg-row"]') as HTMLElement
    expect(row).toBeTruthy()
    row.click()
    await flushPromises()
    const html = el.innerHTML
    app.unmount()
    el.remove()
    expect(html).toContain('bg-ink/35')
    expect(html).toContain('width: 560px')
    expect(html).toContain('truncate text-[12px] text-ink-3') // 副标题 = 「类型 · 时间」副行
    expect(html).not.toContain('max-h-full overflow-y-auto') // 滚动统一归弹窗壳，不再内包自滚容器
    expect(html).toContain('关闭')
  })

  it('coacct: 通用壳(遮罩) + 宽 560 + 标题在场 + footer(取消/保存)进 #footer', async () => {
    const html = await renderAtClicks('/coacct', ['新增账户'])
    expect(html).toContain('bg-ink/35')
    expect(html).toContain('width: 560px')
    expect(html).toContain('新增公司账户')
    expect(html).toContain('保存')
  })

  it('suppliers: 通用壳(遮罩) + 宽 560 + 紧凑头统一进壳 20px 系 + 面板级滚动随壳原样(无内滚层)', async () => {
    const html = await renderAtClicks('/suppliers', ['邀请供应商入驻'])
    expect(html).toContain('bg-ink/35')
    expect(html).toContain('width: 560px')
    expect(html).toContain('邀请供应商入驻')
    expect(html).toContain('生成邀请链接')
    expect(html).not.toContain('max-h-full overflow-y-auto') // 面板级滚动, 不造内滚层
  })

  it('invoices: 通用壳(遮罩) + 宽 880 + 标题在场 + footer(新增映射)进 #footer', async () => {
    const html = await renderAtClicks('/invoices', ['客户名称映射'])
    expect(html).toContain('bg-ink/35')
    expect(html).toContain('width: 880px')
    expect(html).toContain('客户名称映射')
    expect(html).not.toContain('max-h-full overflow-y-auto')
    expect(html).toContain('新增映射')
  })

  it('assets: 通用壳 + 宽 560 + 层级走壳件缺省档 + 无副标题(操作按钮行走默认插槽)', async () => {
    const html = await renderAtClicks('/assets', ['详情'])
    expect(html).toContain('bg-ink/35')
    // 样式漏网清剿刀A: 消费方不再裸写 z-* (壳件档位单源, Drawer 缺省 z-[var(--z-modal)]); 同档浮层按 DOM 序后挂者盖前
    expect(html).toContain('fixed inset-0 z-[var(--z-modal)]')
    expect(html).toContain('width: 560px')
    expect(html).toContain('编辑资料') // 标题下操作按钮行, 默认插槽原位
    expect(html).toContain('流转记录')
    expect(html).not.toContain('mt-1 text-[12.5px] text-ink-3') // 无副标题就不造 —— 页内无 subtitle 容器
  })
})
