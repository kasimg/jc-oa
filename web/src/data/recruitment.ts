// 招聘管理数据层 — /recruitment 页单源
// 契约照后端实装 (server com.jc.oa.hros.recruitment, controller + dto 实拿报文核对):
//   读 GET /api/recruitment/channels (rows = 渠道数组全量非分页, sort_order 升序含挂档数)、
//     GET /api/recruitment/candidates (rows = {total,page,size,rows[]} 嵌套分页壳;
//     status/channelId/positionId 等值 + keyword 姓名/手机模糊, 非法筛选同未筛选)、
//     GET /api/recruitment/candidate (rows = {candidate, stageLogs[]} 详情含轨迹)、
//     GET /api/recruitment/funnel (rows = {stages[], recruitingTotal, employedTotal, eliminatedTotal, candidateTotal});
//     V114 深化第一刀四面: GET /recruitment/jobs (职位分页, 行含 appliedCount 聚合)、/recruitment/job (详情)、
//     /recruitment/interviews?scope=today|upcoming|all (面试分页)、/recruitment/candidate-interviews (单候选人非分页);
//     V116 深化第二刀: GET /recruitment/offers (Offer 分页)、/recruitment/candidate-offers (单候选人 Offer 反查, 非分页)、
//     /recruitment/talentpools (人才库分页, tag/keyword 筛)、/recruitment/talentpool (详情 = 池位+档案+漏斗轨迹只读引用);
//     Long 键 (id/total/count) 经全局 Jackson 序列化成字符串, 本层统一 Number/String 收敛。
//   写 POST /api/recruitment/channel/save|delete、candidate/save|transition|delete、
//     job/save|toggle|delete (守卫 REC-1054 有候选挂/1055 停招拦新挂/1052 一岗一在招档)、
//     interview/save|finish|cancel (待面唯一可变窗口 REC-1065, 排面轻闸 REC-1064)、
//     offer/save|send|accept|decline|withdraw (只 50 录用档可签发 REC-1071、一人一张有效 offer REC-1072、
//     非法源态 REC-1076; 已接受是候选人 50→53 跃迁前置证据 REC-1077, 闸在 candidate/transition 侧)、
//     talentpool/add|update|remove (只终局档 32/43/54 入池 REC-1081、一人一池位 REC-1082、出池软删可再入);
//     HTTP 恒 200, 业务失败走信封 code (REC-1xxx), 本层把 code≠OK 折成 Error(后端原句人话) ——
//     拒因文案单源在后端 RecruitmentErrorCode, 不在这层复写 (停用渠道拒挂 REC-1004 /
//     撞档 REC-1012 / 非法跃迁 REC-1021 / 终局不可逆 REC-1022 / 渠道删除守卫 REC-1030 一律原句上屏)。
// 轨口径照 org/personnel/approval/attendance 裁决 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { reqSeq } from '@/utils/reqSeq'
import { assertApiOn, makeBoot, unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { queryServerFacets } from '@/data/tableFilterApi'
import {
  appendTableFilterParams,
  type ColumnFilterMap,
  type FacetResult,
} from '@/biz/tableFilter'
import { domainOn } from '@/utils/apiDomains'
import { STAGES, STAGE_OPTIONS, INTERVIEW_WAYS, INTERVIEW_STATUSES, OFFER_STATUSES } from './recruitmentStages'
import type { RecruitmentPage, RecruitmentCandidateRow, RecruitmentChannelRow, RecruitmentJobRow, RecruitmentJobOption, RecruitmentInterviewRow, RecruitmentStageLogRow, RecruitmentStageCountRow, RecruitmentOfferRow, RecruitmentTalentpoolRow, RecruitmentTalentpoolDetail, RecruitmentCandidateQuery, RecruitmentJobQuery, RecruitmentInterviewQuery, RecruitmentOfferQuery, RecruitmentTalentpoolQuery, RecruitmentChannelForm, RecruitmentCandidateForm, RecruitmentJobForm, RecruitmentInterviewForm, RecruitmentOfferForm, RecruitmentTalentpoolForm } from './recruitmentRows'

/** 域开关 (缺省未设置 VITE_API_DOMAINS = 真 API, 与全仓 C7 口径一致) */
const RECRUITMENT_API_ON: boolean = domainOn('recruitment')

// ──── 漏斗档位常量 (红线 A3: 状态标签映射只住 data 层; 码值照后端 RecruitmentStageEnum) ────

/** 八档码值 (待初筛/初筛通过/初筛淘汰/面试中/未录/录用/已入职/放弃) */

export const REC_CHANNELS = reactive<RecruitmentChannelRow[]>([])
export const REC_CANDIDATES = reactive<RecruitmentPage<RecruitmentCandidateRow>>({ rows: [], total: 0, page: 1, size: 20 })
export const REC_JOBS = reactive<RecruitmentPage<RecruitmentJobRow>>({ rows: [], total: 0, page: 1, size: 20 })
/** 职位下拉/筛选选项 (数据源单源刀: GET /api/recruitment/jobs/options 全量窄投影, 与职位页签分页状态分开) */
export const REC_JOB_OPTIONS = reactive<RecruitmentJobOption[]>([])
/** 候选人候选行 (窄投影: id/姓名/手机/所在阶段; 面试/录用/人才库三弹窗选人按 status 分档) */
export interface RecruitmentStageCandidateOption {
  id: string
  name: string
  mobile: string
  status: number
}
/** 候选人候选台账 (GET /api/recruitment/candidates/options 全阶段一次下发; 数据域岗位可见性闸后端裁) */
export const REC_STAGE_CANDIDATE_OPTIONS = reactive<RecruitmentStageCandidateOption[]>([])
export const REC_INTERVIEWS = reactive<RecruitmentPage<RecruitmentInterviewRow>>({ rows: [], total: 0, page: 1, size: 20 })
export const REC_FUNNEL = reactive<{
  stages: RecruitmentStageCountRow[]
  recruitingTotal: number
  employedTotal: number
  eliminatedTotal: number
  candidateTotal: number
}>({ stages: [], recruitingTotal: 0, employedTotal: 0, eliminatedTotal: 0, candidateTotal: 0 })
export const REC_OFFERS = reactive<RecruitmentPage<RecruitmentOfferRow>>({ rows: [], total: 0, page: 1, size: 20 })
export const REC_TALENTPOOLS = reactive<RecruitmentPage<RecruitmentTalentpoolRow>>({ rows: [], total: 0, page: 1, size: 20 })

// 写成功后按「最近一次查询」重拉 —— 模块级记一笔, 视图不必把 query 穿透每个写函数
let lastCandidateQuery: RecruitmentCandidateQuery = { status: '', channelId: '', positionId: '', keyword: '', page: 1, size: 20 }
let lastJobQuery: RecruitmentJobQuery = { recruiting: '', keyword: '', page: 1, size: 20 }
let lastInterviewQuery: RecruitmentInterviewQuery = { scope: 'upcoming', status: '', page: 1, size: 20 }
let lastOfferQuery: RecruitmentOfferQuery = { status: '', keyword: '', page: 1, size: 20 }
let lastPoolQuery: RecruitmentTalentpoolQuery = { tag: '', keyword: '', page: 1, size: 20 }

// ──── 行归一化 (照 attendance 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/null) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function intOr(v: unknown, fallback: number): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = Number(v)
  return Number.isFinite(n) ? n : fallback
}
function boolOr(v: unknown, fallback: boolean): boolean {
  if (typeof v === 'boolean') return v
  if (v === 'true') return true
  if (v === 'false') return false
  return fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

function toChannelRow(r: Record<string, unknown>): RecruitmentChannelRow {
  return {
    id: text(r.id),
    name: text(r.name),
    enabled: boolOr(r.enabled, true),
    sortOrder: intOr(r.sortOrder, 0),
    candidateCount: intOr(r.candidateCount, 0),
    createdAt: text(r.createdAt),
  }
}

function toCandidateRow(r: Record<string, unknown>): RecruitmentCandidateRow {
  return {
    id: text(r.id),
    name: text(r.name),
    mobile: text(r.mobile),
    intentPosition: text(r.intentPosition),
    positionId: text(r.positionId),
    positionName: text(r.positionName),
    channelId: text(r.channelId),
    channelName: text(r.channelName),
    status: intOr(r.status, STAGES.screenPending),
    statusText: text(r.statusText),
    remark: text(r.remark),
    applyDate: text(r.applyDate),
    createdAt: text(r.createdAt),
  }
}

function toJobRow(r: Record<string, unknown>): RecruitmentJobRow {
  return {
    id: text(r.id),
    positionId: text(r.positionId),
    positionName: text(r.positionName),
    title: text(r.title),
    headcount: intOr(r.headcount, 0),
    recruiting: boolOr(r.recruiting, false),
    dutyRequire: text(r.dutyRequire),
    channelIds: (listOf<unknown>(r.channelIds) ?? []).map(text),
    appliedCount: intOr(r.appliedCount, 0),
    createdAt: text(r.createdAt),
  }
}

function toInterviewRow(r: Record<string, unknown>): RecruitmentInterviewRow {
  return {
    id: text(r.id),
    candidateId: text(r.candidateId),
    candidateName: text(r.candidateName),
    positionId: text(r.positionId),
    positionName: text(r.positionName),
    interviewAt: text(r.interviewAt),
    way: intOr(r.way, INTERVIEW_WAYS.onsite),
    wayText: text(r.wayText),
    place: text(r.place),
    status: intOr(r.status, INTERVIEW_STATUSES.pending),
    statusText: text(r.statusText),
    opinion: text(r.opinion),
    remark: text(r.remark),
    createdAt: text(r.createdAt),
  }
}

function toStageLogRow(r: Record<string, unknown>): RecruitmentStageLogRow {
  return {
    id: text(r.id),
    fromStatus: r.fromStatus === null || r.fromStatus === undefined ? null : intOr(r.fromStatus, STAGES.screenPending),
    fromStatusText: text(r.fromStatusText),
    toStatus: intOr(r.toStatus, STAGES.screenPending),
    toStatusText: text(r.toStatusText),
    remark: text(r.remark),
    createdAt: text(r.createdAt),
  }
}

function toOfferRow(r: Record<string, unknown>): RecruitmentOfferRow {
  return {
    id: text(r.id),
    candidateId: text(r.candidateId),
    candidateName: text(r.candidateName),
    positionId: text(r.positionId),
    positionName: text(r.positionName),
    salaryText: text(r.salaryText),
    salaryAmount: text(r.salaryAmount),
    entryDate: text(r.entryDate),
    validUntil: text(r.validUntil),
    status: intOr(r.status, OFFER_STATUSES.pending),
    statusText: text(r.statusText),
    sentAt: text(r.sentAt),
    opinion: text(r.opinion),
    remark: text(r.remark),
    createdAt: text(r.createdAt),
  }
}

function toTalentpoolRow(r: Record<string, unknown>): RecruitmentTalentpoolRow {
  return {
    id: text(r.id),
    candidateId: text(r.candidateId),
    candidateName: text(r.candidateName),
    mobile: text(r.mobile),
    status: intOr(r.status, STAGES.screenPending),
    statusText: text(r.statusText),
    tags: (listOf<unknown>(r.tags) ?? []).map(text),
    remark: text(r.remark),
    joinedAt: text(r.joinedAt),
  }
}

// ──── 读端点 (信封 code≠OK 一律折 Error(后端原句); 视图写反馈走 submitWithToast) ────

/** code≠OK 折 Error, 但允许 data 为 null (Void 端点如删渠道/删候选人) */

/** 渠道全量列表 (非分页; 候选人建档的渠道下拉与渠道页签共用这一份) */
const recChannelsSeq = reqSeq()

export async function loadRecruitmentChannels(): Promise<void> {
  const my = recChannelsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/recruitment/channels'), '读取招聘渠道')
  if (!recChannelsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  REC_CHANNELS.splice(0, REC_CHANNELS.length,
    ...(listOf<Record<string, unknown>>(shell.rows) ?? []).map(toChannelRow))
}

/** 候选人分页并落 REC_CANDIDATES (筛选/翻页调用; 记住 query 供写后重拉) */
const recCandidatesSeq = reqSeq()

export async function loadRecruitmentCandidates(q: RecruitmentCandidateQuery): Promise<void> {
  lastCandidateQuery = { ...q }
  const my = recCandidatesSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.status) params.set('status', q.status)
  if (q.channelId) params.set('channelId', q.channelId)
  if (q.positionId) params.set('positionId', q.positionId)
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/recruitment/candidates?${params}`), '读取候选人')
  if (!recCandidatesSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  REC_CANDIDATES.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toCandidateRow)
  REC_CANDIDATES.total = intOr(pageShell.total, 0)
  REC_CANDIDATES.page = intOr(pageShell.page, q.page)
  REC_CANDIDATES.size = intOr(pageShell.size, q.size)
}

/** 候选人详情 = 候选行 + 流转轨迹 (id 升序 = 时间正序, append-only 留痕回显; 查无 REC-1010 原句折 Error) */
export async function fetchRecruitmentCandidateDetail(id: string): Promise<{ candidate: RecruitmentCandidateRow; stageLogs: RecruitmentStageLogRow[] }> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/recruitment/candidate?id=${encodeURIComponent(id)}`), '读取候选人详情')
  const view = shell.rows ?? {}
  return {
    candidate: toCandidateRow((view.candidate ?? {}) as Record<string, unknown>),
    stageLogs: (listOf<Record<string, unknown>>(view.stageLogs) ?? []).map(toStageLogRow),
  }
}

