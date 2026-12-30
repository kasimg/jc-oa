// 报销域规则层 (读侧展示单源) —— 照 SRC/web/src/biz/reim.js isUndocked / payNoteText 与
// SRC/pages/Reim.vue:338-343,317,344-347,84-92 (diff-R16 §4)。刀3 切片②: 发起/审批迁引擎链后,
// 定档/驳回/重提/发起校验族 (checkArchiveForm/checkLaunchForm/deptOptions/两弹窗文案等) 随写端点退役。
// 本文件只出判定与文案，不碰 reactive 数组；读轨换水在 src/data/reimbursements.ts。
// 研发两栏 (rdProj/rdCat) 的校验随 rd 域裁剪不跟 (AGENTS.md「范围裁剪」)。
import type { ApprovalFlowNode } from '@/biz/flowView'
import type { Reimbursement, ReimLog } from '@/data/reimbursements'
import { REIM_STATES, REIM_FEE_TYPES } from '@/biz/state-texts.gen'

/** 报销状态机 (0 待财务审批 → 2 待付款 → 已付款 / 驳回·撤销 → 已驳回; 引擎链替代财务+总经办两级) ——
 *  词面收编 C2 生成链 (state-texts.gen.ts), re-export 保原名, 比较一律引这里 (Q25) */
/** 费用类型词单源 (Q24 词表批二): 分支引键 (REIM_FEE_TYPES.proj 式), 下拉吃 REIM_FEE_TYPE_LIST;
 *  住 biz 是规则层(reim.ts/boards.ts)也要引 —— A1: biz 禁引 data 值, data 引 biz 值合法。
 *  LIST 序是展示序 (项目/研发/非项目), 生成链 order 序是库序 (1 项目 2 非项目 3 研发), 键引保序不散词面 */
type ReimFeeType = (typeof REIM_FEE_TYPES)[keyof typeof REIM_FEE_TYPES]
export const REIM_FEE_TYPE_LIST: ReimFeeType[] = [REIM_FEE_TYPES.proj, REIM_FEE_TYPES.rd, REIM_FEE_TYPES.nonProj]

/** 未定档：用途或打款备注任一为空 (SRC biz/reim.js:57 isUndocked 逐字) */
function isUndocked(r: Pick<Reimbursement, 'node' | 'payNote'>): boolean {
  return !r.node || !r.payNote
}

/** 未定档警示不出的两态 (SRC Reim.vue:338)：待财务审批本来就要定档、已驳回由重提那一遍重新定档 */
const REIM_UNDOCKED_QUIET_STATES = ['待财务审批', '已驳回']

/** 未定档警示条的出场条件 (SRC Reim.vue:338)：警示讲的是「空备注让支出对不上账」这一事实，两态之外才出 */
export function showsUndockedWarn(r: Pick<Reimbursement, 'node' | 'payNote' | 'state'>): boolean {
  return isUndocked(r) && !REIM_UNDOCKED_QUIET_STATES.includes(r.state)
}

/** 打款备注文本，**必含单号** —— 流水反查的首选匹配 (SRC biz/reim.js:77 payNoteText 逐字) */
export function payNoteText(r: Pick<Reimbursement, 'payNote' | 'id'>): string {
  return `${r.payNote || '费用报销'} ${r.id}`
}

/** 版本 badge 文案 (SRC Reim.vue:317 / :111)；列表状态格与抽屉「版本」两处同一句 */
export function verBadge(ver: number): string {
  return `第 ${ver} 版`
}

/** 回显前缀 (SRC Reim.vue:346 查看抽屉「驳回意见：」；重提抽屉那句随写端点退役) */
export const REJECT_VIEW_LABEL = '驳回意见：'

/**
 * 驳回留痕的动作前缀 (引擎链与历史写侧一致写法; F110 读侧扫描钉消费)。
 *
 * 为什么要从留痕里取，而不是读 `r.rejectNote`：后端 `reim_reimbursement.reject_note` 那列**只写不读**
 * (实体注释「契约 §1 无此键」)，读侧不下发 ⇒ 真库链上根本没有这一格；留痕里只有
 * 「驳回 · {意见}」这条。取最新那条，且只在「已驳回」这一态取 —— 重提后 state 变回待财务审批、
 * 末条留痕换成「修改并重新提交」，这里自然回空，与 SRC 重提时把 rejectNote 清空同义。
 */
export const REJECT_LOG_PREFIX = '驳回 · '
export function currentRejectNote(r: Pick<Reimbursement, 'state' | 'logs'>): string {
  if (r.state !== REIM_STATES.rejected) return ''
  for (let i = r.logs.length - 1; i >= 0; i -= 1) {
    const what = r.logs[i]?.what ?? ''
    if (what.startsWith(REJECT_LOG_PREFIX)) return what.slice(REJECT_LOG_PREFIX.length)
  }
  return ''
}

