// 抽屉/弹窗「打开即重置」守卫 (2026-11-13 薪酬修毛病刀): 二次打开残留上次填的内容是实测毛病 ——
// 取消关闭后再点新建, 表单还挂着上一单的字。钦定修法 = `src/composables/useResetOnOpen.ts`
// (配方 web/AGENTS.md 写操作弹窗唯一配方)。
// 受检 = 同时带 `defineModel<boolean>('open')` 与 `reactive(...)` 的 .vue (有开关 + 有受控表单值);
// 只读源码文本, 零依赖, 手法照 tests/arch-guard.test.ts。
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { nextTick, ref } from 'vue'
import { describe, expect, it } from 'vitest'
import { useResetOnOpen } from '@/composables/useResetOnOpen'

const WEB = fileURLToPath(new URL('..', import.meta.url))

const listFiles = (dir: string): string[] =>
  readdirSync(join(WEB, dir), { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listFiles(`${dir}/${e.name}`) : (e.name.endsWith('.vue') ? [`${dir}/${e.name}`] : []),
  )

/** 开关与表单值并存 = 会残留的那类弹窗 (reactive<Foo>(…) 与 reactive({…}) 两种写法都算) */
const OPEN_MODEL = /defineModel<boolean>\(\s*['"]open['"]/
const FORM_STATE = /\breactive\s*[<(]/

const inspected = (): string[] =>
  [...listFiles('src/components'), ...listFiles('src/views')]
    .filter((f) => {
      const src = readFileSync(join(WEB, f), 'utf8')
      return OPEN_MODEL.test(src) && FORM_STATE.test(src)
    })

/**
 * 未接入基线 (**只减不增**): 逐个人工复核后接入 `useResetOnOpen` 并把行删掉;
 * 新增条目即红 (新写的弹窗一律照模板带 useResetOnOpen, 别往这里塞)。
 *
 * 已收编出榜 (2026-11-13 薪酬修毛病刀, 行为测试见 payroll-item-modal-reset.test.ts /
 * admin-asset-form-modal-reset.test.ts): PayrollItemModal (旧 watch 只跟 props.editRow 引用,
 * 二次点新建不触发 → 残留; 改 useResetOnOpen + 每次新造的 emptyForm 深拷嵌套数组)、
 * AdminAssetFormModal (旧 watch(open) 只管新增态、watch(editId) 只管换行, 编辑同一行取消再开残留;
 * 改 useResetOnOpen, 全是标量字段无需深拷)。
 */
const NOT_YET = [
  'src/components/ApprovalApplyModal.vue',
  'src/components/ApprovalDetailDrawer.vue',
  'src/components/AssetFormModal.vue',
  'src/components/AssetIssueModal.vue',
  'src/components/AttendanceBalanceAdjustModal.vue',
  'src/components/AttendanceBalanceModal.vue',
  'src/components/AttendanceCardPointModal.vue',
  'src/components/AttendanceCardWifiModal.vue',
  // AttendanceGroupModal 已随薪资设置刀接入 useResetOnOpen (打开即重置；薪资设置已搬出本弹窗)
  // AttendanceLeaveSchemaModal 已随非年假员工分配刀接入 useResetOnOpen (V348)
  'src/components/AttendanceHolidayModal.vue',
  'src/components/AttendanceLeaveTypeModal.vue',
  'src/components/AttendanceMonthlyAdjustModal.vue',
  'src/components/AttendancePunchModal.vue',
  'src/components/AttendanceSchedulePlanModal.vue',
  'src/components/AttendanceShiftModal.vue',
  'src/components/BaseTaskCreateModal.vue',
  'src/components/EcontractFormModal.vue',
  'src/components/OrgDeptCloseModal.vue',
  'src/components/OrgDeptModal.vue',
  'src/components/OrgDeptOpenModal.vue',
  'src/components/OrgJobCategoryModal.vue',
  'src/components/OrgJobChannelModal.vue',
  'src/components/OrgJobGroupModal.vue',
  'src/components/OrgJobLevelBulkModal.vue',
  'src/components/OrgJobLevelModal.vue',
  // 已正确 (2026-11-13 复核): 关闭路径全走 close() → reset(); 若改为接入本 composable 顺手删行
  'src/components/OrgJobPositionModal.vue',
  'src/components/OrgPositionModal.vue',
  'src/components/PayrollArchiveModal.vue',
  'src/components/PayrollMonthlyDetailDrawer.vue',
  'src/components/PayrollSettlementModal.vue',
  'src/components/PersonnelContractEndModal.vue',
  'src/components/PersonnelContractRenewModal.vue',
  'src/components/PersonnelContractSignModal.vue',
  'src/components/PersonnelEmployeeModal.vue',
  'src/components/PersonnelEntryModal.vue',
  'src/components/PersonnelIntentModal.vue',
  'src/components/PersonnelLeaveModal.vue',
  'src/components/PersonnelSubRowDrawer.vue',
  'src/components/PersonnelTransferModal.vue',
  'src/components/RecruitmentCandidateModal.vue',
  'src/components/RecruitmentChannelModal.vue',
  'src/components/RecruitmentInterviewModal.vue',
  // 已正确 (2026-11-13 复核): watch([open, row.id]) 打开即重置; 若改为接入本 composable 顺手删行
  'src/components/RecruitmentInterviewResultModal.vue',
  'src/components/RecruitmentJobModal.vue',
  'src/components/RecruitmentOfferModal.vue',
  // 已正确 (2026-11-13 复核): watch([open, offer.id]) 打开即重置; 若改为接入本 composable 顺手删行
  'src/components/RecruitmentOfferReplyModal.vue',
  'src/components/RecruitmentTalentpoolModal.vue',
  'src/components/RecruitmentTransitionModal.vue',
  'src/components/SocialRecordModal.vue',
  'src/components/SysUserDataScopeDrawer.vue',
  'src/views/kbfiles/KbFileFormDrawer.vue',
  'src/views/task/TaskCreateDrawer.vue',
  'src/views/task/TaskDetailDrawer.vue',
]

describe('抽屉/弹窗打开即重置 (二次打开不残留上次填的内容)', () => {
  it('受检文件一律接入 useResetOnOpen, 未接入的须在基线白名单里', () => {
    const bad = inspected().filter((f) => {
      if (NOT_YET.includes(f)) return false
      return !/\buseResetOnOpen\b/.test(readFileSync(join(WEB, f), 'utf8'))
    })
    expect(bad, `这些弹窗既没接 useResetOnOpen 也不在 NOT_YET, 二次打开会残留上次填的内容:\n${bad.join('\n')}\n`
      + '修法: const open = defineModel… 之后加 useResetOnOpen(open, () => Object.assign(form, { …初值 })), '
      + '编辑态回填也写进这个 factory (照 web/AGENTS.md 写操作弹窗唯一配方)。').toEqual([])
  })

  it('基线白名单无孤儿 — 接入后即删该行 (只减不增)', () => {
    const now = inspected()
    const orphans = NOT_YET.filter((f) => !now.includes(f) || /\buseResetOnOpen\b/.test(readFileSync(join(WEB, f), 'utf8')))
    expect(orphans, `这些条目已接入 useResetOnOpen (或已不是受检形态), 从 NOT_YET 删掉 (只减不增):\n${orphans.join('\n')}`).toEqual([])
  })

  it('钦定样板与配方同步 (样板改了、模板没改 = 抄出来的新弹窗又漏重置)', () => {
    const sample = readFileSync(join(WEB, 'src/components/BankManualModal.vue'), 'utf8')
    const recipe = readFileSync(join(WEB, 'AGENTS.md'), 'utf8')
    expect(sample).toContain('useResetOnOpen')
    expect(recipe).toContain('useResetOnOpen')
  })
})

describe('useResetOnOpen 行为 (打开才重置, 关闭不做事)', () => {
  it('false→true 跑 factory; 关窗与重复开态不跑', async () => {
    const open = ref(false)
    let calls = 0
    const reset = useResetOnOpen(open, () => { calls += 1 })
    expect(calls).toBe(0) // 首挂 (open=false) 不跑 —— 组件初始值已是初值
    open.value = true
    await nextTick()
    expect(calls).toBe(1)
    open.value = false
    await nextTick()
    expect(calls).toBe(1) // 关闭不做事
    open.value = true
    await nextTick()
    expect(calls).toBe(2) // 再次打开再跑一次 = 二次打开不残留
    reset() // 返回的手动 reset 可直接调
    expect(calls).toBe(3)
  })
})
