import { describe, expect, it } from 'vitest'
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

// 列表控件统一刀 (2026-11-09 刀1) 防回潮闸: 全仓 .vue 裸 <table 开标签数钉死基线。
// 数据列表一律走 OaTable 统一壳 (列配置 + 双模式分页 + 视口帽内滚 + badge/actions 列类型);
// 新增裸表即红 —— 改用 OaTable; 刀2/3/4 迁移降数后须同步下调 BASELINE (等式钉, 不留配额松弛
// 被新裸表悄悄吃回; 同 A6/guide-hint「降了即删条目」口径)。
// 口径: src + portal/src 全部 .vue 的 `<table` 开标签 (正则 /<table[\s>]/, 跨行属性同计);
// OaTable.vue 自身是壳不计; 打印抽屉等非数据列表的表也计入 (只减口径, 不另开豁免)。
// 存量: 迁移前 205 张 / 133 文件; 刀1 考勤三页 4 文件 -7 → 198 / 129;
// 刀2 批1 (2026-11-10) 组织域 6 文件 -7 → 191; 考勤管理 5 页签 + 壳 -6 → 185;
// 审批中心 3 签 + 社保/电子合同/行政资产 3 台账 -6 → 179;
// 刀2 批2 (2026-11-10) 花名册 -1 / 入职管理 -2 → 176; 合同管理四签 -3 → 173;
// 转正管理 -2 / 离职管理 -2 / 异动记录 -4 / 人事动态 -1 / 关怀通知 -4 → 160;
// 员工详情整页 -2 / 四类同构子表 -4 → 154;
// 员工自助三面板 (我的考勤 -2 / 我的工资条 -2〔展开行首用〕/ 我的单据 -1) → 149
// (ScheduleTab 上半「人员×当月」月历格表留裸表, 见任务计划刀2批1节点名)。
// 刀2 批3 (2026-11-10) 薪酬壳三签 (薪资项目/计薪模板/薪资组) -3 → 146; 月度计薪单 -1 / 操作记录 -1 → 144;
// 员工薪资档案 -1 / 停薪名单 -1 (该页已随停薪功能退役删除) / 离职结算 -1 / 发放批 -1 / 最低工资 -1 → 139;
// 计薪规则五族 -5 / 个税两表 -2 / 年终奖 -1 / 报表三张 -3 → 128;
// 招聘三签 (职位/面试/渠道) -3 / 候选人 -1 / Offer -1 / 人才库 -1 → 122
// (批3 侦察口径 30 张实迁 27: ArchivePanel/PayPanel 抽屉内版本明细与批行明细两表归刀4,
//  SettingsPanel 计税字典档距表留裸表点名, 见任务计划刀2批3节)。
// 刀2 批4 (2026-11-10) 电子工资条三签 -3 → 119 (侦察口径 4 张, 批详情抽屉「批行明细」表在 Drawer 内归刀4);
// 统计分析三页 -6 → 113 (人事报表四张 / 年度分析一张 / 入离趋势一张, 合计行 foot 插槽首用;
//  统计三页为多卡报表仪表盘不挂视口帽, 见任务计划刀2批4节)。
// 刀3 批1 (2026-11-10) 项目列表 -1 (表头排序 API 首用) / 项目详情日报页签 -1 (排序 API 首用) → 111;
// 项目详情基地任务页签 -1 (rowClick 行点击首用) / 供应商与量页签 -1 / 计价配置页签 -1 / 结算申请页签 -1
// (foot 合计行插槽) → 107;
// 基地管理 -1 (rowClick+#empty 图标空态) / 基地详情两表 -2 (rowClick) / 基地任务详情概览两表 -2
// (动态单位列) / 成员页签 -1 / 日报页签 -1 → 100
// (批1 侦察口径 16 张实迁 13: project/index 已付明细与 ProjDailyTab 抽屉内明细两张 Drawer 内表归刀4;
//  BaseSettlesPanel 月结成员表嵌 v-for 结算卡内每卡一张、分页状态按卡持有不可行, 照批3 计税档距表
//  判例留裸表点名, 见任务计划刀3批1节)。
// 刀3 批2 (2026-11-10) 结算管理五签 (结算记录看板/结算单/两张月报/催促看板) -5 → 95
// (结算单表 selectable 勾选列接 OaTable, rows 传当页 pagedBills + total 服务端模式保「全选=当页」语义;
//  PageTabs bounded 页壳挂帽首用 underline 签页); 供应商列表页 -1 (五列表头排序 + 行风险标示 rowClass)
//  → 94; 供应商详情页签 -3 (材料有效期/联系人/收款账户) + 信息变更列表 -1 (详情抽屉内「字段变更」表
//  在 Drawer 内归刀4) + 项目参与记录 -1 (tbody 合计行迁 foot 插槽) + 承接与结算三表 -3 → 86
//  (批2 侦察口径 15 张实迁 14, 见任务计划刀3批2节)。
// 刀3 批3 (2026-11-10) 客户列表 -1 (四列表头排序受控键) / 客户详情关联项目+客户合同 -2 (详情页不挂帽)
//  / 客户名称映射 -1 → 82 (客户详情 ST_BADGE/arBadge 两枚色档下沉 biz, 见任务计划刀3批3节);
// 客户合同台账+要盯的 -2 (页签换装 PageTabs bounded; 明细抽屉「收款节点」表在 Drawer 内归刀4)
//  → 80 (三枚合同色档下沉 biz/contracts, 见任务计划刀3批3节);
// 资产台账+流转记录+维修记录 -3 (十列排序受控键 / 行四钮收编超三收更多 / 台账合计 foot 插槽)
//  → 77 (台账分页档位统一 15→20, 见任务计划刀3批3节);
// 银行流水七表 -7 (账户/流水明细/导入批次/解析规则/悬空告警/待核销/未归类池; 页签换装 PageTabs bounded;
//  未归类池原表只有空态行从不渲染数据行属接线缺陷, 迁移顺修补上 v-for 缺失的数据渲染, 计划档点名)
//  → 70 (支出合计 foot 插槽; 流水表无表头排序, 数据层顺序原样, 见任务计划刀3批3节)。
// 刀3 批4 (2026-11-10) 付款待办 -1 (勾选跨页语义不变, 全选按 rows 全量算) / 应付排期 -1 (原无分页迁后带统一分页)
//  / 每月资金计划三表 -3 (原无分页迁后带统一分页) / 报销单一览 -1 (两列排序受控键) / AP 进项发票 -1
//  (原无分页迁后带统一分页) → 63 (ap 域五文件七表, 见任务计划刀3批4节)。
// 刀3 批4 续: 开票汇总表 -1 (cellStyle 逃生舱 + 12 月份动态列) / 会计科目两表 -2 (树表 cell-name 槽) /
//  公司账户 -1 (三列排序) / 收支看板利润表 -1 / 财务看板已开票透视 -1 / 成本管理两表 -2 → 51
//  (boardfin/FinBoardPanel/FinCostPanel 看板多卡页不挂视口帽, 见任务计划刀3批4节)。
// 刀3 批5 (2026-11-11) 项目进度看板「各项目完成量/合格率/投入人力」表 -1 (原自绘轻量表随壳统一 .tbl 形态;
//  看板多卡页不挂帽; foot 合计插槽; PM 双轴图 toggle 排序不走表头模型原样保留) → 50, 见任务计划刀3批5节。
// 刀3 批5 续: 系统管理域 -6 (账号台账 / 角色维护 / 渠道管理 / 字典台账·打款公司·付款时机;
//  账号与角色分页档位 12→20 统一, 字典表手绘分页条随壳退役, 三态循环排序映射 sortDir 受控键;
//  表头「登录账号 ↕/最后登录 ↕/功能点…↕」为无排序行为的静态词面照原保留, 见任务计划刀3批5节) → 44。
// 刀3 批5 续: 任务中心 -1 (页根挂 page-bounded + PageTabs bounded, 行点击 rowClick, 发起人/目标人列头随签
//  computed 列配置, 深链聚焦 data-taskfocus 锚随 cell-title 槽保留) / 审批记录 -1 (审批中心签内容 flex 链,
//  8 列 minWidth 976, 行「查看」收编 actions) → 42, 见任务计划刀3批5节。
// 刀3 批5 续: 工作汇报列表签 -1 (页壳 workreport/index 挂 page-bounded+PageTabs bounded 为收缩链必经之路,
//  批1 考勤管理壳先例; 「提交人」列随视图 computed 列配置) / 全员统计签 -1 / 支出分类备注映射 -1
//  (行「编辑/删除」收编, scoped .strong 随壳退役) / 公司资料 -1 (focus 锚随 cell-title 槽; 行 icon 钮
//  随壳转文字钮属壳标准行钮收编) → 38 (批5 侦察口径 13 张全迁零留裸), 见任务计划刀3批5节。
// 刀3 批6 (2026-11-11) 供应商门户四页 -5 (结算申请/结算单/我的项目列表/我的计价明细/月度对账;
//  页签列表页挂 page-bounded 手搭收缩链〔portal Tabs 无 bounded, 批3 bank 判例〕;
//  billBadge/stateBadge 两枚门户色档下沉 biz 单源 A3b 基线 -2; 结算单 10 列 minWidth 910)
//  → 33 (侦察口径 6 张实迁 5: 登录页「演示账号」表留裸表 —— 点行自动填账号密码的表单助手
//  非数据台账, 迁壳带出表头与分页条噪音属换壳必变行为, 见任务计划刀3批6节点名)。
// 刀4 批A (2026-11-11) 前序批转刀4 的内联抽屉表 -5: 日报抽屉「数据类型·计价单位」/ 项目详情
//  「已付（现金）明细」/ 供应商变更抽屉「字段变更」/ 合同明细抽屉「收款节点」(tbody 合计迁 foot 插槽) /
//  工资条批详情抽屉「批行明细」(自绘轻量表随壳统一 .tbl 形态, 金额三列左→右 num 归位)
//  → 28 (刀4 maxHeight 模式: 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页,
//  行集随抽屉单据切换 watch 回第一页; 原无空态行的表得壳标准空态词面), 见任务计划刀4节。
// 刀4 批B (2026-11-11) jc-oa 域 Modal/Drawer 内表 -12: 审批轨迹 / 资产导入预览 (max-h[260px] 容器
//  内滚原样 maxHeight 模式) / 资产预警设置 (格内编辑 cell 槽) / 看板下钻两表 (排序归表头 API,
//  供应商钮收编 actions, usePager 退位改具名 shallowRef 对) / 结算单详情两表 (单据行序号展平带 idx,
//  合计迁 foot 恒显) / 结算申请明细 (已改价·手动覆盖副行 cell 槽, 奖惩负红 cell 槽 span) /
//  打款月报下钻两表 (状态色点 cell 槽, 空态外置分支照原) / 项目结算月报下钻 (申请多行首行落单号展平
//  带 first 标记) / 发起结算明细编辑表 (combos 平行数组展平 LineVM 带下标, 六格内编辑 cell 槽)
//  → 16, 见任务计划刀4节。
// 刀4 批C (2026-11-11) hros 残留抽屉 -7: 部门回收站八列 (还原钮收编 actions xs→sm 微差点名) /
//  部门员工四列 (selectable 勾选列接 OaTable, 全选按 rows 全量 = 原语义; 行 hover 底色无对应壳能力
//  随壳退役点名) / 单人计薪单逐列明细 (basis/warning 副行与金额格内编辑 input+保存钮 cell 槽保真) /
//  单人月明细当月日结四列 (首末卡 text-right → num 归位; 31 行默认档两页退化点名) / 组级特殊日期
//  三列 (编辑/删除收编 actions, 删除 disabled 随 deleteBusy 透传) / 候选人抽屉两表 (面试记录/Offer
//  记录只读, Offer 状态徽标悬浮意见走 tip) → 9, 见任务计划刀4节。
// 刀4 批D (2026-11-11) 面板内联表 -2: 工资发放批详情抽屉「批行明细」五列 (金额三列左→右 num 归位) /
//  SysPermPanel 内 SysFieldAclPanel 字段权限表 (组头 colspan 灰条以合成行走 rowClass bg-panel-2 近似
//  原形态, 展开行改 expandedKeys+#expand 槽, 覆盖选择格内 OaSelect/全角色钮 cell 槽原位, usePager
//  最后两处之一退位, 组头占切片行槽每页数据行 9~10 属迁移微差) → 7。**PayrollArchivePanel 版本逐项
//  表复核转留裸** (嵌版本 v-for 块内每版本一张仅 tbody 两列, 迁壳每版本块多出分页条属视觉噪音,
//  批1 BaseSettlesPanel 判例) —— 全仓裸表终值 7 = 永久留裸 6 + 本张, 见任务计划刀4节收官小结。