/** 漏斗八档计数 + 三组合计 (计数卡数据源; 档位全列无候选人出 0) */
const recFunnelSeq = reqSeq()

async function loadRecruitmentFunnel(): Promise<void> {
  const my = recFunnelSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>('/recruitment/funnel'), '读取漏斗统计')
  if (!recFunnelSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const view = shell.rows ?? {}
  REC_FUNNEL.stages = (listOf<Record<string, unknown>>(view.stages) ?? []).map((s) => ({
    status: intOr(s.status, STAGES.screenPending),
    statusText: text(s.statusText),
    count: intOr(s.count, 0),
  }))
  REC_FUNNEL.recruitingTotal = intOr(view.recruitingTotal, 0)
  REC_FUNNEL.employedTotal = intOr(view.employedTotal, 0)
  REC_FUNNEL.eliminatedTotal = intOr(view.eliminatedTotal, 0)
  REC_FUNNEL.candidateTotal = intOr(view.candidateTotal, 0)
}

// ──── 职位与面试读端点 (V114 深化第一刀四面) ────

/** 职位分页并落 REC_JOBS (职位页签筛选/翻页; 记住 query 供写后重拉) */
const recJobsSeq = reqSeq()

export async function loadRecruitmentJobs(q: RecruitmentJobQuery): Promise<void> {
  lastJobQuery = { ...q }
  const my = recJobsSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.recruiting) params.set('recruiting', q.recruiting)
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/recruitment/jobs?${params}`), '读取招聘职位')
  if (!recJobsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  REC_JOBS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toJobRow)
  REC_JOBS.total = intOr(pageShell.total, 0)
  REC_JOBS.page = intOr(pageShell.page, q.page)
  REC_JOBS.size = intOr(pageShell.size, q.size)
}

/** 职位候选换水 (数据源单源刀): 消费弹窗/页签打开即重拉 (D4②), 无分页无截断 */
const recJobOptionsSeq = reqSeq()

async function loadRecruitmentJobOptions(): Promise<void> {
  const my = recJobOptionsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/recruitment/jobs/options'), '读取职位选项')
  const rows = (Array.isArray(shell.rows) ? shell.rows : []) as Record<string, unknown>[]
  if (!recJobOptionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  REC_JOB_OPTIONS.splice(0, REC_JOB_OPTIONS.length,
    ...rows.map((j) => ({ id: text(j.id), positionId: text(j.positionId), title: text(j.title), positionName: text(j.positionName), recruiting: j.recruiting === true })))
}

/** 候选人候选换水 (数据源单源刀): 全阶段一次下发, 前端按 status 分档 (不再按阶段多次借分页读口) */
const recStageOptionsSeq = reqSeq()

export async function loadStageCandidateOptions(): Promise<void> {
  const my = recStageOptionsSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>('/recruitment/candidates/options'), '读取可排面候选人')
  const rows = (Array.isArray(shell.rows) ? shell.rows : []) as Record<string, unknown>[]
  if (!recStageOptionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  REC_STAGE_CANDIDATE_OPTIONS.splice(0, REC_STAGE_CANDIDATE_OPTIONS.length,
    ...rows.map((c) => ({ id: text(c.id), name: text(c.name), mobile: text(c.mobile), status: intOr(c.status, 0) })))
}

/** 面试分页并落 REC_INTERVIEWS (scope 三档切换/翻页调用) */
const recInterviewsSeq = reqSeq()

export async function loadRecruitmentInterviews(q: RecruitmentInterviewQuery): Promise<void> {
  lastInterviewQuery = { ...q }
  const my = recInterviewsSeq.next()
  const params = new URLSearchParams({ scope: q.scope, page: String(q.page), size: String(q.size) })
  if (q.status) params.set('status', q.status)
  if (q.keyword?.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/recruitment/interviews?${params}`), '读取面试安排')
  if (!recInterviewsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  REC_INTERVIEWS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toInterviewRow)
  REC_INTERVIEWS.total = intOr(pageShell.total, 0)
  REC_INTERVIEWS.page = intOr(pageShell.page, q.page)
  REC_INTERVIEWS.size = intOr(pageShell.size, q.size)
}

