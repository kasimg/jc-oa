// @vitest-environment jsdom
// Z4 收编钉: 联动壳(ReimDetailDrawer/SupplierChangeDrawer)自绘壳换通用 Drawer.vue (FlowTodoInstDrawer 已随 V169 flow 退役删除)
//   + 内嵌 z-60 自绘确认换 ConfirmBox(fin=F106 双形态与
//   BoardDrillModal:279 富表格弹窗不合 ConfirmBox 形, 零改动保留 —— 该二级壳 K8 起翻案正式收编 Drawer(z-[60] 叠层), 见 drawer-migrate-k8.test.ts)
//   + AssetImportModal <Upload> 图标补 lucide import(cf3bfee5 起漏, Vue warn 不渲染)
// reim 只读抽屉走整页真路由 ?doc= 直开(照 z3), supplier 走组件直挂(z2c 先例); stubEnv 显式降 mock 轨 (z2c-f 同款)
// (Reim 总经办·驳回两枚 ConfirmBox 格随刀3切片②写端点退役删除)
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createPinia } from 'pinia'
import type { App as VueApp } from 'vue'
import { createApp, nextTick } from 'vue'
import AssetImportModal from '@/components/AssetImportModal.vue'
import SupplierChangeDrawer from '@/components/SupplierChangeDrawer.vue'
import App from '@/App.vue'
import { router } from '@/router'
import { SUPPLIERS } from '@/data/suppliers'
import { flushPromises } from './helpers/flushPromises'

const SESSION = JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' })
async function pageHtml(path: string, clicks: string[] = []): Promise<string> {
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
  for (const t of clicks) {
    const btn = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(t))
    expect(btn, `未找到文案为「${t}」的按钮`).toBeTruthy()
    btn?.click()
    await flushPromises()
  }
  const html = el.innerHTML
  app.unmount()
  el.remove()
  return html
}

async function mountComp(comp: unknown, props: Record<string, unknown>, session = SESSION): Promise<{ app: VueApp, el: HTMLDivElement }> {
  localStorage.setItem('oa-copy.session', session)
  const app = createApp(comp as never, props)
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { app, el }
}

function teardown(m: { app: VueApp, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

describe('Z4 · 联动三件壳走通用 Drawer', () => {
  it('ReimDetailDrawer: 通用壳(遮罩) + 宽 560 + 副标题(人 · 部门 · 金额)在场 + 内容区自滚保真', async () => {
    const html = await pageHtml('/reim?doc=BXMUA7T3MK')
    expect(html).toContain('bg-ink/35')
    expect(html).toContain('width: 560px')
    expect(html).toContain('报销单 BXMUA7T3MK')
    expect(html).toContain('陈珊 · 商务部 · 1,280.00 元') // subtitle
    expect(html).toContain('max-h-full overflow-y-auto pt-4') // 原 flex-1 内容区自滚, header·footer 定住
    expect(html).toContain('关闭') // footer 只剩关闭 (动作钮随写端点退役)
  })

  it('SupplierChangeDrawer: 通用壳(遮罩) + 宽 560 + 异体头统一进壳(20px 系) + 面板级滚动不造内滚层 (2026-11-02 提示文案精简: 三分支说明句副标题已删)', async () => {
    const m = await mountComp(SupplierChangeDrawer, { s: SUPPLIERS[0] })
    const html = m.el.innerHTML
    expect(html).toContain('bg-ink/35')
    expect(html).toContain('width: 560px')
    expect(html).toContain('编辑主档（商务直改）')
    expect(html).not.toContain('max-h-full overflow-y-auto') // 面板级滚动随壳, 不造内滚层 (z3 suppliers 口径)
    expect(html).toContain('保存并留痕') // footer 进 #footer
    teardown(m)
  })

})

describe('Z4 · AssetImportModal Upload 图标暗病修', () => {
  it('<Upload> 有 lucide import 且真的渲染出 svg(cf3bfee5 起漏 import 不渲染)', async () => {
    const src = readFileSync(join(process.cwd(), 'src/components/AssetImportModal.vue'), 'utf8')
    expect(src).toContain("import { Upload } from 'lucide-vue-next'")
    const m = await mountComp(AssetImportModal, { open: true })
    expect(m.el.querySelector('svg.lucide-upload')).toBeTruthy() // 图标真的渲染出来
    teardown(m)
  })
})