// (2026-12-30 结算申请详情重构) SettleDetailTable.vue ×1: 跨供应商 rowspan 色块分组 + 全列间竖线 tfoot,
// OaTable 不支持跨行合并单元格, 照 PayrollArchivePanel/ScheduleTab 判例留裸表点名 → 基线 7。

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时同 guide-hint)

const SHELL = 'src/components/OaTable.vue'
const BASELINE = 7

const listFiles = (dir: string, ext: string): string[] => {
  const full = join(WEB, dir)
  return readdirSync(full, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listFiles(`${dir}/${e.name}`, ext) : (e.name.endsWith(ext) ? [`${dir}/${e.name}`] : []),
  )
}

function rawTables(): { total: number; files: string[] } {
  let total = 0
  const files: string[] = []
  for (const f of listFiles('src', '.vue').concat(listFiles('portal/src', '.vue'))) {
    if (f === SHELL) continue
    const n = [...readFileSync(join(WEB, f), 'utf8').matchAll(/<table[\s>]/g)].length
    if (n) {
      total += n
      files.push(`${f} ×${n}`)
    }
  }
  return { total, files }
}

describe('OaTable 收敛 · 全仓裸 <table 只减不增', () => {
  it('统一壳在位 (列表唯一锚点)', () => {
    expect(readFileSync(join(WEB, SHELL), 'utf8')).toMatch(/<table\s+class="tbl"/)
  })

  it('裸表数 = 基线 (新增即红; 迁移降数须同步下调基线)', () => {
    const { total, files } = rawTables()
    const why = total > BASELINE
      ? `新增裸 <table ${total - BASELINE} 张 —— 数据列表一律走 OaTable (列表控件统一刀):\n${files.join('\n')}`
      : `裸表已降到 ${total} 张, 同步下调 BASELINE ${BASELINE} → ${total} (只减不增, 不留配额松弛)`
    expect(total, why).toBe(BASELINE)
  })
})

