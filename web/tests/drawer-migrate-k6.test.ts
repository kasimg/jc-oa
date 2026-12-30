// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

// K6 结构钉: components 表单弹窗 4 处自绘 fixed 居中壳收编 Drawer — 只换壳不改表单逻辑。
// 每处钉: ① Drawer 在场且 title/size 接线正确 ② 该弹窗块旧壳痕迹(fixed inset-0 居中框/自绘遮罩/手写按钮行)不在场
// ③ 表单字段 v-model、必填 * 标记、校验红字、提交/取消接线逐字保真 (2026-11-02 提示文案精简: 字段下小字/subtitle 说明句/弹窗内说明框已删, 不再钉)。
// 四文件同批全换, 各加文件级负钉: 整文件自绘居中壳清零(ProjMembersTab 移出确认 K3 已走 ConfirmBox)。
// (SupplierContractTab 发起合同一处随「合同」假台账页签 2026-11-07 下线删除, 4 处 → 3 处)

const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const CASES: Array<{
  file: string
  title: string
  size?: string
  texts: string[]
  // 校验接线(script 侧, 换壳不换线)
  guard: string[]
  cleanFile: boolean
}> = [
  {
    // 新增/编辑银行流水解析规则: 名称/适用账户必填红字, 空值聚焦对应控件
    file: 'src/components/BankRulesPanel.vue',
    title: `:title="ruleForm.id ? '编辑解析规则' : '新增解析规则'"`,
    // 多字段表单(名称/格式/表头行/适用账户/启用) 走缺省 md
    texts: [
      'v-model="ruleForm.name"',
      'ref="ruleNameInp"',
      '规则名称<span class="text-down">*</span>',
      'v-model="ruleForm.format"',
      'v-model.number="ruleForm.headerRows"',
      'ref="ruleAcctInp"',
      'v-model="ruleForm.account"',
      '适用账户<span class="text-down">*</span>',
      'v-model="ruleForm.enabled"',
      '@click="saveRuleForm"',
      '@click="ruleModal = false"',
      '取消',
      '保存',
    ],
    guard: [
      "(badName ? ruleNameInp : ruleAcctInp).value?.focus()",
      "ruleErr.value = badName ? 'name' : badAcct ? 'account' : ''",
    ],
    cleanFile: true,
  },
  {
    // 添加项目成员: 选人单字段走 sm (2026-11-05 统一刀: 原生 select 换装 OaSelect,
    // 候选从模板 v-for 收进 memberOpts computed, 值/标签分离; 2026-11-07 数据源单源刀
    // 候选改 personSource 档案域, 词面随改「从在册员工选择…」)
    file: 'src/components/ProjMembersTab.vue',
    title: 'title="添加成员"',
    size: 'sm',
    texts: [
      '<OaSelect',
      'ref="addSel"',
      'v-model="addOpen.sel"',
      ':options="memberOpts"',
      // 空值槽词面照原 <option value=""> (判据 addOpen.sel 空串同源), 候选 = 在册员工没上卡的人
      "{ v: '', t: '从在册员工选择…' }",
      '...candidates.value.map((m) => ({ v: m, t: m }))',
      '{{ err }}',
      ':disabled="saving"',
      '@click="add"',
      '@click="addOpen.open = false"',
    ],
    guard: [
      "err.value = '请选择要添加的成员'",
      'nextTick(() => addSel.value?.focus())',
      'await addMember(p.id, addOpen.sel)',
    ],
    cleanFile: true,
  },
  {
    // 计价明细 flat 行编辑(1120px 多列, lg): 整组件改造为 Drawer 消费, 对外 API 不变
    file: 'src/components/ProjSupplierPricingModal.vue',
    title: ':title="`计价明细 · ${SUPPLIERS.find((s) => s.id === supId)?.name ?? supId}`"',
    size: 'lg',
    texts: [
      'v-model="x.draft.ap"',
      'placeholder="留空=价未定"',
      ':disabled="!x.draft.checked"',
      '{{ x.draft.checked ? x.row.done : \'—\' }}',
      '已完成量',
      '已有价格区间的条目，在这里改一次就把整条调价历史抹平成一个数了。',
      '{{ err.msg }}',
      ':disabled="saving"',
      '@click="save"',
      '@click="emit(\'close\')"',
    ],
    guard: [
      'await saveSupplierPricing(p.id, props.supId, supName, rows, state.reason)',
      'err.msg = pricingWriteError(e)',
    ],
    cleanFile: true,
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

describe('K6 · components 表单弹窗 3 处走 Drawer', () => {
  for (const c of CASES) {
    it(`${c.file}: Drawer 在场 + 自绘居中壳不在场 + 字段/校验接线保真`, () => {
      const src = read(c.file)
      expect(src).toContain(`import Drawer from '@/components/Drawer.vue'`)
      expect(src).toContain('<Drawer')
      const block = drawerBlock(src, c.title)
      // 该块无自绘遮罩、无居中壳、无手写标题条(壳痕迹)
      expect(block).not.toContain('fixed inset-0')
      expect(block).not.toContain('bg-ink/35')
      expect(block).not.toContain('items-center justify-center')
      // size 选档在场(缺省 md 的处不传, 断言其余档位)
      if (c.size) expect(block).toContain(`size="${c.size}"`)
      if (c.cleanFile) {
        // 四文件同批全换: 整文件自绘居中壳清零(另一弹窗均已走 ConfirmBox)
        expect(src).not.toContain('fixed inset-0')
        expect(src).not.toContain('bg-ink/35')
      }
      // 字段与文案逐字保真
      for (const t of c.texts) expect(src).toContain(t)
      // 校验接线换壳不换线
      for (const g of c.guard) expect(src).toContain(g)
    })
  }
})
