// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

// K4 结构钉 (2026-11-16 样式迁移刀1 更新): 「动作+意见」4 处**有输入**表单自 ConfirmBox 迁到 Drawer
// (表单弹窗原则: 有输入一律侧边, 单字段 sm; ConfirmBox 只留纯确认)。SupplierChangeTab 通过支保持 ConfirmBox 纯确认。
// 每处钉: ① Drawer 在场且 :open/size/title/@close 接线正确 ② 该表单位置旧 ConfirmBox/自绘壳痕迹不在场
// ③ 标题/字段/按钮/一句后果、必填 * 标记、busy/err 接线逐字保真; 校验语义仍由下方 handler 钉看住。
// (2026-11-02 提示文案精简口径不变; SupplierContractTab 合同流程推进一处 2026-11-07 下线, 5 处 → 4 处)

const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const CASES: Array<{
  file: string
  handler: string
  close: string
  size: 'sm' | 'md'
  openTag: string[]
  body: string[]
  footer: string[]
  // 旧 ConfirmBox 输入壳痕迹: 换壳后不得残留
  gone: string[]
}> = [
  {
    // 项目终止: 终止原因 textarea 必填
    file: 'src/views/project/index.vue',
    handler: 'confirmTerminate',
    close: 'terminateOpen = false',
    size: 'sm',
    openTag: [':title="`推进状态：${p.state} → 已终止`"'],
    body: [
      '项目将被标记为「已终止」，不可再推进。',
      '终止原因 <span class="text-down">*</span>',
      'placeholder="后续对账、结算都要靠它解释这个项目为什么停在这儿"',
      'v-model="termReason"',
      '{{ termErr }}',
    ],
    footer: [
      '取消',
      '@click="confirmTerminate"',
      ':disabled="termBusy"',
      '确认终止',
      'class="btn primary"',
    ],
    gone: ['ok-text="确认终止"'],
  },
  {
    // AP 标记付款结果(批量/单笔): 说明 input 可选
    file: 'src/views/ap/index.vue',
    handler: 'confirmMark',
    close: 'markIds = []',
    size: 'sm',
    openTag: [':title="markFrom === \'bulk\' ? \'批量标记支付成功\' : \'标记付款结果\'"'],
    body: [
      '笔、合计',
      '元为已付：',
      '标记后金额与明细一律不变。',
      '不满足前置，本次不处理：',
      '说明（可选）',
      'v-model="markNote"',
      '{{ markErr }}',
    ],
    footer: [
      '取消',
      '@click="confirmMark"',
      ':disabled="markSaving"',
      '确认 {{ markPlan.ok.length }} 笔已付',
      'class="btn primary"',
    ],
    gone: [':ok-text='],
  },
  {
    // 结算申请驳回: 意见 textarea 必填(校验走 biz 层 checkSettleAction)
    file: 'src/components/SettleRecordPanel.vue',
    handler: 'confirmReject',
    close: 'rejectId = \'\'',
    size: 'sm',
    openTag: [':title="rejectModalTitle(rejectTarget.state)"'],
    body: [
      '{{ rejectTarget.id }} · {{ rejectTarget.supplierName || rejectTarget.sup }}', // B6 Q-C: 断奶吃行内 supplierName
      '受影响供应商：{{ rejectRows.map((r) => r.supplierName || supName(r.sup)).join(\'、\') }}', // 2026-12-21 批: 列受影响供应商
      '这张申请会从「已结算」退回给发起人，改完要<b class="text-ink">重新走一遍</b>全部审批节点。',
      '<b class="text-ink">驳回一律回到发起人（PM）</b>，不退回上一节点。',
      '意见 <span class="text-down">*</span>',
      'v-model="rejectNote"',
      '如：数量与客户口径不一致',
      '如：付款方式改为月末全付',
      '{{ rejectMsg }}',
    ],
    footer: [
      '取消',
      '@click="confirmReject"',
      ':disabled="saving"',
      '驳回',
      'class="btn danger"',
    ],
    gone: ['ok-text="驳回"'],
  },
  {
    // 变更申请动作: 确认支纯确认(primary) 留 ConfirmBox / 驳回支意见必填(danger) 迁 Drawer
    file: 'src/components/SupplierChangeTab.vue',
    handler: 'runReqAct',
    close: 'reqAct = null',
    size: 'sm',
    openTag: [':title="reqActTitle"'],
    body: [
      '驳回后主档保持不变。',
      '驳回原因 <span class="text-down">*</span>',
      'v-model="reqReason"',
      'maxlength="500"',
      'placeholder="如：营业执照已过期，请补一季度新的材料"',
      '@input="reqErr = \'\'"',
      '{{ reqErr }}',
    ],
    footer: [
      '取消',
      '@click="runReqAct"',
      ':disabled="reqBusy"',
      '{{ reqActOkText }}',
      'class="btn danger"',
    ],
    gone: [':ok-variant="reqAct.ok ? \'primary\' : \'danger\'"'],
  },
]

