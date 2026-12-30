// T5 刀2 收官钉 (2026-10-20 拷问定稿): 写操作反馈收成一条链 —— data 层只抛异常、视图只经
// submitWithToast 门面、浮层只用实底令牌。三章各防一种回潮:
//   ① data 层重新长出 {ok,message} 结果对象 (= 视图又要各自判 r.ok, 静默吞错复活)
//   ② 门面消费点退出手写 catch, 或新写反馈点绕开门面自己 try/catch
//   ③ 浮层借回 *-soft 浅底 (原始痛点: 和页面文字重合看不清) / 枚举加了 kind 却漏底色
// 手法照 arch-guard 与 T1-T4: 读源码文本断言, 零依赖。
// hros 沙箱并入 (2026-10-26): throw 钉清单并 hros 十三域数据模块, FACADE 拆 jc-oa 子集与
// hros 清册两档断言, 基线数字为两仓清单并集实测 (71, 2026-10-26 入账)。
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码, readFileSync ENOENT)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const dataFiles = (): string[] =>
  readdirSync(join(WEB, 'src/data'), { withFileTypes: true })
    .filter((e) => e.isFile() && e.name.endsWith('.ts'))
    .map((e) => `src/data/${e.name}`)

describe('T5 · data 层写函数只抛异常, {ok,message} 结果形状禁复活', () => {
  // 形状判据: 同一个对象/类型字面量里 ok 与 message 并肩出现 (旧的 {ok:boolean;message:string}
  // 写结果)。assetCanDelete 那种 {ok,why} 谓词不算 —— 它不是写反馈, 是查询判定。
  const SHAPE = /ok:\s*(?:true|false|boolean)[^}]*\bmessage\b/s
  const HELPERS = /\b(?:okResult|failResult)\b|const\s+fail\s*=/

  it('src/data 全域无 {ok,…message} 写结果字面量与折叠助手', () => {
    for (const f of dataFiles()) {
      const src = read(f)
      expect(src.match(SHAPE) ?? [], f).toEqual([])
      expect(src.match(HELPERS) ?? [], f).toEqual([])
    }
  })

  it('写失败出口一律是 throw (jc-oa 四域 + hros 十三域, 防「改回 return 结果对象」)', () => {
    for (const f of ['src/data/banks.ts', 'src/data/customers.ts', 'src/data/contracts.ts', 'src/data/assets.ts',
      'src/data/org.ts', 'src/data/orgPosition.ts', 'src/data/orgGrade.ts', 'src/data/orgWorkplace.ts',
      'src/data/orgLabel.ts', 'src/data/orgChart.ts', 'src/data/orgExcel.ts',
      'src/data/personnel.ts', 'src/data/personnelIntent.ts', 'src/data/personnelEntryLink.ts', 'src/data/personnelContract.ts', 'src/data/approval.ts', 'src/data/approvalFlowShape.ts', 'src/data/approvalComponents.ts', 'src/data/approvalCustom.ts', 'src/data/attendance.ts', 'src/data/recruitment.ts', 'src/data/payroll.ts', 'src/data/payrollMonthly.ts', 'src/data/econtract.ts', 'src/data/social.ts', 'src/data/adminasset.ts', 'src/data/assetCsv.ts']) {
      expect(read(f), f).toMatch(/throw new (?:Error|ApiError)/)
    }
  })
})

