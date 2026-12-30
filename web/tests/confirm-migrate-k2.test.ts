import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

// K2 结构钉: views 六处自绘 fixed 居中确认壳收编 ConfirmBox — 只换壳不改文案。
// 每处钉: ① ConfirmBox import 与 @ok= 在场 ② 该确认点旧壳痕迹(@click= 直调/自绘遮罩/手写按钮行)不在场
// ③ 标题/按钮/一句后果逐字在场 (2026-11-02 提示文案精简: consequence 只留一句后果, 解释分句已删, 不再钉)。
// 注: exptree/project 同文件仍有 K5 范围的表单弹窗自绘壳, 文件级负钉不可用, 只钉本确认点块。

// 取 cwd (= web/, vitest 运行根) 代替 URL.pathname: worktree 路径含中文时 pathname 会 %-编码, readFileSync 找不到 (k3 同款)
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
    file: 'src/views/assets/index.vue',
    handler: 'confirmDelete',
    texts: ['title="删除这条台账"', 'ok-text="确认删除"', 'cancel-text="取消"', '台账删掉之后不可恢复'],
    cleanFile: true,
  },
  {
    file: 'src/views/coacct/index.vue',
    handler: 'doKill',
    texts: ['title="删除公司账户"', 'ok-text="删除"', 'cancel-text="再想想"', '该账号将不再参与互转剔除与贷款识别'],
    cleanFile: true,
  },
  {
    file: 'src/views/exptree/index.vue',
    handler: 'doKill',
    texts: ['title="删除支出分类"', 'ok-text="删除"', 'cancel-text="取消"'],
  },
  {
    file: 'src/views/exptree/index.vue',
    handler: 'doKillMap',
    texts: ['title="删除备注映射"', 'ok-text="删除"', 'cancel-text="取消"', '开头的流水在补认时不再有建议分类'],
  },
  {
    file: 'src/views/project/index.vue',
    handler: 'confirmAdvance',
    texts: ['推进状态：', 'ok-text="确认推进"', 'cancel-text="取消"', ':busy="advBusy"', '推进后本项目进入「'],
  },
  {
    file: 'src/views/supplier/index.vue',
    handler: 'runStatusToggle',
    texts: [':title="`${statusAct.word}供应商', ':consequence="statusAct.consequence"', ':ok-text="statusAct.word"', 'cancel-text="再想想"', ':busy="statusBusy"'],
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

describe('K2 · views 六处内联纯确认弹窗走 ConfirmBox', () => {
  for (const c of CASES) {
    it(`${c.file} @ok="${c.handler}": ConfirmBox 在场 + 自绘壳不在场 + 文案保真`, () => {
      const src = read(c.file)
      expect(src).toContain(`import ConfirmBox from '@/components/ConfirmBox.vue'`)
      expect(src).toContain('<ConfirmBox')
      // 旧壳痕迹不在场: 确认按钮从 @click 直调改走 ConfirmBox 的 @ok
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