// 取 footer @click="handler" 所在 Drawer 整块 (起点 = 其前最近的 <Drawer, 终点 = </Drawer>)
function drawerBlock(src: string, handler: string): string {
  const at = src.indexOf(`@click="${handler}"`)
  expect(at, `@click="${handler}" 不在场 (footer 提交钮未接线)`).toBeGreaterThan(-1)
  const start = src.lastIndexOf('<Drawer', at)
  expect(start, 'Drawer 开标签不在场').toBeGreaterThan(-1)
  const end = src.indexOf('</Drawer>', at)
  expect(end, 'Drawer 收口不在场').toBeGreaterThan(-1)
  return src.slice(start, end + '</Drawer>'.length)
}

describe('K4 · 「动作+意见」4 处有输入表单走 Drawer 壳', () => {
  for (const c of CASES) {
    it(`${c.file} @click="${c.handler}": Drawer ${c.size} 壳在场 + 旧 ConfirmBox 输入壳不在本处 + 文案/必填标记保真`, () => {
      const src = read(c.file)
      expect(src).toContain("import Drawer from '@/components/Drawer.vue'")
      const block = drawerBlock(src, c.handler)
      expect(block).toContain(':open="true"')
      expect(block).toContain(`size="${c.size}"`)
      expect(block).toContain(`@close="${c.close}"`)
      expect(block).toContain('<template #footer>')
      // 旧壳痕迹不在场: 自绘遮罩清零 + 本确认点不再有旧 ConfirmBox 输入壳属性
      expect(src).not.toContain('fixed inset-0')
      for (const g of c.gone) expect(src).not.toContain(g)
      // 标题/字段/按钮/接线逐字保真
      for (const t of [...c.openTag, ...c.body, ...c.footer]) expect(block).toContain(t)
    })
  }

  it('SupplierChangeTab 通过支仍走 ConfirmBox 纯确认(无输入), 标题/后果/钮色 1:1', () => {
    const src = read('src/components/SupplierChangeTab.vue')
    expect(src).toContain('<ConfirmBox')
    expect(src).toContain('v-if="reqAct && reqAct.ok"')
    expect(src).toContain('ok-variant="primary"')
    expect(src).toContain('@ok="runReqAct"')
    expect(src).toContain('确认后 <b class="text-ink">{{ reqAct.q.fields.length }}</b> 个字段会<b class="text-ink">直接写入主档</b>。')
  })

  it('ap 标记付款整文件 ConfirmBox 清零 (该页无纯确认支)', () => {
    const src = read('src/views/ap/index.vue')
    expect(src).not.toContain('<ConfirmBox')
    expect(src).not.toContain("import ConfirmBox from '@/components/ConfirmBox.vue'")
  })
})

describe('K4 · 必填校验语义保真 (空值不提交, 守卫在 handler 内)', () => {
  it('project 终止: 空原因早退 + 红字「终止原因为必填」', () => {
    const src = read('src/views/project/index.vue')
    expect(src).toContain('if (!termReason.value.trim()) {')
    expect(src).toContain("termErr.value = '终止原因为必填'")
  })

  it('SettleRecordPanel 驳回: 空意见走 biz 层 checkSettleAction 拦截 (红字=rejectMsg)', () => {
    const src = read('src/components/SettleRecordPanel.vue')
    expect(src).toContain("checkSettleAction(raw, 'reject', { note: rejectNote.value })")
    expect(src).toContain('if (bad) { rejectMsg.value = bad; toast(bad, \'err\'); return }')
  })

  it('SupplierChangeTab 驳回支: 空原因早退 + REJECT_REASON_MSG 单源 (确认支不收原因)', () => {
    const src = read('src/components/SupplierChangeTab.vue')
    expect(src).toContain('if (!act.ok && !reqReason.value.trim()) {')
    expect(src).toContain('reqErr.value = REJECT_REASON_MSG')
  })

  it('ap 标记付款: 说明可选无必填守卫, 零可标记行才拦 (提交仅 trim 落库)', () => {
    const src = read('src/views/ap/index.vue')
    expect(src).toContain("markErr.value = '选中的这些都不满足付款前置，没有可标记的'")
    expect(src).toContain('await markPaid(ids, markNote.value.trim())')
  })

  it('三个必填输入点 textarea/input 仍挂 v-model 同名状态 (换壳不换线)', () => {
    for (const [f, m] of [
      ['src/views/project/index.vue', 'v-model="termReason"'],
      ['src/components/SettleRecordPanel.vue', 'v-model="rejectNote"'],
      ['src/components/SupplierChangeTab.vue', 'v-model="reqReason"'],
    ] as const) {
      expect(read(f)).toContain(m)
    }
  })
})