describe('T5 · submitWithToast 是视图写反馈唯一出口 (已收编文件不回退)', () => {
  const FACADE = [
    'src/components/AssetFormModal.vue',
    'src/components/AssetIssueModal.vue',
    'src/components/AssetRepairCloseModal.vue',
    'src/components/BankBatchPanel.vue',
    'src/components/BankManualModal.vue',
    'src/components/BankRulesPanel.vue',
    'src/components/ContractModal.vue',
    'src/components/CustomerDrawer.vue',
    'src/components/ProjDailyModal.vue',
    'src/components/SysAccountDrawer.vue',
    'src/components/SysRoleModal.vue',
    'src/views/bank/BankParseFlowModal.vue',
    'src/views/bank/index.vue',
    'src/views/customer/index.vue',
  ]
  // —— hros 沙箱并入域钦定清册 (coding-write-modal 模板产物; ApprovalDetailDrawer 页面本体只读, 写动作全在弹窗) ——
  const FACADE_HROS = [
    'src/components/OrgDeptModal.vue',
    'src/components/OrgJobCategoryModal.vue',
    'src/components/OrgJobLevelModal.vue',
    'src/components/OrgPositionModal.vue',
    'src/components/PersonnelEmployeeModal.vue',
    'src/components/PersonnelEntryModal.vue',
    'src/components/PersonnelTransferModal.vue',
    'src/components/PersonnelLeaveModal.vue',
    'src/components/PersonnelFormalizeModal.vue',
    'src/components/PersonnelIntentModal.vue',
    'src/components/PersonnelEntryLinkDrawer.vue',
    'src/components/PersonnelContractSignModal.vue',
    'src/components/PersonnelContractRenewModal.vue',
    'src/components/PersonnelContractFinalizeModal.vue',
    'src/components/PersonnelContractEndModal.vue',
    'src/components/PersonnelContractTypeModal.vue',
    'src/components/ApprovalApplyModal.vue',
    'src/components/ApprovalDetailDrawer.vue', // 审批页本体只读 (读面失败手写 toast 进基线), 写动作全在这两枚弹窗
    'src/components/AttendanceGroupModal.vue',
    'src/components/AttendancePunchModal.vue',
    'src/components/AttendanceBalanceModal.vue',
    'src/components/RecruitmentChannelModal.vue',
    'src/components/RecruitmentJobModal.vue',
    'src/components/RecruitmentCandidateModal.vue',
    'src/components/RecruitmentInterviewModal.vue',
    'src/components/RecruitmentInterviewResultModal.vue',
    'src/components/RecruitmentOfferModal.vue',
    'src/components/RecruitmentOfferReplyModal.vue',
    'src/components/RecruitmentTransitionModal.vue',
    'src/components/RecruitmentTalentpoolModal.vue',
    'src/components/PayrollItemModal.vue',
    'src/components/PayrollTemplateModal.vue',
    'src/components/EcontractFormModal.vue',
    'src/components/SocialRecordModal.vue',
    'src/components/AdminAssetFormModal.vue',
    'src/components/AdminAssetReceiveModal.vue',
    'src/views/org/index.vue',
    'src/views/orgpositions/index.vue',
    'src/views/personnel/index.vue',
    'src/views/personnelintent/index.vue',
    'src/views/attendance/index.vue',
    'src/views/recruitment/index.vue',
    'src/views/recruitment/CandidateTab.vue',
    'src/views/recruitment/OfferTab.vue',
    'src/views/recruitment/TalentpoolTab.vue',
    'src/components/PayrollConfigPanel.vue', // 薪酬四列表签写动作 (2026-11-14 菜单重组切片1 从 views/payroll 搬入; 换路径非新增)
    'src/views/econtract/index.vue',
    'src/views/social/index.vue',
    'src/views/adminasset/index.vue',
  ]

  it('每文件 import 门面 + 至少一处调用', () => {
    for (const f of [...FACADE, ...FACADE_HROS]) {
      const src = read(f)
      expect(src, f).toMatch(/import\s*\{[^}]*submitWithToast[^}]*\}\s*from\s*'@\/stores\/toast'/)
      expect(src.match(/await submitWithToast\(/g)?.length ?? 0, f).toBeGreaterThan(0)
    }
  })

  it('门面文件内不再手写 catch + err toast (失败响应已由门面接管; 仅 jc-oa 写弹窗子集, hros 页面读失败 catch 合法)', () => {
    for (const f of FACADE) {
      const src = read(f)
      expect(src.match(/catch\s*\([^)]*\)\s*\{[^}]*toast\([^}]*'err'/gs) ?? [], f).toEqual([])
    }
  })

  it('整页收编的视图裸 toast 清零 (校验红字走门面外的行内错误, 不经 toast)', () => {
    expect(read('src/views/customer/index.vue')).not.toMatch(/\btoast\(/)
  })
})