/** 支出归集四态 (SRC biz/reim.js:84-92 expenseStage；本页 matchedAmt 恒 0 —— 核销在 AP/流水侧，此页只读状态) */
export function expenseStageText(r: Reimbursement): string {
  if (r.state === REIM_STATES.paid) return '已打款 · 待核销 · 看板暂按单据挂载兜底计入；建议在「银行流水 · 支出核销」里核销到对应流水'
  if (r.state === REIM_STATES.pay || r.state === REIM_STATES.gm) return '在途支出 · 归属已确认，款未打出，本期不进收支看板'
  return '尚未归属确认'
}

/** 列表空态标题 (SRC Reim.vue:294 逐字) + 事实附注 (原指引句砍尾留事实, E5 2026-11-11) */
export const REIM_EMPTY_TEXT = '还没有报销单'
export const REIM_EMPTY_NOTE = '发起报销时发票是必填附件'

/* ── 审批节点条单源（F149 · 甲方 0923-2#5「流程阶段流转展示统一放最下方，节点展示方式照原 UI 还原」）──
 * SRC biz/reim.js:20-37 REIM_NODES + reimNodeIdx + reimFlow 转写：节点四态由状态机推，
 * 已办格的经办人从留痕按 what 前缀对上 —— 报销留痕的 what 是完整句子不是节点名
 * （「财务审批通过 · 打款备注=费用报销」这类），ver+1 重提后取最新一条。
 * 已驳回照本仓 settle/instFlow 先例：回发起那格标 no 并挂驳回意见
 * （SRC 是停在发起格 cur；四态颜色语义两版一致，取全站统一优先）。
 * 具体留痕明细（含驳回/重提这类非节点事件）由抽屉在节点条下方另列流转留痕段，不在这里丢。
 * 引擎链留痕 (「引擎审批通过…」「引擎驳回 · …」) 不在前缀表内, 已办格经办人对不上 —— 刀3
 * 定档降级取舍已登记主计划档, 节点条照历史写侧文案形状不变。 */

/** 报销链节点序 (SRC REIM_NODES 逐字：节点名/角色/act 动作说明；kind 供 .afl 左侧业务/财务标识) */
export const REIM_FLOW_NODES = [
  { n: '报销人发起', kind: '业务', role: '报销人', act: '提交（必须上传发票）' },
  { n: '财务审批', kind: '财务', role: '财务', act: '通过（定用途 + 打款备注）/ 驳回' },
  { n: '总经办审批', kind: '业务', role: '总经理', act: '通过（生成付款待办）/ 驳回' },
  { n: '付款', kind: '财务', role: '财务', act: '网银线下付款 + 流水回传匹配' },
] as const

/** 状态 → 当前格序号 (SRC NODE_IDX 同表)；已驳回由 reimFlow 特判回第 0 格 */
const REIM_NODE_IDX: Record<string, number> = { 待财务审批: 1, 待总经办审批: 2, 待付款: 3, 已付款: 4 }

/** 留痕 what 前缀 → 节点序号（四组前缀互不重叠，命中即止） */
const REIM_LOG_NODE: [RegExp, number][] = [
  [/^(发起报销申请|修改并重新提交)/, 0],
  [/^财务审批通过/, 1],
  [/^总经办审批通过/, 2],
  [/^支付成功/, 3],
]

/** 报销单的审批节点条 —— 查看抽屉最下方「审批节点」卡的唯一喂法 */
export function reimFlow(r: Reimbursement): ApprovalFlowNode[] {
  const rejected = r.state === REIM_STATES.rejected
  const cur = rejected ? 0 : REIM_NODE_IDX[r.state] ?? 0
  const hit = new Map<number, ReimLog>()
  for (const l of r.logs) {
    for (const [re, idx] of REIM_LOG_NODE) {
      if (re.test(l.what)) { hit.set(idx, l); break }
    }
  }
  // 驳回意见取最新一条「驳回 · …」的说明半句（历史写侧 pushLog 写入格式即 `驳回 · ${note}`）
  const rejectNote = [...r.logs].reverse().find((l) => l.what.startsWith('驳回'))?.what.replace(/^驳回 · ?/, '') ?? ''
  return REIM_FLOW_NODES.map((d, i) => {
    const st: ApprovalFlowNode['st'] = rejected && i === 0 ? 'no' : i < cur ? 'done' : i === cur ? 'cur' : 'wait'
    const log = st === 'done' ? hit.get(i) : undefined
    return {
      ...d,
      st,
      who: log?.who ?? '',
      acct: log?.acct ?? '',
      at: log?.at ?? '',
      note: rejected && i === 0 ? rejectNote : '',
      candsNote: '',
    }
  })
}
