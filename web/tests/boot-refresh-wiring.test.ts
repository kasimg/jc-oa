import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

// 进页即拉治理刀 (2026-11-11) 守卫: 治理页必须接 useKeepAliveRefresh 且回调含「真重拉」调用。
// 只跑已备忘 boot 的 ensure*Boot(形同缓存)算假接线 (invoices 模式, 2026-11-05 TODO 登记点名
// 「防假接线」)。读源码文本断言, arch-guard 同款零依赖形状; 治理面清单随批扩页, 只增不减。
const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

/** 取 useKeepAliveRefresh(...) 括号内实参源文本 (配对括号; 没接 = 空串, 让锚断言自己红) */
function kafArgs(src: string): string {
  const m = /useKeepAliveRefresh\(/.exec(src)
  if (!m) return ''
  const start = m.index + m[0].length
  let depth = 0
  for (let i = start; i < src.length; i++) {
    const c = src[i]
    if (c === '(') depth++
    else if (c === ')') {
      depth--
      if (depth < 0) return src.slice(start, i)
    }
  }
  return ''
}

/** 治理面清单: 页 → 回调必须引用的真重拉锚 (真 load / refresh / 页签分支调用; ensure*Boot 备忘单飞不算) */
const PAGES: { file: string, anchor: RegExp, why: string }[] = [
  // ──── 批1 财务账务族 ────
  { file: 'src/views/settle/index.vue', anchor: /refreshSettles\(\)/, why: '结算三键露面真发 GET (形状B: 首挂走 onMounted 深链路)' },
  { file: 'src/views/timeline/index.vue', anchor: /reloadTimeline\(\)/, why: '业务时间线露面按当前筛选真发 GET /api/bizTimeline' },
  { file: 'src/views/reconcile/index.vue', anchor: /reloadReconcile\(\)/, why: '项目月度对账台账露面按当前筛选真发台账+主体汇总 GET' },
  { file: 'src/views/reconcileexceptions/index.vue', anchor: /reloadExceptions\(\)/, why: '对账异常中心露面按当前筛选真发异常/待办 GET (详情打开同步刷新)' },
  { file: 'src/views/customers/index.vue', anchor: /refreshCustomerTab\(/, why: '客户主档露面按当前有权签真发 GET' },
  { file: 'src/views/customer/index.vue', anchor: /refreshCustomers\(\)[\s\S]*refreshContracts\(\)/, why: '详情页两域 (主档+合同卡) 一起真发' },
  { file: 'src/views/contracts/index.vue', anchor: /refreshContractTab\(/, why: '合同台账露面按当前有权签真发 GET' },
  { file: 'src/views/acctsubject/index.vue', anchor: /refreshAcct\(\)/, why: '科目/细目映射露面真发 GET' },
  { file: 'src/views/bank/index.vue', anchor: /refreshFin\(\)/, why: '五键快照露面真发 GET (形状B)' },
  { file: 'src/views/coacct/index.vue', anchor: /refreshFin\(\)/, why: '公司账户露面真发 GET' },
  { file: 'src/views/exptree/index.vue', anchor: /refreshFin\(\)/, why: '分类树/映射/挂点露面真发 GET' },
  // ──── 批2 人事审批族 ────
  { file: 'src/views/org/index.vue', anchor: /refreshOrg\(\)/, why: '部门树六键露面真发 GET' },
  { file: 'src/views/orgpositions/index.vue', anchor: /refreshOrg\(\)/, why: '职级/岗位四签露面真发 GET' },
  { file: 'src/views/orgchart/index.vue', anchor: /load\(\)/, why: '架构图全图露面现拉' },
  { file: 'src/views/orglabels/index.vue', anchor: /load\(\)/, why: '标签台账露面现拉' },
  { file: 'src/views/orgsettings/index.vue', anchor: /load\(\)/, why: '组织开关+数据范围露面现拉' },
  { file: 'src/views/orgworkplace/index.vue', anchor: /loadAll\(\)/, why: '区域树/地点/区划露面现拉' },
  { file: 'src/views/approval/index.vue', anchor: /reload\(\)/, why: '三列表按当前页签露面重拉 (形状B)' },
  { file: 'src/views/recruitment/index.vue', anchor: /runJobQuery\(\)|panelEpoch\.value\+\+|loadRecruitmentChannels\(\)/, why: '六签按当前签最小化重拉 (子签 epoch 重挂)' },
  // 薪酬 5 一级/11 二级签壳 (2026-11-14 菜单重组切片1): 列表三签的现筛选重查搬进 PayrollConfigPanel
  // (页壳露面时调面板 reloadActive), 页壳自身按「列表签交给面板 / 其余面板签翻 epoch 重挂」分流
  { file: 'src/views/payroll/index.vue', anchor: /reloadActive\(\)|panelEpoch\.value\+\+/, why: '五签按当前签最小化重拉 (列表三签交面板按现筛选重查, 面板签 epoch 重挂)' },
  // 原 /payslip 页 2026-11-14 薪酬菜单重组切片2 并入 /payroll 电子工资条一级签, 内容搬成
  // components/PayrollSlipPanel.vue 且**不再自接 KAF** (它是面板不是页面): 露面重拉走本页上面那条
  // `panelEpoch.value++` → 面板随 :key 重挂 → onMounted 按生效签现拉, 同 Monthly/Pay 面板口径。
  // 故本清单不留 payslip 条目 (页面已不存在), 治理面由 payroll 页壳那条覆盖。
  { file: 'src/views/social/index.vue', anchor: /reload\(\)/, why: '社保公积金台账露面按现筛选重拉' },
  { file: 'src/views/econtract/index.vue', anchor: /reload\(\)/, why: '电子合同台账露面按现筛选重拉' },
  { file: 'src/views/sysadmin/index.vue', anchor: /syncSystemFromApi\(\)/, why: '系统配置域露面回灌 (形状B)' },
  { file: 'src/views/personnelcare/index.vue', anchor: /loadCareBoard/, why: '关怀四名单露面重拉 (形状B)' },
  { file: 'src/views/personnelcontract/index.vue', anchor: /loadContractStats\(\)|ledgerEpoch\.value\+\+/, why: '概况+台账按当前签露面重拉 (台账签 epoch 重挂)' },
  { file: 'src/views/personneldeparture/index.vue', anchor: /reloadActive\(\)/, why: '待离职/已离职露面按现筛选重拉' },
  { file: 'src/views/personneldynamic/index.vue', anchor: /reloadList\(\)/, why: '人事留痕露面按现筛选重拉' },
  { file: 'src/views/personnelintent/index.vue', anchor: /reloadActive\(\)/, why: '三签露面按现筛选重拉' },
  { file: 'src/views/personnelprobation/index.vue', anchor: /reloadAll\(\)/, why: '试用期三路露面整页重拉' },
  { file: 'src/views/personneltransfer/index.vue', anchor: /reload\(\)/, why: '异动台账露面按现筛选重拉' },
  // ──── 批3 资产行政族 ────
  { file: 'src/views/assets/index.vue', anchor: /refreshAssets\(\)/, why: '资产四键 (台账/流转/维修/预警) 露面真发 GET' },
  { file: 'src/views/adminasset/index.vue', anchor: /reload\(\)/, why: '行政资产台账露面按现筛选重拉 (分页有界读非例外)' },
  { file: 'src/views/attendanceconfig/index.vue', anchor: /panelEpoch\.value\+\+/, why: '五配置签翻 epoch 重挂自拉 (形状B)' },
  { file: 'src/views/kbfiles/index.vue', anchor: /refreshKbfiles\(\)/, why: '公司资料露面真发 GET (形状B: ?focus 一次性引导留 onMounted)' },
  // ──── 批4 假接线专项 (invoices 模式: 只跑已备忘 boot = 形同缓存, 一并修真) ────
  { file: 'src/views/invoices/index.vue', anchor: /refreshArs\(\)[\s\S]*refreshSettles\(\)/, why: '销项/进项两域露面真发 GET (原 boot+bump 假接线修真)' },
  { file: 'src/views/ap/index.vue', anchor: /refreshSettles\(\)[\s\S]*refreshReims\(\)/, why: '付款台账+报销一览露面真发 GET (原 boot+bump 假接线修真)' },
  { file: 'src/views/supplier/index.vue', anchor: /refreshSuppliers\(\)[\s\S]*syncRec\(\)/, why: '供应商详情行露面真发 GET (原 boot+拷表假接线修真, 形状B)' },
  { file: 'src/views/attendanceleave/index.vue', anchor: /loadTypesTab\(\)|balanceEpoch\.value\+\+/, why: '假种/方案/余额/流水四签按当前签补齐真重拉 (原只重拉员工属残缺面)' },
  // ──── 样板页钉语义 (2026-11-05 已修, 锁住防回退) ────
  { file: 'src/views/attendance/index.vue', anchor: /runRangeQuery\(\)|monthlyEpoch\.value\+\+/, why: '样板页: 打卡/日结按现筛选重拉 + 月报签 epoch 重挂' },
]

describe('boot-refresh 治理面逐页锚 (已接 KAF 且回调真重拉, 防假接线复发)', () => {
  for (const { file, anchor, why } of PAGES) {
    it(`${file} — ${why}`, () => {
      const src = read(file)
      expect(src, '页须 import useKeepAliveRefresh').toContain('useKeepAliveRefresh')
      const args = kafArgs(src)
      expect(args, 'useKeepAliveRefresh(...) 括号内实参非空').not.toBe('')
      expect(args, '回调须引用真重拉调用 (只跑备忘 boot = 假接线)').toMatch(anchor)
    })
  }

  it('refreshXxx 域函数落在数据层 (K1 形状: reset 备忘 + await boot)', () => {
    for (const [mod, fn] of [
      ['src/data/settleStore.ts', 'refreshSettles'],
      ['src/data/customers.ts', 'refreshCustomers'],
      ['src/data/contracts.ts', 'refreshContracts'],
      ['src/data/acct.ts', 'refreshAcct'],
      ['src/data/costledger.ts', 'refreshFin'],
      ['src/data/org.ts', 'refreshOrg'],
      ['src/data/assets.ts', 'refreshAssets'],
      ['src/data/kbfiles.ts', 'refreshKbfiles'],
      ['src/data/invoices.ts', 'refreshArs'],
      ['src/data/reimbursements.ts', 'refreshReims'],
      ['src/data/supStore.ts', 'refreshSuppliers'],
    ] as const) {
      const src = read(mod)
      // acct 的 refreshAcct 是同步函数 (清手搓单飞槽), 其余走 async K1 形状
      expect(src, `${mod} 缺 ${fn}`).toMatch(new RegExp(`export (async )?function ${fn}`))
    }
  })
})