// ──── 长文本撑行截断 (样式漏网清剿刀A 切片7, 2026-11-18) ────
// 防「截断后看不到全量」回归: 本切片点名文件里, 列配置 tdClass 含 truncate 的列对象必须同对象带
// tip (悬浮全量)。只锚 touched 清单不扫全仓 (既有例外多); cell 槽截断 (内层 truncate + v-oa-tip)
// 形态不在本断言射程 (归人工复核面)。
const TRUNCATE_TIP_FILES = [
  'src/components/PayrollConfigPanel.vue',
  'src/components/AssetRepairTab.vue',
  'src/components/AssetFlowLogTab.vue',
  'src/components/ApprovalTemplateList.vue',
  'src/components/ApprovalDetailDrawer.vue',
  'src/components/FlowRecPanel.vue',
  'src/components/AttendanceBalancePanel.vue',
  'src/components/MyAttendancePanel.vue',
  'src/components/SettleDetailTable.vue',
  'src/components/SettleBillDetailModal.vue',
  'src/components/ProjSettleBatchItemEditor.vue',
  'src/components/SysChannelTab.vue',
  'src/components/PersonnelDetailSubTables.vue',
  'src/views/personneldynamic/index.vue',
  'src/views/personneldeparture/index.vue',
  'src/views/personneltransfer/index.vue',
  'src/views/attendanceleave/index.vue',
  'src/views/kbfiles/index.vue',
  'src/views/econtract/index.vue',
  'src/views/sysadmin/index.vue',
  'src/views/task/index.vue',
  'src/views/messages/index.vue',
]