describe('T5 · 未收编的手写 catch + err toast 基线只减不增 (刀3 模板批量收编的起跑线)', () => {
  // 现存 48 个视图仍自己 try/catch 响失败 (多为「行内红字 + toast 双落」的旧样式)。本批不动它们,
  // 但钉住总量不再涨: 新写反馈点必须走门面; 收编掉一个就下调数字 (显式下调 = review 可见, 同 A6 口径)。
  // 49→48 (2026-10-22): views/assets/index.vue 登记修复确认拆出 AssetRepairCloseModal 同批收编门面。
  // 母仓 48 + 沙箱 71 清单并集, 合并后实测 71 (2026-10-26): 收编掉一个就显式下调 (review 可见, 同 A6 口径)。
  const BASELINE_FILES = 71
  const CATCH_ERR = /catch\s*\([^)]*\)\s*\{[^}]*toast\([^}]*'err'/gs

  const vueFiles = (dir: string): string[] =>
    readdirSync(join(WEB, dir), { withFileTypes: true }).flatMap((e) =>
      e.isDirectory() ? vueFiles(`${dir}/${e.name}`) : (e.name.endsWith('.vue') ? [`${dir}/${e.name}`] : []),
    )

  it('视图层手写 catch+err toast 的文件数不超基线', () => {
    const all = ['src/views', 'src/components', 'portal/src'].flatMap(vueFiles)
    const hits = all.filter((f) => read(f).match(CATCH_ERR))
    expect(hits.length, `收编后请下调基线 (现 ${hits.length}): ${hits.join(', ')}`).toBeLessThanOrEqual(BASELINE_FILES)
  })
})

describe('T5 · 四类枚举 ↔ 实底令牌一一对应, 浮层禁浅底', () => {  it('main.css 四个 --color-toast-* 齐备且值为不透明 6 位色值 (半透明 = 原始痛点)', () => {
    const css = read('src/assets/main.css')
    for (const kind of ['ok', 'err', 'warn', 'info']) {
      const m = css.match(new RegExp(`--color-toast-${kind}:\\s*([^;]+);`))
      expect(m, `缺 --color-toast-${kind}`).not.toBeNull()
      expect(m![1].trim(), `--color-toast-${kind} 必须是不透明 hex`).toMatch(/^#[0-9a-f]{6}$/i)
    }
  })

  it('ToastHost KIND_BG 覆盖 ToastKind 全集 (加枚举漏底色即红)', () => {
    const kinds = (read('src/stores/toast.ts').match(/^export type ToastKind = (.*)$/m)?.[1] ?? '')
      .split('|').map((s) => s.trim().replace(/'/g, '')).filter(Boolean)
    const bg = read('src/components/ToastHost.vue')
    for (const kind of kinds) expect(bg, `KIND_BG 缺 ${kind}`).toContain(`${kind}: 'bg-toast-${kind}'`)
    expect(kinds).toEqual(['ok', 'err', 'warn', 'info'])
  })
})

describe('T5 · 写弹窗配方与生成器不分叉 (web/AGENTS.md 配方节 + gen-modal.mjs 派生)', () => {
  const GEN = 'web/tools/gen-modal.mjs'

  it('配方节在 web/AGENTS.md 中在场且包含核心约束', () => {
    const doc = read('AGENTS.md')
    expect(doc).toContain('submitWithToast')
    expect(doc).toContain('Promise<void>')
    expect(doc).toContain('coding-write-modal')
  })

  it('生成器骨架同样只走门面, 不复活 {ok,message} 与手写 catch', () => {
    const gen = readFileSync(join(WEB, '..', GEN), 'utf8')
    expect(gen).toContain('submitWithToast')
    expect(gen).toMatch(/Promise<void>/)
    expect(gen).not.toMatch(/\bok:\s*(?:true|false|boolean)\b[^]{0,80}?\bmessage\b/s)
    expect(gen).not.toMatch(/catch\s*\([^)]*\)\s*\{[^}]*toast\([^}]*'err'/s)
  })
})
