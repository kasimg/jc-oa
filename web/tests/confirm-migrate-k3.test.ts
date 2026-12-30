// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { createApp, h } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'

// K3 结构钉: components 三处 + SettleRecordPanel 两处 + invoices 一处自绘确认/提示壳收编 ConfirmBox — 只换壳不改文案。
// 每处钉: ① ConfirmBox import 与 @ok= 在场 ② 该确认点旧壳痕迹(@click= 直调/自绘遮罩/手写按钮行)不在场
// ③ 标题/按钮/一句后果与 busy/err 接线逐字在场 (2026-11-02 提示文案精简: consequence 只留一句后果, 解释分句已删, 不再钉)。
// 注: ProjMembersTab(添加成员 K6)/SettleRecordPanel(驳回 K4) 同文件仍有自绘壳, 文件级负钉不可用, 只钉本确认点块。

// 本文件 jsdom 环境下 import.meta.url 被 vite 改写 (/@fs/ 前缀), 取 cwd (= web/, vitest 运行根) 代替
const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const CASES: Array<{
  file: string
  handler: string
  texts: string[]
  // 文件级负钉: 该文件已无任何自绘遮罩壳
  cleanFile?: boolean
}> = [
  {
    file: 'src/components/ArConfirmModal.vue',
    handler: 'doConfirm',
    texts: ['title="确认收款到账"', 'ok-text="确认已收款"', 'cancel-text="取消"', 'ok-variant="primary"', ':busy="saving"', '记为「已回款」', '不能撤回'],
    cleanFile: true,
  },
  {
    file: 'src/components/ProjMembersTab.vue',
    handler: 'confirmDrop',
    texts: ['移除成员 ${drop.name}？', 'ok-text="移除"', 'cancel-text="取消"', ':busy="saving"', '将不再拥有本项目的数据权限'],
  },
  {
    file: 'src/components/ProjPricingTab.vue',
    handler: 'confirmDel',
    texts: ['title="删除价格区间"', 'ok-text="确认删除"', 'cancel-text="取消"', ':busy="delBusy"', '这一档价', '没有价格'],
    cleanFile: true,
  },
  {
    file: 'src/components/SettleRecordPanel.vue',
    handler: 'confirmPass',
    texts: [':title="applyPassLabels(passTarget.state).title"', ':ok-text="applyPassLabels(passTarget.state).ok"', 'cancel-text="取消"', 'ok-variant="primary"', ':busy="saving"', '财务通过后', '进入终态「已结算」', '通过后转到'],
  },
  {
    file: 'src/components/SettleNoAccountModal.vue',
    handler: "emit('close')",
    texts: ['title="供应商未开通账号"', 'ok-text="知道了"', 'cancel-text=""', 'ok-variant="plain"', '都需要供应商本人操作', '尚未开通账号'],
  },
  {
    file: 'src/views/invoices/index.vue',
    handler: 'parseOpen = false',
    texts: ['title="上传 PDF 发票"', 'ok-text="知道了"', 'cancel-text=""', 'ok-variant="primary"', 'PDF 解析尚未接通', '接通前请走手工录入'],
    cleanFile: true,
  },
]

// 取 @ok="handler" 所在 ConfirmBox 开标签 (起点 = 其前最近的 <ConfirmBox, 终点 = 开标签收口的 >)
function confirmBlock(src: string, handler: string): string {
  const at = src.indexOf(`@ok="${handler}"`)
  expect(at, `@ok="${handler}" 不在场`).toBeGreaterThan(-1)
  const start = src.lastIndexOf('<ConfirmBox', at)
  expect(start, 'ConfirmBox 开标签不在场').toBeGreaterThan(-1)
  const end = src.indexOf('>', start)
  return src.slice(start, end + 1)
}

describe('K3 · components 纯确认 4 处 + 纯提示 2 处走 ConfirmBox', () => {
  for (const c of CASES) {
    it(`${c.file} @ok="${c.handler}": ConfirmBox 在场 + 自绘壳不在场 + 文案保真`, () => {
      const src = read(c.file)
      expect(src).toContain(`import ConfirmBox from '@/components/ConfirmBox.vue'`)
      expect(src).toContain('<ConfirmBox')
      // 旧壳痕迹不在场: 确认/关闭动作从 @click 直调改走 ConfirmBox 的 @ok/@close
      expect(src).not.toContain(`@click="${c.handler}"`)
      const block = confirmBlock(src, c.handler)
      // 该确认点无自绘遮罩、无手写按钮行
      expect(block).not.toContain('fixed inset-0')
      expect(block).not.toContain('<button')
      if (c.cleanFile) expect(src).not.toContain('fixed inset-0')
      // 文案逐字保真
      for (const t of c.texts) expect(src).toContain(t)
    })
  }
})

// jsdom 实渲染钉 ConfirmBox 扩参 (K3 单钮提示形态): 渲染行为本身 + 既有双钮形态不回归
function mountHtml(props: { title: string; okText?: string; cancelText?: string; okVariant?: 'danger' | 'primary' | 'plain' }): string {
  const el = document.createElement('div')
  const app = createApp({ render: () => h(ConfirmBox, props) })
  app.mount(el)
  const html = el.innerHTML
  app.unmount()
  el.remove()
  return html
}

describe('K3 · ConfirmBox 单钮扩参 (cancel-text="" 隐藏取消钮 / okVariant 色档)', () => {
  it('壳内取消钮 v-if="cancelText" 在场 (扩参的实现钉)', () => {
    expect(read('src/components/ConfirmBox.vue')).toContain('v-if="cancelText"')
  })

  it('单钮形态: 不渲染取消钮, ok 钮按 okVariant 上色 (plain / primary)', () => {
    const plain = mountHtml({ title: '供应商未开通账号', okText: '知道了', cancelText: '', okVariant: 'plain' })
    expect(plain).toContain('知道了')
    expect(plain).not.toContain('再想想')
    expect(plain).not.toContain('btn danger')
    expect(mountHtml({ title: '上传 PDF 发票', okText: '知道了', cancelText: '', okVariant: 'primary' })).toContain('btn primary')
  })

  it('既有双钮形态不回归: 缺省取消钮「再想想」在场, 确认钮 danger 缺省不变', () => {
    const dual = mountHtml({ title: '删除公司账户' })
    expect(dual).toContain('再想想')
    expect(dual).toContain('btn danger')
  })
})
