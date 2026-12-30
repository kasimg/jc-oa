// OaTable 列配置与行动作类型单源 (由 OaTable.vue 原样重导出，保持既有 import 零改动)
import type { OaActIcon } from '@/components/oaActIcons'
import type { OaCellHistoryItem, OaCellOption } from '@/components/OaEditableCell.vue'
import type { ColFilterType } from '@/biz/tableFilter'

/** actions 列单个按钮 (照 billRowActs 的 {k, t, icon, primary} 形状, 补 danger/disabled/title) */
export interface OaRowAct {
  /** 动作键, act 事件原样回抛 */
  k: string
  /** 按钮文案: 图标钮下作 aria-label 与缺省悬浮 title, 「更多」菜单里作菜单项词面 */
  t: string
  /** 图标语义键 (ACT_ICONS) */
  icon: OaActIcon
  /** 停用/删除类: 红钮 */
  danger?: boolean
  /** 行内主动作: 实底钮 (每行至多一个) */
  primary?: boolean
  disabled?: boolean
  /** 悬浮说明 (说清动作后果) */
  title?: string
}

/** 列配置: 视图常量 (标题/列宽/按钮文案) 留页面; 状态映射只注入 data/biz 函数 */
export interface OaCol<T = unknown> {
  /** 列键: 缺 text 时取行同名字段; 也是 cell-<key> 插槽名后缀 */
  key: string
  title: string
  /** 单元格类型, 缺省 text; editable = 可编辑格 (桥接 OaEditableCell, 编辑器随 options/num 定 select/number/text) */
  type?: 'text' | 'badge' | 'actions' | 'editable'
  /** 数字列: 表头与格右对齐 (.num 单源); editable 列兼编辑器类型 (num = number 编辑器) */
  num?: boolean
  /** select 编辑器选项 (刀 E; 配置即 select 编辑器, 优先于 num; 值域白名单归页面/data 层) */
  options?: (row: T, col: OaCol<T>) => OaCellOption[]
  /** 主列强调 (人名/单号): 加粗深色 */
  strong?: boolean
  /** 首列冻结 (CSS sticky 左冻; 默认不冻结)。仅首列声明有效, 消费页零声明即零变化 */
  frozen?: boolean
  /** 表头定宽类 (如 'w-24'); 多列定宽合计须 ≤ 内容区 (F80「横向滚把操作列挤没」教训) */
  width?: string
  /** 表头悬浮说明 */
  thTip?: string
  /** 表头附加类 (如结算网格 sub-col 高亮列) */
  thClass?: string
  /** 单元格悬浮说明 */
  tip?: (row: T) => string
  /** 单元格附加类 (逃生舱, 慎用) */
  tdClass?: string
  /** 单元格动态 style (逃生舱, 与 rowClass 同形; 热力底色等 td 级背景) */
  cellStyle?: (row: T) => Record<string, string> | undefined
  /** 表头可点击排序 (旧模式驱动箭头; headerFilter 模式下默认开启，传 false 可禁排) */
  sortable?: boolean
  /** 表头合并筛选开关 (headerFilter 模式下非 actions 列默认开启，传 false 排除) */
  filterable?: boolean
  /** 表头筛选类型 (缺省按 num→'num' 其余→'enum') */
  filterType?: ColFilterType
  /** 筛选与分面提取原始标量值 (缺省取 text 或 row[key]) */
  filterValue?: (row: T) => string | number | null | undefined
  /** 多值列拆单值提取器 (用于多负责人/多标签等) */
  filterValues?: (row: T) => string[]
  /** 排序原始比较值 (缺省取 filterValue / text / row[key]) */
  sortValue?: (row: T) => string | number | null | undefined
  /** 候选项与顶栏胶囊展示文案映射 */
  filterLabel?: (value: string) => string
  /** 后端字段 ACL 关联键名列表（命中 hiddenColumns 时整列隐藏不渲染也不参与筛选排序） */
  aclFields?: readonly string[]
  /** 文案派生; 缺省取行同名字段 (editable 列不吃 —— 编辑格直取行原始字段) */
  text?: (row: T) => string
  /** badge 列色档 (teal/up/down/warn/info/mute, 空串 = 灰牌) —— 映射本体住 data/biz */
  tone?: (row: T) => string
  /** actions 列按钮组 (actsMax 缺省 3, 超限收「更多」) */
  acts?: (row: T) => OaRowAct[]
  actsMax?: number
  // ── editable 列三回调 (数据通道, 列配置即全部; 组件内部态自管, 不透传组件 props) ──
  /** 保存回调: 失败 throw (格回滚原值+红标); 页面负责行内回灌 (D4①) */
  onSave?: (row: T, col: OaCol<T>, newValue: string | number) => Promise<void>
  /** 锁态真值 = 格灰只读不进编辑 (如已点结月); 缺省不锁 */
  locked?: (row: T, col: OaCol<T>) => boolean
  /** 历史懒加载: 返回 loader 即显 ▲ 徽标 (null = 该格无痕不出钮), 点开取数 (条目 {time,text} 由页面拼装) */
  historyLoader?: (row: T, col: OaCol<T>) => Promise<OaCellHistoryItem[]> | null
  // ── editable 列贴片两位 (刀C-2 补, 首个真实业务消费者; 仍数据通道形状, 不透传组件 props) ──
  /** 覆盖贴片标记: true = 格挂徽标 (值染 warn + ↺ 恢复钮, 须配 onRevert; 锁态不出钮) */
  marked?: (row: T, col: OaCol<T>) => boolean
  /** 恢复回调 (贴片格 ↺): reject 由页面 toast 收口 */
  onRevert?: (row: T, col: OaCol<T>) => Promise<void>
}