/** 单候选人面试列表 (详情抽屉段落; 非分页, 时刻升序 = 轮次序; 纯读返回不入全局状态) */
export async function fetchCandidateInterviews(candidateId: string): Promise<RecruitmentInterviewRow[]> {
  if (!candidateId) return []
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/recruitment/candidate-interviews?candidateId=${encodeURIComponent(candidateId)}`), '读取候选人面试')
  return (listOf<Record<string, unknown>>(shell.rows) ?? []).map(toInterviewRow)
}

// ──── 换水单飞 (helpers.makeBoot): 渠道 + 漏斗 + 候选人 + 职位选项首屏一起灌 ────

const recruitmentBoot = makeBoot(RECRUITMENT_API_ON, async () => {
  await Promise.all([
    loadRecruitmentChannels(), loadRecruitmentFunnel(), loadRecruitmentCandidates(lastCandidateQuery),
    loadRecruitmentJobOptions(),
  ])
}, 'recruitment')
export const ensureRecruitmentBoot = recruitmentBoot.boot

/** 写候选人/流转/删除后: 分页按最近 query 重拉 + 漏斗计数同步变 */
async function refreshCandidatesAndFunnel(): Promise<void> {
  await Promise.all([loadRecruitmentCandidates(lastCandidateQuery), loadRecruitmentFunnel()])
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/**
 * 新增/编辑渠道 (id 空 = 新增)。前端只做名称必填薄预检;
 * 名称未删行内唯一 (REC-1002)/排序值域 0~9999 (REC-1003) 以后端闸为准, 拒因原句上屏。
 */
export async function saveRecruitmentChannel(form: RecruitmentChannelForm): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '保存招聘渠道')
  const name = form.name.trim()
  if (!name) throw new Error('渠道名称为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    name,
    enabled: form.enabled,
    sortOrder: form.sortOrder,
  }
  unwrapVoid(await post<Envelope<unknown>>('/recruitment/channel/save', body), '保存招聘渠道')
  await loadRecruitmentChannels()
}

/** 删除渠道 (仍有候选人挂档被拒 REC-1030 原句上屏; 逻辑删) */
export async function deleteRecruitmentChannel(id: string): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '删除招聘渠道')
  if (!id) throw new Error('缺少渠道 id')
  unwrapVoid(await post<Envelope<null>>('/recruitment/channel/delete', { id }), '删除招聘渠道')
  await loadRecruitmentChannels()
}

/**
 * 建档/编辑候选人 (id 空 = 建档恒 30 待初筛; 编辑不碰状态列, 档位只经 transition 改)。
 * 前端只做必填薄预检; 手机 11 位闸 (REC-1011)/渠道存在且可挂 (REC-1001/1004)/
 * 同渠道同手机撞档 (REC-1012)/投递日期格式 (REC-1040)/职位挂靠闸
 * (岗位查无 REC-1051、无扩展档 REC-1057、停招拒新挂 REC-1055) 一律以后端闸为准, 拒因原句上屏。
 * positionId 空串 = 不传 (后端非空列策略: 建档即不挂, 编辑则不动原挂靠 —— 本期无显式清挂靠)。
 */
export async function saveRecruitmentCandidate(form: RecruitmentCandidateForm): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '保存候选人')
  const name = form.name.trim()
  const mobile = form.mobile.trim()
  const intentPosition = form.intentPosition.trim()
  if (!name) throw new Error('候选人姓名为必填')
  if (!mobile) throw new Error('手机号为必填')
  if (!intentPosition) throw new Error('意向职位为必填')
  if (!form.channelId) throw new Error('请选择投递渠道')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    name,
    mobile,
    intentPosition,
    positionId: form.positionId || undefined,
    channelId: form.channelId,
    remark: form.remark.trim() || undefined,
    applyDate: form.applyDate || undefined,
  }
  unwrapVoid(await post<Envelope<unknown>>('/recruitment/candidate/save', body), '保存候选人')
  await Promise.all([refreshCandidatesAndFunnel(), loadRecruitmentJobOptions()])
}

/**
 * 漏斗状态流转 (单链许可见 STAGE_TRANSITIONS; 目标档由视图按行当前状态出选)。
 * remark 按 DTO 可空 (淘汰/放弃动因留痕位); 越级/同档自跃被拒 REC-1021、
 * 终局档再流转被拒 REC-1022 —— 行状态过期时原句照样上屏。成功后每次流转落一行留痕。
 */
export async function transitionRecruitmentCandidate(input: { id: string; targetStatus: number; remark: string }): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '流转候选人状态')
  if (!input.id) throw new Error('缺少候选人 id')
  if (!(input.targetStatus > 0) || !STAGE_OPTIONS.some((o) => o.code === input.targetStatus)) {
    throw new Error('请选择流转目标档位')
  }
  const body: Record<string, unknown> = {
    id: input.id,
    targetStatus: input.targetStatus,
    remark: input.remark.trim() || undefined,
  }
  unwrapVoid(await post<Envelope<unknown>>('/recruitment/candidate/transition', body), '流转候选人状态')
  await refreshCandidatesAndFunnel()
}

/** 删除候选人 (软删不占撞档位; 查无 REC-1010) */
export async function deleteRecruitmentCandidate(id: string): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '删除候选人')
  if (!id) throw new Error('缺少候选人 id')
  unwrapVoid(await post<Envelope<null>>('/recruitment/candidate/delete', { id }), '删除候选人')
  await Promise.all([refreshCandidatesAndFunnel(), loadRecruitmentJobOptions()])
}

// ──── 招聘职位写动作 (id 空 = 新增; 在招开关只经 toggle; 守卫拒因一律后端原句上屏) ────

/**
 * 新增/编辑招聘职位 (在招开关不在本表单 —— 只经 toggleRecruitmentJob 改)。
 * 前端只做必填/值域薄预检; 岗位查无 (REC-1051)/一岗一在招档 (REC-1052)/
 * 人数 1~999 (REC-1053)/渠道失效 (REC-1056) 以后端闸为准。
 */
export async function saveRecruitmentJob(form: RecruitmentJobForm): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '保存招聘职位')
  if (!form.positionId) throw new Error('关联岗位为必填')
  const headcount = Math.trunc(form.headcount)
  if (!(headcount >= 1 && headcount <= 999)) throw new Error('招聘人数须为 1~999')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    positionId: form.positionId,
    title: form.title.trim() || undefined,
    headcount,
    dutyRequire: form.dutyRequire.trim() || undefined,
    channelIds: form.channelIds,
  }
  unwrapVoid(await post<Envelope<unknown>>('/recruitment/job/save', body), '保存招聘职位')
  await Promise.all([loadRecruitmentJobs(lastJobQuery), loadRecruitmentJobOptions()])
}

/** 开/停招聘翻转 (回显职位行; 停招后候选人不可新挂 REC-1055, 既有挂档不清退) */
export async function toggleRecruitmentJob(id: string): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '切换招聘状态')
  if (!id) throw new Error('缺少职位 id')
  unwrapVoid(await post<Envelope<unknown>>('/recruitment/job/toggle', { id }), '切换招聘状态')
  await Promise.all([loadRecruitmentJobs(lastJobQuery), loadRecruitmentJobOptions()])
}

/** 删除招聘职位 (逻辑删; 仍有候选人投递记录被拒 REC-1054 原句上屏, 先清候选人) */
export async function deleteRecruitmentJob(id: string): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '删除招聘职位')
  if (!id) throw new Error('缺少职位 id')
  unwrapVoid(await post<Envelope<null>>('/recruitment/job/delete', { id }), '删除招聘职位')
  await Promise.all([loadRecruitmentJobs(lastJobQuery), loadRecruitmentJobOptions()])
}

// ──── 面试安排写动作 (待面是唯一可变窗口; 完成/爽约走 finish、取消走 cancel) ────

/**
 * 新建/编辑面试 (id 空 = 新建恒待面; 编辑只改时刻/形式/地点/备注)。
 * 前端只做必填薄预检与「yyyy-MM-dd HH:mm」词面组装; 时刻格式 (REC-1061)/形式码值 (REC-1062)/
 * 候选人档位轻闸 (REC-1064, 只 31/40 可排)/定格态不可改 (REC-1065) 以后端闸为准, 拒因原句上屏。
 */
export async function saveRecruitmentInterview(form: RecruitmentInterviewForm): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '保存面试安排')
  const candidateId = form.candidateId.trim()
  // 编辑也要带 candidateId (DTO @NotBlank; 弹窗打开时从行回填, 界面上不可改)
  if (!candidateId) throw new Error('请选择或填写候选人')
  if (!form.interviewAt) throw new Error('面试时间为必填')
  if (!(form.way > 0)) throw new Error('面试形式为必填')
  const place = form.place.trim()
  if (!place) throw new Error('面试地点或链接为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    candidateId,
    interviewAt: form.interviewAt,
    way: form.way,
    place,
    remark: form.remark.trim() || undefined,
  }
  unwrapVoid(await post<Envelope<unknown>>('/recruitment/interview/save', body), '保存面试安排')
  await loadRecruitmentInterviews(lastInterviewQuery)
}

/** 登记面试结果 (result 只许 2 完成 / 3 爽约; 意见随结果留痕; 定格后再动被拒 REC-1065) */
export async function finishRecruitmentInterview(input: { id: string; result: number; opinion: string }): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '登记面试结果')
  if (!input.id) throw new Error('缺少面试 id')
  if (input.result !== INTERVIEW_STATUSES.done && input.result !== INTERVIEW_STATUSES.absent) {
    throw new Error('面试结果只许完成或爽约')
  }
  // 完成必填意见〔自研口径〕: 已完成的面试是候选人进录用/淘汰结论的前置证据 (REC-1066), 空话不如不登记
  if (input.result === INTERVIEW_STATUSES.done && !input.opinion.trim()) {
    throw new Error('登记「完成」请填写结果意见')
  }
  const body: Record<string, unknown> = {
    id: input.id,
    result: input.result,
    opinion: input.opinion.trim() || undefined,
  }
  unwrapVoid(await post<Envelope<unknown>>('/recruitment/interview/finish', body), '登记面试结果')
  await loadRecruitmentInterviews(lastInterviewQuery)
}

/** 取消面试 (仅待面态; reason 折写备注位留痕, 空 = 原备注不动) */
export async function cancelRecruitmentInterview(input: { id: string; reason: string }): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '取消面试')
  if (!input.id) throw new Error('缺少面试 id')
  const body: Record<string, unknown> = { id: input.id, reason: input.reason.trim() || undefined }
  unwrapVoid(await post<Envelope<unknown>>('/recruitment/interview/cancel', body), '取消面试')
  await loadRecruitmentInterviews(lastInterviewQuery)
}

// ──── Offer 链读端点 (V116 深化第二刀; 状态机判定与文案单源在后端, 本层只折叠与归一) ────

/** Offer 分页并落 REC_OFFERS (Offer 页签筛选/翻页; 记住 query 供写后重拉) */
const recOffersSeq = reqSeq()

export async function loadRecruitmentOffers(q: RecruitmentOfferQuery): Promise<void> {
  lastOfferQuery = { ...q }
  const my = recOffersSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.status) params.set('status', q.status)
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/recruitment/offers?${params}`), '读取 Offer 列表')
  if (!recOffersSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  REC_OFFERS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toOfferRow)
  REC_OFFERS.total = intOr(pageShell.total, 0)
  REC_OFFERS.page = intOr(pageShell.page, q.page)
  REC_OFFERS.size = intOr(pageShell.size, q.size)
}

