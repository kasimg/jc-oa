// list-guard.test.ts — 列表竞态守卫门禁 (G 刀 2026-11-11, 形态照 guide-hint 词面闸先例: 基线只减不增)
// 规则: data 层与组件里「async load/fetch/reload 函数」的文件必须引用 reqSeq 竞态守卫
//   (utils/reqSeq.ts: 晚到响应丢弃, 不覆盖新态; A 刀四先例 personnelRoster/payrollMonthly/
//   attendance/PayrollArchiveModal)。扫描口径 = 文件含 `async function <name>` 且 name 以
//   load/fetch/reload 开头 —— 误报(有函数无竞态面/写操作/预取)允许留在基线, 漏报由「文件
//   粒度整文件引用」兜底: 接守卫即删条, 想绕门禁必须整文件不写 load 函数, 不可能。
// 基线 39 条 = G 刀收尾时已收 119 处〔四批 commit〕后的余量, 只减不增; 清零后基线数组留空全禁。
import { expect, test } from 'vitest'
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'

const ROOT = join(import.meta.dirname, '..', 'src')

// 基线 (文件相对 src/ 路径): 存量无守卫的 load 函数文件, 逐文件清 → 逐条删, 只减不增
const BASELINE: string[] = [
  'data/approval.ts', 'data/base.ts', 'data/checkinsim.ts',
  'data/entryForm.ts', 'data/personnel.ts', 'data/personnelDashboard.ts', 'data/personnelDetail.ts',
  'data/personnelEntryLink.ts', 'data/personnelStatistics.ts', 'data/projects.ts',
  'data/selfAttendance.ts', 'data/selfPayroll.ts', 'data/supplierDraft.ts', 'data/sysadmin.ts',
  'data/systemMsgTpl.ts',
  'components/ApprovalLeaveFields.vue',
  'components/AttendanceBalancePanel.vue',
  'components/AttendanceSpecialDayDrawer.vue', 'components/FlowNodeDrawer.vue',
  'components/PayrollReportPanel.vue',
  'components/PersonnelContractSignModal.vue',
  'components/PersonnelDepartureApplyModal.vue', 'components/PersonnelEntryLinkDrawer.vue',
  'components/SettleUrgeModal.vue', 'components/SysCheckinSimTab.vue',
  'components/SysFieldAclPanel.vue', 'components/SysMsgTplTab.vue',
]

function violations(): string[] {
  const out: string[] = []
  for (const dir of ['data', 'components']) {
    const ext = dir === 'data' ? '.ts' : '.vue'
    for (const f of readdirSync(join(ROOT, dir))) {
      if (!f.endsWith(ext)) continue
      const rel = `${dir}/${f}`
      const text = readFileSync(join(ROOT, dir, f), 'utf8')
      if (new RegExp(`async function (load|fetch|reload)`).test(text) && !text.includes('reqSeq')) {
        out.push(rel)
      }
    }
  }
  return out.sort()
}

test('load 函数文件必须接 reqSeq 竞态守卫 — 新茬即红', () => {
  const now = violations()
  const fresh = now.filter((f) => !BASELINE.includes(f))
  expect(fresh, `新文件缺竞态守卫 (接 reqSeq 后从本测试的 BASELINE 之外消失即过): ${fresh.join(', ')}`).toEqual([])
})

test('守卫基线只减不增 — 条目必须仍真实违规, 修好即删条', () => {
  const now = new Set(violations())
  const stale = BASELINE.filter((f) => !now.has(f))
  expect(stale, `基线条目已不违规 → 从 BASELINE 删掉该条 (只减不增): ${stale.join(', ')}`).toEqual([])
})
