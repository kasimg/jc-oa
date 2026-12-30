// 抽屉遮罩判脏守卫 (2026-12-22 抽屉遮罩判脏刀):
// 全仓凡用通用 Drawer 壳的 .vue 文件, 要么是表单抽屉 (接 useFormDirty + :dirty), 要么是只读/即时动作/例外清单成员。
// 两个清单只减不增 (接入后即删或移出; 孤儿条目即红), 手法照 tests/drawer-reset-guard.test.ts。
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url))

const listFiles = (dir: string): string[] =>
  readdirSync(join(WEB, dir), { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listFiles(`${dir}/${e.name}`) : (e.name.endsWith('.vue') ? [`${dir}/${e.name}`] : []),
  )

const SHELL_WRAPPERS = new Set(['src/components/SettleWideModal.vue'])

const DRAWER_FILES = (): string[] =>
  [...listFiles('src')].filter((f) => !SHELL_WRAPPERS.has(f) && /<(?:Drawer|SettleWideModal)[\s/>]/.test(readFileSync(join(WEB, f), 'utf8')))

/** 只读详情 / 即时动作类抽屉: 无未保存表单模型, 点遮罩/× 直接关 (dirty 缺省 false) — 只减不增 */
const READONLY = [
  'src/components/ApPayDetailDrawer.vue', // 付款详情只读
  'src/components/ApprovalCtrlLibrary.vue', // 控件库页签/即时添加, 无暂存表单
  'src/components/AttendanceCardPointWifiDrawer.vue', // WiFi 绑定列表, 即时联动
  'src/components/ArInvoiceDetailDrawer.vue', // 发票详情只读 (更正/关联动作另开表单抽屉)
  'src/components/AttendanceMonthlyDetailDrawer.vue', // 月报明细只读
  'src/components/BaseSettleReconModal.vue', // 对账预览只读 + 确认动作
  'src/components/BaseInternalSettleLogsDrawer.vue', // 内部结算更正留痕只读历史
  'src/components/BaseOperatingLedgerTraceDrawer.vue', // 经营台账来源追溯只读汇总（无表单模型）
  'src/components/BoardDrillModal.vue', // 看板下钻只读列表 (搜索/排序 UI 态)
  'src/components/OrgClosedDrawer.vue', // 已关闭部门只读列表
  'src/components/OrgDeptHistoryDrawer.vue', // 部门变更历史只读
  'src/components/OrgPositionHistoryDrawer.vue', // 岗位变更历史只读
  'src/components/PayrollArchivePanel.vue', // 档案详情只读 (版本/打印/删除动作)
  'src/components/PayrollPrintDrawer.vue', // 打印预览只读
  'src/components/PersonnelEmployeeDrawer.vue', // 员工详情只读 + 即时生效动作
  'src/components/PersonnelEntryLinkDrawer.vue', // 入职链接只读/复制
  'src/components/PersonnelEntrySignDrawer.vue', // 入职签署字段只读展示
  'src/components/ProjDailyTab.vue', // 日报明细只读
  'src/components/ProjDetailPriceHistoryDrawer.vue', // 执行计价明细调价记录只读
  'src/components/RecruitmentCandidateDrawer.vue', // 候选人详情只读
  'src/components/RecruitmentTalentpoolDrawer.vue', // 人才库详情只读
  'src/components/ReimDetailDrawer.vue', // 报销详情只读
  'src/components/SysJobRunsDrawer.vue', // 调度运行历史只读
  'src/components/WorkReportDetailDrawer.vue', // 汇报详情只读 (2026-12-24 自 WorkReportList 拆出)
  'src/components/WorkReportWhitelistModal.vue', // 白名单管理即时动作 (搜索/备注不进提交载荷, 无草稿表单)
  'src/views/assets/index.vue', // 资产详情只读 (编辑表单在 AssetFormModal)
  'src/views/contracts/index.vue', // 合同详情只读 (编辑表单在 ContractModal)
  'src/views/timeline/index.vue', // 业务时间线详情只读 (无表单模型)
  'src/views/reconcile/index.vue', // 项目月度对账台账下钻/主体汇总只读 (无表单模型)
  'src/views/reconcileexceptions/index.vue', // 对账异常中心详情只读 (填写说明/财务确认另开弹窗)
  'src/views/pricinghistory/index.vue', // 历史计价台账详情只读 (无表单模型)
  'src/views/base-operating/BasePayrollPerfBreakdownDrawer.vue', // 基地项目绩效核对依据详情只读 (无表单模型)
  'src/views/base-operating/BaseAttendanceMonthlyDetailDrawer.vue', // 基地考勤单人月报明细只读 (无表单模型)
  'src/views/base-daily/BaseDailyDetailDrawer.vue', // 任务量填报本人明细与量结快照只读 (无表单模型)
  'src/views/operating/DrillDrawer.vue', // 经营看板金额下钻只读 (无表单模型)
]

/** 例外: 无条件关闭 (FlowNodeDrawer) / 纯即时动作不含表单模型 / 仅承载已接线子组件的外壳 — 只减不增 */
const EXCEPTION = [
  'src/components/FlowNodeDrawer.vue', // close-on-backdrop 唯一例外 (画布节点浅编辑)
  'src/components/SupplierResendModal.vue', // 重发邀请两步即时动作, 账号选择不进提交载荷
  'src/views/bank/BankParseFlowModal.vue', // 流水剔除即时动作, 无草稿表单
  'src/views/invoices/index.vue', // 仅承载 CustMapPanel 外壳; 表单抽屉在 CustMapPanel 内已接
]

describe('抽屉遮罩判脏接线守卫 (表单抽屉一律接 useFormDirty + :dirty)', () => {
  it('所有 Drawer 消费方: 非只读/例外清单文件必须接 useFormDirty 且 Drawer 传 :dirty 或自带 :before-close 判脏', () => {
    const wired = (src: string): boolean => /\buseFormDirty\b/.test(src)
      && (/:dirty=/.test(src) || (/:before-close=/.test(src) && /\bisDirty\s*\(/.test(src)))
    const bad = DRAWER_FILES().filter((f) => {
      if (READONLY.includes(f) || EXCEPTION.includes(f)) return false
      return !wired(readFileSync(join(WEB, f), 'utf8'))
    })
    expect(bad, `这些 Drawer 用点未接脏判定 (既不在只读/例外清单):\n${bad.join('\n')}\n`
      + '修法: import { useFormDirty } from "@/composables/useFormDirty"; '
      + 'const { isDirty } = useFormDirty(form 或 getter, open 或 getter); <Drawer :dirty="isDirty" ...>。'
      + '确为只读详情/即时动作的登记到 READONLY/EXCEPTION 并写理由。').toEqual([])
  })

  it('只读/例外清单无孤儿: 文件已接脏或不再含 Drawer 即从清单删 (只减不增)', () => {
    const files = DRAWER_FILES()
    const orphanRead = READONLY.filter((f) => !files.includes(f) || /\buseFormDirty\b/.test(readFileSync(join(WEB, f), 'utf8')))
    const orphanExc = EXCEPTION.filter((f) => !files.includes(f) && !f.includes('FlowNodeDrawer'))
    expect([...orphanRead, ...orphanExc], '清单条目已失效 (已接线/已无 Drawer/文件已删), 请删条目 (只减不增)').toEqual([])
    // 重叠条目不重复声明
    expect(READONLY.filter((f) => EXCEPTION.includes(f))).toEqual([])
  })

  it('closeOnBackdrop 唯一例外 FlowNodeDrawer: 其它源码禁自建无条件遮罩关闭', () => {
    const hit = listFiles('src').filter((f) => {
      if (f === 'src/components/Drawer.vue' || f === 'src/components/FlowNodeDrawer.vue') return false
      return /close-on-backdrop|closeOnBackdrop/.test(readFileSync(join(WEB, f), 'utf8'))
    })
    expect(hit, 'closeOnBackdrop 仅 FlowNodeDrawer 例外; 其它抽屉接 useFormDirty + :dirty').toEqual([])
    expect(readFileSync(join(WEB, 'src/components/FlowNodeDrawer.vue'), 'utf8')).toContain('close-on-backdrop')
  })

  it('咬合自检: 夹具未接 useFormDirty 的 Drawer 文件被扫出; 清单内放行', () => {
    const inspect = (f: string, src: string): boolean => {
      if (READONLY.includes(f) || EXCEPTION.includes(f)) return true
      return /\buseFormDirty\b/.test(src)
        && (/:dirty=/.test(src) || (/:before-close=/.test(src) && /\bisDirty\s*\(/.test(src)))
    }
    expect(inspect('src/components/FooDemo.tsx.test', '<Drawer :open="open">x</Drawer>')).toBe(false)
    expect(inspect('src/components/FooDemo.tsx.test', "import { useFormDirty } from '@/composables/useFormDirty'\n<Drawer :dirty=\"isDirty\">x</Drawer>")).toBe(true)
    expect(inspect('src/components/FooDemo.tsx.test', "import { useFormDirty } from '@/composables/useFormDirty'\nif (isDirty()) {}\n<Drawer :before-close=\"onClose\">x</Drawer>")).toBe(true)
    expect(inspect('src/views/assets/index.vue', '<Drawer :open="true">只读</Drawer>')).toBe(true)
  })

  it('二级共享壳 SettleWideModal 透传 :dirty 与 :before-close 到 Drawer', () => {
    const src = readFileSync(join(WEB, 'src/components/SettleWideModal.vue'), 'utf8')
    expect(src).toContain('<Drawer')
    expect(src).toContain(':dirty="dirty"')
    expect(src).toContain(':before-close="beforeClose"')
  })
})