/** 单候选人 Offer 列表 (非分页, id 升序 = 签发时序; 候选人详情抽屉反查历史 offer 用; id 非法后端折空列表) */
export async function fetchCandidateOffers(candidateId: string): Promise<RecruitmentOfferRow[]> {
  if (!candidateId) return []
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/recruitment/candidate-offers?candidateId=${encodeURIComponent(candidateId)}`), '读取候选人 Offer')
  return (listOf<Record<string, unknown>>(shell.rows) ?? []).map(toOfferRow)
}

// ──── Offer 写动作 (一人一张有效 offer REC-1072; 状态机动作非法源态 REC-1076 原句上屏) ────

/**
 * 签发/编辑 Offer (id 空 = 新建草稿恒待发)。前端只做必填薄预检;
 * 候选人非 50 录用档拒 REC-1071、已有有效 Offer 拒 REC-1072、日期格式 REC-1073、
 * 薪资金额值域 REC-1074、编辑非待发窗口 REC-1075 —— 一律以后端闸为准, 拒因原句经
 * submitWithToast 上屏 (行状态过期时同理, 前端不预检)。
 */
export async function saveRecruitmentOffer(form: RecruitmentOfferForm): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '保存 Offer')
  const candidateId = form.candidateId.trim()
  const salaryText = form.salaryText.trim()
  const salaryAmount = form.salaryAmount.trim()
  if (!candidateId) throw new Error('请选择或填写候选人')
  if (!salaryText) throw new Error('薪资文案为必填')
  if (!salaryAmount) throw new Error('薪资金额为必填')
  if (!form.entryDate) throw new Error('预计入职日为必填')
  if (!form.validUntil) throw new Error('Offer 有效期为必填')
  const body: Record<string, unknown> = {
    id: form.id || undefined,
    candidateId,
    salaryText,
    salaryAmount,
    entryDate: form.entryDate,
    validUntil: form.validUntil,
    remark: form.remark.trim() || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/recruitment/offer/save', body), '保存 Offer')
  await loadRecruitmentOffers(lastOfferQuery)
}

/** 发送 Offer (待发 → 已发待接受, 落发出时间; 其余源态 REC-1076 原句上屏) */
export async function sendRecruitmentOffer(id: string): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '发送 Offer')
  if (!id) throw new Error('缺少 Offer id')
  unwrap(await post<Envelope<unknown>>('/recruitment/offer/send', { id }), '发送 Offer')
  await loadRecruitmentOffers(lastOfferQuery)
}

/**
 * 候选人回执登记 (accept = 已接受, 成为该候选人 50→53 已入职跃迁的前置证据 REC-1077;
 * decline = 已拒绝)。opinion 留痕可空 (DTO 闸); 非「已发待接受」源态执行被拒 REC-1076 原句上屏。
 */
export async function replyRecruitmentOffer(input: { id: string; accept: boolean; opinion: string }): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '登记 Offer 回执')
  if (!input.id) throw new Error('缺少 Offer id')
  const path = input.accept ? '/recruitment/offer/accept' : '/recruitment/offer/decline'
  const action = input.accept ? '接受 Offer' : '拒绝 Offer'
  const body: Record<string, unknown> = { id: input.id, opinion: input.opinion.trim() || undefined }
  unwrap(await post<Envelope<unknown>>(path, body), action)
  await loadRecruitmentOffers(lastOfferQuery)
}

/** 撤回 Offer (待发或已发待接受 → 已撤回, 终局定格并释放有效 offer 占位; 终局态 REC-1076 原句上屏) */
export async function withdrawRecruitmentOffer(id: string): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '撤回 Offer')
  if (!id) throw new Error('缺少 Offer id')
  unwrap(await post<Envelope<unknown>>('/recruitment/offer/withdraw', { id }), '撤回 Offer')
  await loadRecruitmentOffers(lastOfferQuery)
}

// ──── 人才库读写 (只收终局档 32/43/54; 出池 = 软删, 档案与轨迹原样) ────

/** 人才库分页并落 REC_TALENTPOOLS (tag 标签等值包含筛 + keyword 姓名/手机模糊; 记住 query 供写后重拉) */
const recPoolsSeq = reqSeq()

export async function loadRecruitmentTalentpools(q: RecruitmentTalentpoolQuery): Promise<void> {
  lastPoolQuery = { ...q }
  const my = recPoolsSeq.next()
  const params = new URLSearchParams({ page: String(q.page), size: String(q.size) })
  if (q.tag.trim()) params.set('tag', q.tag.trim())
  if (q.keyword.trim()) params.set('keyword', q.keyword.trim())
  appendTableFilterParams(params, q.colFilters ?? {}, q.sort)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(`/recruitment/talentpools?${params}`), '读取人才库')
  if (!recPoolsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
  const pageShell = shell.rows ?? {}
  REC_TALENTPOOLS.rows = (listOf<Record<string, unknown>>(pageShell.rows) ?? []).map(toTalentpoolRow)
  REC_TALENTPOOLS.total = intOr(pageShell.total, 0)
  REC_TALENTPOOLS.page = intOr(pageShell.page, q.page)
  REC_TALENTPOOLS.size = intOr(pageShell.size, q.size)
}

/** 人才库详情 = 池位行 + 原候选人档案 + 漏斗轨迹只读引用 (池查无 REC-1080 原句折 Error) */
export async function fetchRecruitmentTalentpoolDetail(id: string): Promise<RecruitmentTalentpoolDetail> {
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown> }>>(
    `/recruitment/talentpool?id=${encodeURIComponent(id)}`), '读取人才库详情')
  const view = shell.rows ?? {}
  return {
    pool: toTalentpoolRow((view.pool ?? {}) as Record<string, unknown>),
    candidate: toCandidateRow((view.candidate ?? {}) as Record<string, unknown>),
    stageLogs: (listOf<Record<string, unknown>>(view.stageLogs) ?? []).map(toStageLogRow),
  }
}

/** 标签归一 (展示与提交共用): trim + 去空 + 去重; 单项 ≤20 字由输入框 maxlength 与后端 REC-1083/@Size 双闸 */
function normalizePoolTags(tags: readonly string[]): string[] {
  const out: string[] = []
  for (const t of tags) {
    const s = t.trim()
    if (s && !out.includes(s)) out.push(s)
  }
  return out
}

/**
 * 候选人入池 (终局档 32/43/54 才可, REC-1081 以后端为准, 非终局直填提交原句上屏;
 * 已在池 REC-1082 同理)。标签/备注可空。
 */
export async function addRecruitmentTalentpool(form: RecruitmentTalentpoolForm): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '候选人入池')
  const candidateId = form.candidateId.trim()
  if (!candidateId) throw new Error('请选择或填写候选人')
  const body: Record<string, unknown> = {
    candidateId,
    tags: normalizePoolTags(form.tags),
    remark: form.remark.trim() || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/recruitment/talentpool/add', body), '候选人入池')
  await loadRecruitmentTalentpools(lastPoolQuery)
}

/** 池内整新 (标签/备注全量覆盖, 空数组 = 清标签; 不换候选人挂靠; 池位查无 REC-1080) */
export async function updateRecruitmentTalentpool(form: RecruitmentTalentpoolForm): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '更新人才库信息')
  if (!form.id) throw new Error('缺少人才库 id')
  const body: Record<string, unknown> = {
    id: form.id,
    tags: normalizePoolTags(form.tags),
    remark: form.remark.trim() || undefined,
  }
  unwrap(await post<Envelope<unknown>>('/recruitment/talentpool/update', body), '更新人才库信息')
  await loadRecruitmentTalentpools(lastPoolQuery)
}

/** 出池 (软删池位行; 候选人档案与漏斗轨迹原样保留, 之后可再入池) */
export async function removeRecruitmentTalentpool(id: string): Promise<void> {
  assertApiOn(RECRUITMENT_API_ON, '招聘管理', '候选人出池')
  if (!id) throw new Error('缺少人才库 id')
  unwrapVoid(await post<Envelope<null>>('/recruitment/talentpool/remove', { id }), '候选人出池')
  await loadRecruitmentTalentpools(lastPoolQuery)
}

export async function queryCandidateFacets(
  q: { keyword?: string; status?: string; channelId?: string; positionId?: string },
  colKey: string, kw: string, activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/recruitment/candidates/facets', colKey, kw, activeFilters,
    { keyword: q.keyword?.trim() || undefined, status: q.status || undefined, channelId: q.channelId || undefined, positionId: q.positionId || undefined },
    { actionLabel: '读取候选人筛选项' })
}

export async function queryJobFacets(
  q: { keyword?: string; recruiting?: string },
  colKey: string, kw: string, activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/recruitment/jobs/facets', colKey, kw, activeFilters,
    { keyword: q.keyword?.trim() || undefined, recruiting: q.recruiting || undefined },
    { actionLabel: '读取职位筛选项' })
}

export async function queryInterviewFacets(
  q: { scope?: string; keyword?: string; status?: string },
  colKey: string, kw: string, activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/recruitment/interviews/facets', colKey, kw, activeFilters,
    { scope: q.scope || undefined, keyword: q.keyword?.trim() || undefined, status: q.status || undefined },
    { actionLabel: '读取面试筛选项' })
}

export async function queryOfferFacets(
  q: { keyword?: string; status?: string },
  colKey: string, kw: string, activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/recruitment/offers/facets', colKey, kw, activeFilters,
    { keyword: q.keyword?.trim() || undefined, status: q.status || undefined },
    { actionLabel: '读取 Offer 筛选项' })
}

export async function queryTalentpoolFacets(
  q: { keyword?: string; tag?: string },
  colKey: string, kw: string, activeFilters: ColumnFilterMap,
): Promise<FacetResult> {
  return queryServerFacets('/recruitment/talentpools/facets', colKey, kw, activeFilters,
    { keyword: q.keyword?.trim() || undefined, tag: q.tag?.trim() || undefined },
    { actionLabel: '读取人才库筛选项' })
}


// ──── 子模块转发 (刀D3 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export {
  STAGES, STAGE_OPTIONS, allowedTargets, stageLabel, stageBadge,
  INTERVIEW_WAYS, INTERVIEW_WAY_OPTIONS, INTERVIEW_STATUSES, interviewStatusBadge,
  INTERVIEWABLE_STAGES, INTERVIEW_SCOPES, OFFER_STATUSES, OFFER_STATUS_OPTIONS,
  offerStatusBadge, POOLABLE_STAGES,
} from './recruitmentStages'
export type {
  RecruitmentChannelRow, RecruitmentCandidateRow, RecruitmentJobRow, RecruitmentJobOption,
  RecruitmentInterviewRow, RecruitmentStageLogRow, RecruitmentStageCountRow, RecruitmentCandidateQuery,
  RecruitmentChannelForm, RecruitmentCandidateForm, RecruitmentJobQuery, RecruitmentJobForm,
  RecruitmentInterviewQuery, RecruitmentInterviewForm, RecruitmentOfferRow, RecruitmentTalentpoolRow,
  RecruitmentTalentpoolDetail, RecruitmentOfferQuery, RecruitmentTalentpoolForm, RecruitmentPage,
} from './recruitmentRows'

