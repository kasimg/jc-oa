// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { createPinia } from 'pinia'
import { createApp, nextTick } from 'vue'

// 行为钉显式降 mock 轨 (z2c-f/z4 同款): SETTLE_BILLS 种子只在 mock 轨落位
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

// K7 结构钉: 存量贴边自绘壳收编 (SettleBillActModal 双形态 / ProjEditDrawer 自绘主壳)
// + BankRulesPanel Plus·Search 漏 import 暗病修。
// (ReimDetailDrawer 定档二级抽屉格随刀3切片②写端点退役删除。)
// 每处钉: ① Drawer 在场且 title/size/zIndex 接线正确 ② 旧壳痕迹(自绘遮罩/居中框/贴边面板)不在场
// ③ 字段·必填 * ·校验红字·提交/取消接线逐字保真。
// 附行为钉: SettleBillActModal mark/repay 旧结构被包在 v-if=isDrawer 外壳里实际弹不出来, 收编后挂载必须真能出场。

const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

describe('K7 · SettleBillActModal 贴边自绘壳 → 通用 Drawer', () => {
  it('双形态两枚 Drawer 都在场且 z-[60] + 贴边自绘壳清零 + 对外 API 不变', () => {
    const src = read('src/components/SettleBillActModal.vue')
    expect(src).toContain("import Drawer from '@/components/Drawer.vue'")
    // isDrawer 四动作: md 档 + z-[60](盖住结算单详情抽屉)
    const block = drawerBlock(src, ':title="title"')
    expect(block).toContain(':open="!!bill && !!act && isDrawer"')
    expect(block).toContain('size="md"')
    expect(block).toContain('z-index="z-[var(--z-modal-popover)]"')
    // mark/repay: sm 档 + z-[60], 且不再嵌在旧 v-if=isDrawer 外壳里
    expect(src).toContain(':open="!!bill && !!act && !isDrawer"')
    expect(src).toContain('size="sm"')
    expect(src).not.toContain('v-if="bill && act && isDrawer"') // 旧外壳清零
    // 贴边自绘壳痕迹清零
    expect(src).not.toContain('fixed inset-0')
    expect(src).not.toContain('bg-ink/35')
    expect(src).not.toContain('bottom-0 right-0 top-0')
    expect(src).not.toContain(":style=\"{ width }\"")
    // 对外 API 不动: 消费方零感知
    expect(src).toContain("defineProps<{ act: BillActKey | '', bill: SettleBill | null }>()")
    expect(src).toContain("defineEmits<{ close: []; saved: [] }>()")
    // 字段/上传/校验接线保真 (2026-12-11 账户发起时绑: 审批格只读展示, 旧选账户下拉退役;
    // V296 分次付款: mark 格改日期+金额登记, 旧成功/失败下拉退役)
    expect(src).not.toContain('v-model="aprAcct"')
    expect(src).not.toContain('v-model="markResult"')
    for (const t of [
      '收款账户（供应商发起时绑定）',
      '收款银行：',
      '银行行号：',
      '收款账号：',
      '开户名：',
      'v-model="note"',
      '`bill-act-${g.k}-input`',
      '@change="onFiles($event, g.k)"',
      'v-model="payDate"',
      'v-model="payAmount"',
      'label="付款日期"',
      'label="本次付款金额（元）"',
      'required',
      '@click="removeFile(g.k, i)"',
      '{{ err }}',
      '@click="run()"',
    ]) expect(src).toContain(t)
    expect(src).not.toContain('addDemoFiles')
    expect(src).not.toContain('演示材料')
    // footer 五枚动作钮逐字保真
    for (const t of ['审批通过', '退回', '提交确认', '确认并生成待付款', '驳回', '取消']) expect(src).toContain(t)
  })

  it('行为钉: act=mark 挂载真能出场(旧结构包在 v-if=isDrawer 外壳里弹不出来; V296 登记付款形态)', async () => {
    const { default: SettleBillActModal } = await import('@/components/SettleBillActModal.vue')
    const { SETTLE_BILLS } = await import('@/data/settles')
    localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
    const app = createApp(SettleBillActModal as never, { act: 'mark', bill: SETTLE_BILLS[0] })
    app.use(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await nextTick()
    const html = el.innerHTML
    expect(html).toContain('登记付款') // title
    expect(html).toContain('z-[60]') // 叠层档
    expect(html).toContain('width: 560px') // sm 档
    expect(html).toContain('付款日期') // mark 特有日期格
    expect(html).toContain('本次付款金额') // mark 特有金额格
    expect(html).toContain('确定')
    app.unmount()
    el.remove()
  })

  it('行为钉: act=aprOk 只读展示单上绑定账户 (2026-12-11 旧选账户下拉退役)', async () => {
    const { default: SettleBillActModal } = await import('@/components/SettleBillActModal.vue')
    const { SETTLE_BILLS } = await import('@/data/settles')
    localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
    const bill = SETTLE_BILLS.find((b) => b.acct)!
    const app = createApp(SettleBillActModal as never, { act: 'aprOk', bill })
    app.use(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await nextTick()
    const html = el.innerHTML
    expect(html).toContain('财务审批结算单')
    expect(html).toContain('收款账户（供应商发起时绑定）')
    expect(el.textContent).toContain('收款银行：')
    expect(el.textContent).toContain(bill.bank)
    expect(el.textContent).toContain(bill.acct)
    expect(html).not.toContain('绑定收款账户') // 旧选账户格清零
    app.unmount()
    el.remove()
  })
})

describe('K7 · ProjEditDrawer 自绘主壳收编(K1 登记候选核实)', () => {
  it('整文件走通用 Drawer(xl) + 自绘主壳清零 + 字段/校验/保存接线保真', () => {
    const src = read('src/components/ProjEditDrawer.vue')
    expect(src).toContain("import Drawer from '@/components/Drawer.vue'")
    const block = drawerBlock(src, 'title="维护项目信息"')
    expect(block).toContain(':open="open && project !== null"')
    expect(block).toContain('size="xl"') // 宽屏计价双表弹窗统一走 xl 档
    expect(block).toContain('@close="emit(\'close\')"')
    // subtitle 数据句保留 (2026-11-02 提示文案精简: 尾部说明分句已删)
    expect(block).toContain('{{ project?.name }} · {{ project?.id }}')
    // 自绘主壳痕迹清零(整文件原来就是自绘壳, 无二级壳)
    expect(src).not.toContain('fixed inset-0')
    expect(src).not.toContain('bg-ink/35')
    expect(src).not.toContain('w-[860px]')
    // 字段/校验/保存接线保真 (宽屏双表共享 ProjPricingWorkspace)
    for (const t of [
      'projBaseMissing(',
      'focusFirstEmpty',
      'ref="nameInp"',
      'ref="pmPick"',
      'ref="bizPick"',
      'ref="startInp"',
      'ref="stagePick"',
      'v-model="form.started"',
      'v-model="stageSel"',
      'loadPricingConfig()',
      '<ProjPricingWorkspace',
      '@add-row="addRow"',
      '@del-row="delRow"',
      '{{ err }}',
      '@click="save"',
      ':disabled="saveDisabled"',
    ]) expect(src).toContain(t)
  })
})

describe('K7 · bank 签级钮图标漏 import 暗病修 (刀4 钮迁页头后)', () => {
  it('页头 batch/rules 两签钮: <Upload>/<Plus> 在 views/bank/index.vue 有 lucide import 且经 useTopbarActions 使用', () => {
    const src = read('src/views/bank/index.vue')
    expect(src).toContain("import { Crosshair, Plus, Upload } from 'lucide-vue-next'")
    expect(src).toContain("label: '上传银行流水', icon: Upload")
    expect(src).toContain("label: '新增规则', icon: Plus")
    // 面板内手拼搜索退役 (ListPane 化), <Search> 手拼放大镜与漏 import 面不再回来
    const rules = read('src/components/BankRulesPanel.vue')
    expect(rules).not.toContain('<Search class="absolute left-2.5')
    const batch = read('src/components/BankBatchPanel.vue')
    expect(batch).not.toContain('<Search class="absolute left-2.5')
  })
})

// 取 title 接线所在 Drawer 块 (起点 = title 属性前最近的 <Drawer, 终点 = 配对 </Drawer>; K6 同款)
function drawerBlock(src: string, title: string): string {
  const at = src.indexOf(title)
  expect(at, `${title} 不在场`).toBeGreaterThan(-1)
  const start = src.lastIndexOf('<Drawer', at)
  expect(start, 'Drawer 开标签不在场').toBeGreaterThan(-1)
  const end = src.indexOf('</Drawer>', at)
  expect(end, 'Drawer 收标签不在场').toBeGreaterThan(-1)
  return src.slice(start, end)
}
