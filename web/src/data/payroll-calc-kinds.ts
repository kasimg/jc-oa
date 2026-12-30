/**
 * 工资项目计算类型能力表 (自 data/payroll.ts 拆出保 800 行线, 同 data/filters/payroll.ts 先例;
 * 引用方仍可 `from '@/data/payroll'` 取到 —— 原文件 re-export)。
 *
 * 镜像后端能力表 PayrollItemValueKindEnum, 码值钉同: lockedCategory = 方向锁 (null = 应发/扣项自选);
 * config = 项目配置位 (审批「假种绑定」对应物); selfCreatable = 自建可选 (个税只由系统播种)。
 * 规则闸以后端 SAL-1114~1117 为准, 这里只驱动表单。
 */
export interface CalcKind {
  code: number
  label: string
  hint: string
  lockedCategory: number | null
  config: 'none' | 'dayWageBase' | 'fullAttendance' | 'overQty' | 'rateBase' | 'hourWageBase' | 'statSources'
  selfCreatable: boolean
}

/** 固定值 (缺省类型; 脏码兜底) */
const CALC_KIND_FIXED: CalcKind = {
  code: 1, label: '固定值', hint: '金额来自定薪档案或项目配置值，月度单可手改', lockedCategory: null, config: 'none', selfCreatable: true,
}

export const CALC_KINDS: readonly CalcKind[] = [
  CALC_KIND_FIXED,
  { code: 3, label: '个税', hint: '财务申报后在月度单里手填税额; 该列不进应税/应发, 直接计入实发扣减', lockedCategory: 2, config: 'none', selfCreatable: false },
  { code: 4, label: '工龄工资', hint: '入职满几年 × 工龄系数（本项配置，未配按 50 元/年）', lockedCategory: 1, config: 'none', selfCreatable: true },
  { code: 5, label: '事假扣除', hint: '事假天数 × 日工资（日工资 = 所选基数项合计 ÷ 全月应出勤天数）', lockedCategory: 2, config: 'dayWageBase', selfCreatable: true },
  { code: 6, label: '病假扣除', hint: '病假天数 × 日工资 × 病假比例（本项配置，未配按 0.4）', lockedCategory: 2, config: 'dayWageBase', selfCreatable: true },
  { code: 7, label: '全勤奖扣除', hint: '按全勤条件扣所选全勤奖项（事假超 1 天 / 旷工 / 迟到早退超 1 次全扣，恰 1 次扣 10%）；日报扣款独立为「日报扣款」类型', lockedCategory: 2, config: 'fullAttendance', selfCreatable: true },
  { code: 8, label: '加班补助', hint: '考勤封账折钱分钟 ÷ 60 × 加班时薪（本项配置，未配按 30 元/小时）', lockedCategory: 1, config: 'none', selfCreatable: true },
  // D 刀 kind 9 (V234): 超量绩效 = 任务量结超量值 × 单位单价求和; 事实源 = 基地任务点结量 (定稿闸)
  { code: 9, label: '超量绩效', hint: '按任务量结的超量值 × 单位单价求和（先到基地任务点结量才能算）；绑定项目一一对应，单位清单自动取自该项目计价配置', lockedCategory: 1, config: 'overQty', selfCreatable: true },
  // C 刀 kind 10 (V232): 月中入职折算以扣减行表达, 纯日历口径零参数 (无配置段)
  { code: 10, label: '入职折算扣款', hint: '月中入职当月：固定应发合计 ×（全月应出勤 − 在职应出勤）÷ 全月应出勤；整月在职为 0', lockedCategory: 2, config: 'none', selfCreatable: true },
  // 1a 刀 kind 11 (V248): 五险并入薪资项目 —— 金额 = 基数项目列值 × 比例, 比例可通讯组覆写
  { code: 11, label: '比例×基数', hint: '五险一金类：金额 = 所绑基数项目的值 × 比例（如社保基数 5025 × 养老个人 8% = 402）；比例住本项配置，可按薪资组（总部/各基地）覆写', lockedCategory: null, config: 'rateBase', selfCreatable: true },
  // 1c 刀 kind 12 (V250): 计时工资 —— 时薪住档案, 月工时 = 组自定义天数 × 企业日工时
  { code: 12, label: '计时工资', hint: '时薪（逐人住薪资档案）× 月计薪工时（组自定义天数 × 企业日工时，缺省 21.75 × 8）', lockedCategory: 1, config: 'hourWageBase', selfCreatable: true },
  // 薪资统计列刀 kind 13 (V268): 行级统计列 = 选定源项目求和; 纯展示列, 不进应发/计税/实发/成本
  { code: 13, label: '统计(合计)', hint: '把选定的几个项目按行求和展示（如补贴合计、扣款合计）；纯展示列，不进应发/计税/实发/成本，也不会被再统计一次', lockedCategory: null, config: 'statSources', selfCreatable: true },
  // 扣款补项刀 kind 14/15 (V284): 旷工扣款同事假基数式, 离职折算纯日历口径零参数
  { code: 14, label: '旷工扣除', hint: '缺勤天数 × 日工资（日工资 = 所选基数项合计 ÷ 全月应出勤天数）；旷工同时清全勤奖', lockedCategory: 2, config: 'dayWageBase', selfCreatable: true },
  { code: 15, label: '离职折算扣款', hint: '固定应发合计 ×（入职后到月末应出勤 − 实际在职应出勤）÷ 全月应出勤；离职单未确认不折算', lockedCategory: 2, config: 'none', selfCreatable: true },
  // 日报扣款刀 kind 16 (V287): 金额 = 该人当月已确认日报结算合计; 自建后挂模板, 不吃考勤月报
  { code: 16, label: '日报扣款', hint: '取该员工当月已确认的日报结算合计（迟交/漏交阶梯扣款 + 人事微调）；自建后需挂模板生效，结算未确认时整批计算会被拒绝', lockedCategory: 2, config: 'none', selfCreatable: true },
  // 基地项目绩效 kind 17 (V463 ticket 07 只读占位; ticket 08 接规则计算)
  { code: 17, label: '基地项目绩效', hint: '基地按量结原始产量与绩效规则自动计算，月度单只读不可手工修改', lockedCategory: 1, config: 'none', selfCreatable: false },
]

/** 计算类型码 → 定义 (脏码退固定值; null = 下拉被清空, 同走兜底) */
export function calcKindOf(code: number | null): CalcKind {
  return CALC_KINDS.find((k) => k.code === code) ?? CALC_KIND_FIXED
}
