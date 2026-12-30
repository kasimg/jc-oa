// 薪酬模块筛选下拉选项 — 筛选统一管理起点档 (杂项修复刀 2026-11-13):
// 每模块一文件, 只放下拉选项 ({v,t} = OaSelect 契约), 静态定义即「模拟数据源」;
// 将来换字典接口/缓存只动这批文件, 视图零改动。码值派生自域常量单源 (不手抄防漂移)。
import { ITEM_CATEGORY_OPTIONS } from '@/data/payroll'
import { CALC_KINDS } from '@/data/payroll-calc-kinds'

/** 薪资项目类别 (1 应发 / 2 扣项; 派生自表单下拉单源) */
export const payrollItemCategoryOpts: { v: string, t: string }[] = ITEM_CATEGORY_OPTIONS.map((o) => ({
  v: String(o.code),
  t: o.label,
}))

/** 薪资项目计算类型 (CALC_KINDS 全量) */
export const payrollItemKindOpts: { v: string, t: string }[] = CALC_KINDS.map((k) => ({
  v: String(k.code),
  t: k.label,
}))

/** 薪资项目计算类型·自建可选 (新建/编辑弹窗用; 个税只由系统播种, 见 CalcKind.selfCreatable) */
export const payrollItemCreatableKindOpts: { v: string, t: string }[] = CALC_KINDS.filter((k) => k.selfCreatable).map((k) => ({
  v: String(k.code),
  t: k.label,
}))

/** 启用/停用状态 (行 boolean 经 String 比较; 词面与 groups 签同款) */
export const payrollEnabledOpts: { v: string, t: string }[] = [
  { v: 'true', t: '启用' },
  { v: 'false', t: '停用' },
]
