// 项目管理域纯类型定义 (自 src/data/projects.ts 拆出控文件体积; projects.ts 全量 re-export 保消费方零改动)
export type ProjState = '试标中' | '执行中' | '已验收' | '已对账' | '已开票' | '已收款' | '已终止'

export interface PriceRange {
  ap: number | null
  ar: number | null
  from: string
  to: string
  note?: string
}

export interface ProjItem {
  type: string
  unit: string
  stage: string
  ap: number | null // 执行价(结算单价); null=价未定
  done: number // 完成量 = baseDone + 日报累计
  ranges?: PriceRange[]
  baseDone?: number
  comboId?: string // 挂载的二级组合行 id (V297 三层模型的引用键; legacy 投影行可能缺键)
  unmountLocked?: boolean // 供应商 × 该明细存在未完结结算申请时禁取消挂载 (ADR 0011)
  unmountLockReasons?: string[]
}

/** 二级组合行 (V297): 因子取值 + 预估量/执行价 + 手填完成量; done = baseDone + doneManual (与日报解耦) */
export interface ProjCombo {
  id?: string; vals: Record<string, string>; est: number | ''; ap?: number | '' | null; baseDone?: number
  doneManual?: number; done?: number; sortNo?: number; remark?: string | null
  queue?: string | null; ar?: number | null; people?: number
}

/** 一级明细 (执行环节行, V297): 环节 + 组合模板 + 下挂组合行; done = Σ 组合行 done (只读 rollup) */
export interface ProjLine { id?: string; stage: string; templateId?: string; templateName?: string; sortNo?: number; done?: number; combos: ProjCombo[] }

/** 执行计价明细挂载基地及执行参考价 (ticket 03) */
export interface ProjPricingBaseMount {
  id?: string
  baseId: string
  baseCode: string
  baseName: string
  ap: number | string | null
}

/** 执行计价明细 (V346/ADR 0011): 独立数据类型/计价单位/队列/计价备注/项目执行参考价/完成量 + 后端单源锁定态 */
export interface ProjPricingDetail {
  id?: string
  comboId?: string
  customerPricingId?: string
  type: string
  unit: string
  queue?: string | null
  remark?: string | null
  ap?: number | '' | null
  baseDone?: number
  doneManual?: number | ''
  done?: number
  keyLocked?: boolean
  keyLockReasons?: string[]
  deleteLocked?: boolean
  deleteLockReasons?: string[]
  pricedSuppliers?: string[]
  mountedSuppliers?: string[]
  pricedBases?: string[]
  mountedBases?: string[]
  baseMounts?: ProjPricingBaseMount[]
  /** 自身停用标记 (V431); 未停用=false */
  disabled?: boolean
  /** 有效可用性 = 父客户计价行未停用 AND 自身未停用 (服务端下发; 缺省按未停用处理) */
  available?: boolean
}

/** 平铺计价行的一个执行环节: 下挂一条或多条执行计价明细; 兼容字段取首条明细 */
export interface ProjPricingStage {
  stage: string
  comboId?: string
  ap?: number | '' | null
  baseDone?: number
  doneManual?: number | ''
  done?: number
  details?: ProjPricingDetail[]
}

/** 平铺计价行 / 客户计价行 (V346/ADR 0011): 客户侧承接报价 + 执行环节明细 + 后端单源锁定态 */
export interface ProjPricingRow {
  id?: string
  customerPricingId?: string
  customerStageId: string
  customerStageName?: string
  type: string
  unit: string
  queue?: string | null
  ar?: number | null
  est: number | ''
  people: number
  remark?: string | null
  stages: ProjPricingStage[]
  keyLocked?: boolean
  keyLockReasons?: string[]
  deleteLocked?: boolean
  deleteLockReasons?: string[]
  /** 自身停用标记 (V431) */
  disabled?: boolean
  /** 有效可用性 = 未停用 (服务端下发) */
  available?: boolean
}

export interface ProjParty {
  sup: string // 供应商编号, 对应 SUPPLIERS.id
  items: ProjItem[]
  supAccount?: boolean // 该供应商是否持有启用的门户账号 (ADR 0011)
}

export interface PricingRow {
  type: string
  unit: string
  stage: string
  est: number | '' // 客户预估量
  ap?: number | null // 执行价(AP)
  ar?: number | null // 承接价(AR)
  done?: number
  people: number // 供应商人数, PM 维护
  remark?: string | null // 备注 (客户侧行选填 ≤500 字; 供应商侧行不写, V215)
}

export interface ProjLog {
  at: string
  act: string
  who: string
  detail: string
}

export interface PricingLog {
  at: string
  act: string
  who: string
  target: string
  to: string
  from?: string | null // 后端旧值列可能为 null, 本仓 UI 不渲染该键 (契约 §1 pricingLogs 形状)
}

export interface DailyEntry {
  date: string
  sup: string
  by: string // 填报人(供应商自填或我方代填)
  quality: number | '' // 合格率 %
  items: { type: string; unit: string; qty: number }[]
  heads: Record<string, number> // 投产人力, 键=验收环节
  remark?: string // 日报备注 (汇总单轨: 供应商明细等补充信息走这里; 后端存 qty JSONB remark 键)
}

/** 日报操作留痕 */
export interface DailyLogEntry {
  at: string
  action: string
  detail: string
  operator: string
}

/** 催办留痕行 */
export interface ProjUrge {
  id: string
  at: string
  by: string
  sup: string
  supName: string
  title: string
  body: string
  to: string[]
}

/** 换客户将解除的原客户关联单据 (服务端按读取权限过滤后的可见项) */
export interface ProjCustomerUnlink {
  kind: string
  code: string
  name: string
}

export interface Project {
  id: string
  name: string
  pm: string
  state: ProjState
  customer: string
  customerName?: string
  customerShort?: string
  customerContacts?: { id: string; name: string }[]
  started: string
  deadline: string
  accuracy: number | ''
  createdAt: string
  parties: ProjParty[]
  pricing: PricingRow[]
  lines?: ProjLine[]
  ar?: number | null
  pricingRows?: ProjPricingRow[]
  customerStageIds?: string[]
  customerStageNames?: string[]
  customerStageId?: string
  customerStageName?: string
  stages: string[]
  tags: string[]
  insiders: number
  members?: string[]
  logs: ProjLog[]
  daily?: DailyEntry[]
  dailyLogs?: DailyLogEntry[]
  urges?: ProjUrge[]
  pricingLogs?: PricingLog[]
  pms?: string[]
  bizOwners?: string[]
  bizOwner?: string
  assistants?: string[]
  createdBy?: string
  deletePending?: boolean
  /** 所属客户已永久锁定 (ADR 0014; 原因 + 新建指引由服务端权限内下发) */
  customerLocked?: boolean
  customerLockReasons?: string[]
  customerChangeGuide?: string
  /** 换客户时是否存在原客户关联合同/询报价 (含当前角色无权查看详情的单据) */
  customerChangeHasLinks?: boolean
  /** 换客户将解除的可见关联单据清单 */
  customerChangeUnlinks?: ProjCustomerUnlink[]
}
