// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

// K5 结构钉: views 内联表单弹窗 5 处自绘 fixed 居中壳收编 Drawer — 只换壳不改表单逻辑。
// 每处钉: ① Drawer 在场且 title/size 接线正确 ② 该弹窗块旧壳痕迹(fixed inset-0 居中框/自绘遮罩/手写按钮行)不在场
// ③ 表单字段 v-model、必填 * 标记、校验红字、提交/取消接线逐字保真 (2026-11-02 提示文案精简: 字段下小字/弹窗顶部说明/subtitle 说明句已删, 不再钉)。
// exptree 三处全换, 加文件级负钉: 整文件自绘居中壳清零(确认弹窗 K2 已走 ConfirmBox)。

const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const CASES: Array<{
  file: string
  title: string
  size?: string
  texts: string[]
  // 校验接线(script 侧, 换壳不换线)
  guard: string[]
  // 文件级负钉: 该文件已无任何自绘遮罩壳
  cleanFile?: boolean
}> = [
  {
    // 新增/重命名支出分类: 名称 input 必填, 空值聚焦 nameInp
    file: 'src/views/exptree/index.vue',
    title: `:title="editing.isNew ? '新增分类' : '重命名分类'"`,
    size: 'sm',
    texts: [
      'v-model="editing.name"',
      'ref="nameInp"',
      '名称 <span class="text-down">*</span>',
      'disabled',
      ':value="editing.pid ? pathOf(editing.pid) : \'（一级分类）\'"',
      '@click="save"',
      '@click="editing = null"',
      '确定',
    ],
    guard: [
      "err.value = '名称不能为空'",
      'nameInp.value?.focus()',
    ],
    cleanFile: true,
  },
  {
    // 调整单据分类挂点: 挂点双键 OaSelect (2026-11-05 全仓统一刀换装, option 词面改钉 options 拼装接线;
    // 2026-11-02 提示文案精简: 说明框与字段下 h.desc 小字已删)
    file: 'src/views/exptree/index.vue',
    title: 'title="调整单据分类挂点"',
    texts: [
      'v-model="hookDlg[h.k]"',
      ':options="hookSelectOpts"',
      'hookOptions.value.map((x) => ({ v: x.id, t: pathOf(x.id) }))',
      '{{ h.t }}',
      '{{ hookErr }}',
      '@click="saveHooks"',
      '@click="hookDlg = null"',
      '保存挂点',
      '取消',
    ],
    guard: ['hookErr.value = checkHooks(hookDlg.value, EXP_TREE)'],
    cleanFile: true,
  },
  {
    // 新增/编辑备注映射: 备注 input maxlength=40 + 末级分类 OaSelect (2026-11-05 全仓统一刀换装) + 遮蔽警示
    file: 'src/views/exptree/index.vue',
    title: `:title="me.exist ? '编辑备注映射' : '新增备注映射'"`,
    texts: [
      'v-model="mf.note"',
      'maxlength="40"',
      '银行流水备注 <span class="text-down">*</span>',
      'v-model="mf.node"',
      ':options="leafSelectOpts"',
      '映射到 <span class="text-down">*</span>',
      '{{ shadowWarn }}',
      '@click="saveMap"',
      '@click="me = null"',
      '确定',
    ],
    guard: ['await expMapSave({ note: mf.note, node: mf.node }, me.value?.exist ?? null)'],
    cleanFile: true,
  },
  {
    // 发布公告: 标题 input(回车提交) + 受众/外部渠道 OaSelect (2026-11-05 全仓统一刀换装) + 内容 textarea
    file: 'src/views/messages/index.vue',
    title: 'title="发布公告"',
    texts: [
      'v-model="form.title"',
      '@keyup.enter="saveNotice"',
      '标题 <span class="text-down">*</span>',
      'v-model="form.audience"',
      '受众 <span class="text-down">*</span>',
      'v-model="form.channel"',
      'v-model="form.body"',
      '内容 <span class="text-down">*</span>',
      '{{ err }}',
      ':disabled="saving"',
      "{{ saving ? '发布中…' : '发布' }}",
      '@click="noticeOpen = false"',
    ],
    guard: [
      'await publishNotice(form.title, form.body, form.audience)',
      'if (saving.value) return',
    ],
  },
  {
    // 重置账号密码: password input 必填
    file: 'src/views/sysadmin/index.vue',
    title: ':title="`重置密码：${resetTarget.user}`"',
    size: 'sm',
    texts: [
      '{{ resetTarget.name || \'—\' }}',
      'v-model="resetPw"',
      'type="password"',
      '新密码 <span class="text-down">*</span>',
      'placeholder="至少 6 位"',
      '登录失败计数与锁定状态一并清零',
      '{{ resetErr }}',
      '@click="doReset"',
      '@click="resetTarget = null"',
    ],
    guard: ['await resetAccountPassword(target.id, resetPw.value)'],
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

describe('K5 · views 内联表单弹窗 5 处走 Drawer', () => {
  for (const c of CASES) {
    it(`${c.file} ${c.title.slice(0, 30)}…: Drawer 在场 + 自绘居中壳不在场 + 字段/校验接线保真`, () => {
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
        // exptree 三处全换: 整文件自绘居中壳清零(K2 确认弹窗已走 ConfirmBox)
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
