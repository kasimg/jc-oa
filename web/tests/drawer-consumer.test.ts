// @vitest-environment jsdom
// Drawer 消费方防回退钉 (2026-10-19 SYS 字典三弹窗事故): script setup 无组件自动解析、main.ts 无全局注册,
// 用 <Drawer 却缺 import 时 Vue 静默渲染失败 —— 按钮点了无响应, 而 toast-t2 系源码钉测试全绿 (只 grep 文本从不挂载)。
// ① 全仓源码钉: 模板用 <Drawer 的 SFC 必须显式 import Drawer (机械拦, 新文件漏写即红);
// ② 受害三弹窗 (SysDictType/SysPayer/SysChannel) 挂载冒烟: open 即壳真渲染 (遮罩特征, z2a 同款)。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import type { Component } from 'vue'
import { createApp, nextTick } from 'vue'
import SysChannelModal from '@/components/SysChannelModal.vue'
import SysDictTypeModal from '@/components/SysDictTypeModal.vue'
import SysPayerModal from '@/components/SysPayerModal.vue'

function collectVue(dir: string): string[] {
  const out: string[] = []
  for (const name of readdirSync(dir)) {
    const p = join(dir, name)
    if (statSync(p).isDirectory()) out.push(...collectVue(p))
    else if (name.endsWith('.vue')) out.push(p)
  }
  return out
}

describe('Drawer 消费方防回退 (缺 import = 点了没反应)', () => {
  it('① 全仓 SFC 源码钉: 模板用 <Drawer 的文件必有 import Drawer', () => {
    // vitest 运行目录 = web/ (jsdom 环境下 import.meta.url 非 file://, 不能用 toast-t2 的 URL 手法)
    const web = process.cwd()
    const broken: string[] = []
    for (const f of collectVue(join(web, 'src'))) {
      const src = readFileSync(f, 'utf8')
      if (/<Drawer[\s/>]/.test(src) && !src.includes("import Drawer from '@/components/Drawer.vue'")) broken.push(f)
    }
    expect(broken).toEqual([])
  })

  it('② 受害三弹窗挂载冒烟: open=true 壳真渲染 (遮罩 bg-ink/35 在场, z2a 同款)', async () => {
    const cases: [string, Component][] = [
      ['SysDictTypeModal', SysDictTypeModal],
      ['SysPayerModal', SysPayerModal],
      ['SysChannelModal', SysChannelModal],
    ]
    for (const [label, comp] of cases) {
      const app = createApp(comp, { open: true })
      const el = document.createElement('div')
      document.body.appendChild(el)
      app.mount(el)
      await nextTick()
      expect(el.innerHTML, label).toContain('bg-ink/35')
      app.unmount()
      el.remove()
    }
  })
})