/** 取源码中含 tdClass 的对象字面量文本 (大括号配对, 跳过字符串/模板串/注释) */
function objectsWithTdClass(src: string): string[] {
  const out: string[] = []
  const stack: number[] = []
  let quote: '"' | "'" | '`' | null = null
  let lineComment = false
  let blockComment = false
  for (let i = 0; i < src.length; i++) {
    const ch = src[i]
    const nx = src[i + 1]
    if (lineComment) { if (ch === '\n') lineComment = false; continue }
    if (blockComment) { if (ch === '*' && nx === '/') { blockComment = false; i++ } continue }
    if (quote) {
      if (ch === '\\') { i++; continue }
      if (ch === quote) quote = null
      continue
    }
    if (ch === '/' && nx === '/') { lineComment = true; i++; continue }
    if (ch === '/' && nx === '*') { blockComment = true; i++; continue }
    if (ch === '"' || ch === "'" || ch === '`') { quote = ch; continue }
    if (ch === '{') stack.push(i)
    else if (ch === '}') {
      const start = stack.pop()
      if (start === undefined) continue
      const text = src.slice(start, i + 1)
      if (text.includes('tdClass')) out.push(text)
    }
  }
  return out
}

/** 截断列缺 tip 的对象文本 (人话截断给出处); 空数组 = 合规 */
function truncateColsWithoutTip(src: string): string[] {
  const bad: string[] = []
  for (const obj of objectsWithTdClass(src)) {
    const m = /tdClass:\s*(?:'([^']*)'|"([^"]*)"|`([^`]*)`)/.exec(obj)
    if (!m) continue
    const val = m[1] ?? m[2] ?? m[3] ?? ''
    if (val.includes('truncate') && !/\btip\s*:/.test(obj)) bad.push(obj.replace(/\s+/g, ' ').slice(0, 160))
  }
  return bad
}

describe('OaTable 长文本列 · 截断必须带 tip', () => {
  it('咬合自检: 有 truncate 无 tip 判红', () => {
    const badSrc = `const cols = [{ key: 'note', title: '备注', text: (r) => r.note, tdClass: 'max-w-[200px] truncate' }]`
    expect(truncateColsWithoutTip(badSrc)).toHaveLength(1)
  })

  it('咬合自检: 带 tip 放行', () => {
    const okSrc = `const cols = [{ key: 'note', title: '备注', text: (r) => r.note, tdClass: 'max-w-[200px] truncate', tip: (r) => r.note }]`
    expect(truncateColsWithoutTip(okSrc)).toEqual([])
  })

  it('切片点名文件: 截断列同对象带 tip (悬浮全量)', () => {
    const bad = TRUNCATE_TIP_FILES.flatMap((f) =>
      truncateColsWithoutTip(readFileSync(join(WEB, f), 'utf8')).map((s) => `${f}: ${s}`))
    expect(bad, `截断列缺 tip —— 加 tip: (r) => <原值>:\n${bad.join('\n')}`).toEqual([])
  })
})
