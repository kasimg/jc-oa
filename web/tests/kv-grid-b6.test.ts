// @vitest-environment jsdom
// B6 展示统一 (定案 8): KvGrid 真公用组件钉 —— 直接消费全局 .kv 类 (组件零 CSS),
// 长值 >24 字自动占两格 (结算弹窗 SettleBillDetailModal/SettleDetailModal 同判据),
// row.slot 具名插槽兜底特殊值; 项目详情基础信息区为样板位, 断言走 .kv 结构。
import { readFileSync } from 'node:fs'
import { createApp, h } from 'vue'
import { createPinia } from 'pinia'
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import App from '@/App.vue'
import KvGrid from '@/components/KvGrid.vue'
import type { KvRow } from '@/components/KvGrid.vue'
import { router } from '@/router'
import { flushPromises } from './helpers/flushPromises'

function mountGrid(rows: KvRow[], slots?: Record<string, () => ReturnType<typeof h>>): HTMLDivElement {
  const el = document.createElement('div')
  document.body.appendChild(el)
  createApp({ render: () => h(KvGrid, { rows }, slots) }).mount(el)
  return el
}

describe('KvGrid 组件 (B6 展示统一底座)', () => {
  afterEach(() => {
    document.body.innerHTML = ''
  })

  it('逐行渲染 .kv-item, 每格 .kv-k + .kv-v, 文本值原样', () => {
    const el = mountGrid([
      { k: '项目编号', v: 'PRJ-D101' },
      { k: '客户', v: '快手' },
    ])
    const items = el.querySelectorAll('.kv .kv-item')
    expect(items.length).toBe(2)
    expect(items[0]!.querySelector('.kv-k')!.textContent!.trim()).toBe('项目编号')
    expect(items[0]!.querySelector('.kv-v')!.textContent!.trim()).toBe('PRJ-D101')
    expect(items[1]!.querySelector('.kv-v')!.textContent!.trim()).toBe('快手')
  })

  it('长值 >24 字自动 wide; 短值不占两格; 显式 wide 的短值也占', () => {
    const el = mountGrid([
      { k: '短值', v: '短' },
      { k: '长值', v: '一二三四五六七八九十一二三四五六七八九十一二三四五' },
      { k: '强制占两格', v: '短', wide: true },
    ])
    const items = [...el.querySelectorAll('.kv .kv-item')]
    expect(items[0]!.className).not.toContain('wide')
    expect(items[1]!.className).toContain('wide')
    expect(items[2]!.className).toContain('wide')
  })

  it('row.slot 命中具名插槽时该格值区整格换插槽内容; 未提供的插槽回落文本 v', () => {
    const el = mountGrid(
      [
        { k: '项目标签', v: '未打标签（非必填）', slot: 'tags' },
        { k: '客户', v: '快手' },
      ],
      { tags: () => h('span', { class: 'tag-chip' }, '质检') },
    )
    const items = [...el.querySelectorAll('.kv .kv-item')]
    expect(items[0]!.querySelectorAll('.tag-chip').length).toBe(1)
    expect(items[0]!.querySelector('.kv-v')!.textContent!.trim()).toBe('质检')
    expect(items[1]!.querySelector('.kv-v')!.textContent!.trim()).toBe('快手')
  })
})

const SESSION = JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' })

async function mountAt(path: string): Promise<HTMLDivElement> {
  localStorage.setItem('oa-copy.session', SESSION)
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  await router.push(path)
  await router.isReady()
  app.mount(el)
  await flushPromises()
  return el
}

describe('项目详情·基础信息区 (KvGrid 样板位)', () => {
  afterEach(async () => {
    document.body.innerHTML = ''
    // 必须 await: 悬空导航会在环境拆除后 finalize, vue-router 摸已回收的 history 报 unhandled rejection
    await router.push('/')
  })

  it('吃 .kv 结构: 12 格 kv-item (含客户对接人), fallback 文案原样, chips 行经插槽进同一网格', async () => {
    const el = await mountAt('/project/PRJ-D101')
    // 定位「基础信息」卡片, 防概览页其它 .kv 干扰
    const card = [...el.querySelectorAll('.card')].find((c) => c.textContent?.includes('基础信息'))
    expect(card).not.toBeUndefined()
    const kv = card!.querySelector('.kv')
    expect(kv).not.toBeNull()
    expect(kv!.querySelectorAll('.kv-item').length).toBe(12)
    const text = kv!.textContent ?? ''
    expect(text).toContain('客户对接人')
    // fallback 文案钉已验证的一条; 「未定，完结后补录」/「未打标签（非必填）」PRJ-D101 种子走不到
    // (全档有 deadline、该档有 tags), 文本 v 逐字渲染已由组件级用例覆盖
    expect(text).toContain('未指定（结算申请的商务审批要由他处理）')
    expect(text).toContain('2026-12-31')
    // PRJ-D101 种子带 ['短视频', '24h 排班'] → 走插槽 chips 分支
    expect(kv!.querySelectorAll('.kv-v .tag-chip').length).toBe(2)
    // 长值格 wide 断言随 2026-11-02 提示文案精简删除 (准确率尾注退役后值 ≤24 字不再触发长值判据)
  })
})

describe('资产详情抽屉走 KvGrid (2026-11-04 决策 #6: 杜绝一行一个字段的详情形式回潮)', () => {
  const VIEW = readFileSync('src/views/assets/index.vue', 'utf8').replace(/\r\n/g, '\n') // vitest root = web/ (f116 先例)

  it('详情区挂 KvGrid 消费 .kv 网格 (项目详情同款多列形式)', () => {
    expect(VIEW).toContain('<KvGrid :rows="detailRows" />')
  })

  it('一行一个字段的旧渲染 (横排 label+值 divide-y) 不复活', () => {
    expect(VIEW).not.toContain('v-for="row in detailRows"')
    expect(VIEW).not.toContain('justify-between gap-4 px-5 py-[11px]')
  })

  it('「按人查看」页签退役, 台账持有列走表头多值筛选 (holderOf 单源)', () => {
    // 2026-11-14 换 PageTabs 壳: 签清单从 string[] 改 {key,label}[], 三项一字不松
    expect(VIEW).toContain(`const TABS = [
  { key: 'ledger', label: '资产台账' },
  { key: 'flow', label: '流转记录' },
  { key: 'repair', label: '维修记录' },
]`)
    expect(VIEW).not.toContain('按人查看')
    expect(VIEW).toContain("key: 'holder'")
    expect(VIEW).toContain('holderOf')
  })
})
