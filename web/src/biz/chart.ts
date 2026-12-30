// 图表行形状单源 (域边界从严刀 2026-11-07): BarList/BidirBarList/DonutChart/ColChart/DualAxisColChart/
// FinComboChart/LineChart 等图表族组件统一吃这里的纯形状类型, 不再各自 import 看板域 data/boards ——
// 形状零逻辑零依赖; data/boards 反向引用本文件 (biz ← data 方向合法), 口径仍只有一份。
// 既有 import 路径 (从 @/data/boards 拿这三名) 已随本刀全部改道 @/biz/chart, 别再走回头路。

/** 条形/环形图行: label = 类目名, value = 数值 */
export interface BarRow { label: string, value: number }

/** 分桶柱/折线行: note = 柱副标注 (F11 时间维度合格率等) */
export interface BucketRow { label: string, value: number, note?: string }

/** 财务看板利润汇总行 (左表格与右双向条形图同源): 利润率 = 利润/收入取整, 收入 0 → '' (显示「—」) */
export interface FinProfitRow {
  id: string
  name: string
  income: number | null
  expense: number
  profit: number | null
  rate: number | ''
  receivable?: number | null
  customerEntered?: boolean
  supplierPayable?: number
  pendingTotal?: number
  otherPayable?: number
  payable?: number
  internalBaseCost?: number
  dualDiff?: number | null
  balance?: number | null
}
