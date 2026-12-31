// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

// K8 结构钉: 纯浏览展示弹窗 4 场景 5 处自绘 fixed 居中壳收编 Drawer — 只换壳不改数据逻辑。
// 每处钉: ① Drawer 在场且 title/size 接线正确 ② 该块旧壳痕迹(fixed inset-0 居中框/自绘遮罩/居中布局)不在场
// ③ 列表渲染/筛选/行内动作接线逐字保真(行内动作是行级动作, 留内容区不迁 #footer)。
// BoardDrillModal 二级补 z-[60] 叠层钉(Z4「富表格二级下钻不合壳」翻案为正式收编);
// BankParseFlowModal / BoardDrillModal 整组件=壳, 加文件级负钉(自绘居中壳清零)。

const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const CASES: Array<{
  file: string
  title: string
  size: string
  texts: string[]
  // 数据接线(script 侧, 换壳不换线)
  guard: string[]
}> = [
  {
    // 流水核销候选: 候选列表行内「确认核销」+ 无单据核销表态区, 行级动作原位留内容区
    file: 'src/views/bank/index.vue',
    title: 'title="核销这笔流水"',
    size: 'lg',
    texts: [
      'v-if="woFlow"',
      '{{ woFlow.date }} · {{ woFlow.payer }} · {{ money(woFlow.amount) }} · {{ woFlow.summary }}',
      'v-for="c in woCandidates"',
      ':key="c.kind + c.docId"',
      '{{ c.docId }} · {{ c.target }} · {{ money(c.amount) }}',
      '@click="doWriteOff(c)"',
      '确认核销',
      'v-model="woProj"',
      'v-model="woNote"',
      '@click="doWriteOffNoDoc"',
      '确认无单据核销',
      '都不挂 —— 无单据核销（强制表态）',
    ],
    guard: [
      'submitWithToast(() => confirmWriteOff(id, c)',
      'submitWithToast(() => confirmWriteOffNoDoc(id, { proj: woProj.value, note: woNote.value })',
    ],
  },
  {
    // 支出流水解析流程: 四段清洗标题+退款候选行内剔除, 整组件改造对外 emit close 不变 (2026-11-02 提示文案精简: subtitle 只留流程句, 黑话括号与段说明已删)
    file: 'src/views/bank/BankParseFlowModal.vue',
    title: 'title="支出流水解析流程"',
    size: 'lg',
    texts: [
      '导入 → 剔除互转 → 剔除退款 → 贷款拆分 → 落「待核销」',
      '① 公司账户互转（自动剔除）',
      '② 退款候选（财务确认后剔除）',
      '③ 贷款流水拆分',
      '④ 存量待补认分类',
      'v-for="c in candidates"',
      '{{ c.olderSummary }}',
      '{{ c.newerSummary }}',
      '{{ money(c.amount) }}',
      '@click="exclude(c.flowId)"',
      '确认为退款并剔除',
      '没有待确认的退款候选',
    ],
    guard: [
      'const candidates = computed(() => refundCandidates())',
      'submitWithToast(() => excludeRefund(flowId)',
    ],
  },
  {
    // 已付(现金)明细: OaTable 列配置五列 (刀4批A 迁壳), 合计+关闭进 #footer
    file: 'src/views/project/index.vue',
    title: 'title="已付（现金）明细"',
    size: 'lg',
    texts: [
      ':open="paidOpen"',
      'v-model:page="paidPage"',
      'v-model:page-size="paidPageSize"',
      ':cols="paidCols"',
      ':rows="paidRows"',
      ':row-key="(r: ProjPaidRow) => r.billId"',
      'empty-text="本项目还没有支付成功的结算单"',
      '合计 <b class="num text-ink">{{ money(paidCash) }}</b> 元',
    ],
    guard: [
      'const paidCols = PROJECT_PAID_COLS',
      'const paidCash = computed(() => (p.value ? projPaidCash(p.value.id) : 0))',
      'return p.value ? projPaidRows(p.value.id) : []',
    ],
  },
  {
    // 看板下钻主壳: 搜索+列排序+分页+行内「供应商」钮原样 (刀2c ListPane 化: 搜索归筛选签值袋、
    // 名称链接退役改 :row-click 整行进项目详情, 跳转目标同原 RouterLink)
    file: 'src/components/BoardDrillModal.vue',
    title: ':title="title"',
    size: 'lg',
    texts: [
      ':open="open"',
      '{{ rows.length }} 个项目 · {{ from }} ~ {{ to }} · {{ subTail }}',
      'v-model:search="search"',
      ':header-filter="false"',
      'search-enabled',
      '@reset="clearFilter"',
      '@sort="toggleSort"',
      ':cols="drillCols"',
      ':rows="sorted"',
      ':row-key="(r: BoardDrillRow) => r.id"',
      ':row-click="(r: BoardDrillRow) => goProject(r.id)"',
      "acts: () => [{ k: 'sup', t: '供应商', icon: 'users' }]",
      'v-model:page="page"',
      'v-model:page-size="pageSize"',
      '没有符合条件的项目',
    ],
    guard: [
      'supProj.value = PROJECTS.find((p) => p.id === r.id) ?? null',
      'watch(() => props.open, (v) => {',
    ],
  },
]

