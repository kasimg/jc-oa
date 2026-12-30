// 结算明细行与计算依据出参类型 (自 ./settles 拆出, 守 800 行巨文件红线; import 仍走 @/data/settles 转发)。
/** 结算明细行(提交后锁定); amount='' 表示按 数量×定价 自动算 */
export interface SettleLine {
  /** 挂载的二级组合行 id (V297; 缺键 = 历史/未回填行, 已占量与服务端闸都回退旧三键) */
  comboId?: string
  type: string
  unit: string
  stage: string
  qty: number
  price: number | ''
  amount: number | ''
  /** 系数(%): 0~100, 缺省/空 = 100 = 全额 (0924-2 第 8 条; 取值一律走 lineCoef) */
  coef?: number | ''
  bonus: number // 奖惩金额(有符号): 奖填正、罚填负
  note: string
  /** 队列/计价备注快照 (V307; 取自计价组合行; 历史行缺省/空串) */
  queue?: string
  pricingRemark?: string
  /** 申请时参考价快照 (L12/批2·2, SRC l.ap 语义; number 或 '' — 历史行无快照)
   *  lineListPrice 只读它, 缺失不以现价回查 */
  listPrice?: number | ''
  /** 发起人把定价改得和计价配置不一样 (明细弹窗「已改价（配置价 X）」的判据, 0924-2 第 3 条) */
  priceEdited?: boolean
  /** 结算金额没走 数量×定价 而是手填 */
  amountEdited?: boolean
  /** 服务端确认的最终入账金额 (含系数/奖惩; 规则升级不改写历史确认金额) */
  finalAmount?: number | ''
  /** 金额计算依据 (输入/规则版本/舍入前后/人工调整/最终入账金额) */
  calc?: MoneyCalcBasisView
}
/** 金额计算依据 (服务端 SettleLineView.calc 同形; 十进制字符串) */
export interface MoneyCalcBasisView {
  ruleVersion: string
  qty: string
  price: string
  amountOverride: string | null
  coef: number | null
  rawProduct: string
  scaledPreRound: string
  roundedAmount: string
  manualOverride: boolean
  manualAdjustment: string
  finalAmount: string
}
