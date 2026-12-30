// 审批域实体候选台账 (段 B 实体候选窄端点, 数据源单源通则 E10 形态):
// 候选读面 = GET /api/approval/{project,coaccount,base}/candidates (登录即可读, 只投影
// id+name 两键零业务字段) + 本模块三本候选台账 (reactive, 消费弹窗打开即拉照 D4②,
// 不写 length 守卫)。项目/公司账户主档读键各有自身档位 (coAccounts finance 档 /
// projects scope=mine), 不是表单选择器的候选口径 —— 表单候选不等于数据权限;
// 候选域暂定全部未终止项目 (用户拍板「报销必须绑定项目, 不然不允许发起」, 未提
// 限本人项目), 要收窄改 server RefMapper 谓词即可; 基地候选 = 未删全量 (停用基地不摘,
// 与发起口存在性闸同口径 —— 停用基地在途单重提仍应过)。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { APPROVAL_API_ON } from './approvalShared'

/** 候选行 (id+name; project id = 项目编号 code, coAccount id = 主键串, base id = 基地主键串) */
export interface ApprovalEntityOption {
  id: string
  name: string
}

/** 项目候选台账 (发起弹窗打开即拉, 失败旧名单留原地兜底) */
export const APPROVAL_PROJECT_CANDIDATES = reactive<ApprovalEntityOption[]>([])

/** 公司账户候选台账 (同上) */
export const APPROVAL_CO_ACCOUNT_CANDIDATES = reactive<ApprovalEntityOption[]>([])

/** 基地候选台账 (同上) */
export const APPROVAL_BASE_CANDIDATES = reactive<ApprovalEntityOption[]>([])

const projectCandSeq = reqSeq()

export async function loadApprovalProjectCandidates(): Promise<void> {
  if (!APPROVAL_API_ON) return
  const my = projectCandSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: ApprovalEntityOption[] }>>(
    '/approval/project/candidates'), '读取项目候选')
  if (!projectCandSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新名单
  APPROVAL_PROJECT_CANDIDATES.splice(0, APPROVAL_PROJECT_CANDIDATES.length,
    ...(shell.rows ?? []))
}

const coAccountCandSeq = reqSeq()

export async function loadApprovalCoAccountCandidates(): Promise<void> {
  if (!APPROVAL_API_ON) return
  const my = coAccountCandSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: ApprovalEntityOption[] }>>(
    '/approval/coaccount/candidates'), '读取公司账户候选')
  if (!coAccountCandSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新名单
  APPROVAL_CO_ACCOUNT_CANDIDATES.splice(0, APPROVAL_CO_ACCOUNT_CANDIDATES.length,
    ...(shell.rows ?? []))
}

const baseCandSeq = reqSeq()

export async function loadApprovalBaseCandidates(): Promise<void> {
  if (!APPROVAL_API_ON) return
  const my = baseCandSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: ApprovalEntityOption[] }>>(
    '/approval/base/candidates'), '读取基地候选')
  if (!baseCandSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新名单
  APPROVAL_BASE_CANDIDATES.splice(0, APPROVAL_BASE_CANDIDATES.length,
    ...(shell.rows ?? []))
}