// 取 title 接线所在 Drawer 块 (起点 = title 属性前最近的 <Drawer, 终点 = 配对 </Drawer>)
function drawerBlock(src: string, title: string): string {
  const at = src.indexOf(title)
  expect(at, `${title} 不在场`).toBeGreaterThan(-1)
  const start = src.lastIndexOf('<Drawer', at)
  expect(start, 'Drawer 开标签不在场').toBeGreaterThan(-1)
  const end = src.indexOf('</Drawer>', at)
  expect(end, 'Drawer 收标签不在场').toBeGreaterThan(-1)
  return src.slice(start, end)
}

describe('K8 · 展示弹窗 4 场景 5 处走 Drawer', () => {
  for (const c of CASES) {
    it(`${c.file}: Drawer 在场 + 旧壳痕迹不在场 + 数据接线保真`, () => {
      const src = read(c.file)
      expect(src).toContain(`import Drawer from '@/components/Drawer.vue'`)
      expect(src).toContain('<Drawer')
      const block = drawerBlock(src, c.title)
      // 该块无自绘遮罩、无居中壳、无手写标题条(壳痕迹)
      expect(block).not.toContain('fixed inset-0')
      expect(block).not.toContain('bg-ink/35')
      expect(block).not.toContain('bg-ink/50')
      expect(block).not.toContain('items-center justify-center')
      expect(block).toContain(`size="${c.size}"`)
      // 列表渲染/筛选/行内动作接线逐字保真
      for (const t of c.texts) expect(src).toContain(t)
      // 数据接线换壳不换线
      for (const g of c.guard) expect(src).toContain(g)
    })
  }

  it('BoardDrillModal 二级: z-[60] 叠层抽屉 + 整文件自绘居中壳清零', () => {
    const src = read('src/components/BoardDrillModal.vue')
    const block = drawerBlock(src, ':title="`供应商明细：${supProj.name}`"')
    expect(block).toContain('z-index="z-[var(--z-modal-popover)]"')
    expect(block).toContain('size="lg"')
    expect(block).toContain('@click="closeSup"')
    expect(src).toContain(':rows="supRows"')
    expect(src).toContain('text: (r) => money(r.ap)')
    expect(src).toContain('共 {{ supProj.parties.length }} 家供应商 · {{ supRows.length }} 条计价明细')
    // 两处壳全换: 文件级负钉(自绘居中壳清零)
    expect(src).not.toContain('fixed inset-0')
    expect(src).not.toContain('bg-ink/35')
    expect(src).not.toContain('bg-ink/50')
    expect(src).not.toContain('shadow-overlay')
    expect(src).not.toContain('max-h-[92vh]')
    // 壳语义: 旧顶栏纯图标 X 关闭钮清零; footer「X + 关闭」按钮两形态合规, 不在负钉射程
    expect(src).not.toMatch(/<X[^>]*\/>\s*<\/button>/)
  })

  it('BankParseFlowModal 整文件自绘居中壳清零', () => {
    const src = read('src/views/bank/BankParseFlowModal.vue')
    expect(src).not.toContain('fixed inset-0')
    expect(src).not.toContain('bg-ink/35')
    expect(src).not.toContain('shadow-overlay')
    expect(src).not.toContain('max-h-[92vh]')
    expect(src).not.toContain('items-center justify-center')
    // 壳语义: 旧顶栏纯图标 X 关闭钮清零; footer「X + 关闭」按钮两形态合规, 不在负钉射程
    expect(src).not.toMatch(/<X[^>]*\/>\s*<\/button>/)
  })
})
