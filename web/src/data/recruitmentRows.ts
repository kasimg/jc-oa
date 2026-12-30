// 招聘域·行形状单源 (刀D3 自 data/recruitment.ts 拆出, 纯搬移零行为变化)
// 纯类型模块: 渠道/候选人/岗位/面试/阶段留痕/录用/人才库的行、查询、表单与分页壳接口。
// 台账与归一化/读写端点住 hub recruitment.ts (type-only 回指, 零值依赖)。
import type { ColumnFilterMap, TableSortState } from '@/biz/tableFilter'

export interface RecruitmentChannelRow {
  id: string
  name: string
  enabled: boolean
  sortOrder: number
  /** 未删候选人挂档数 (删除守卫 REC-1030 依据) */
  candidateCount: number
  createdAt: string
}

/** 候选人行 (RecruitmentCandidateView; positionId 可空 = 未挂职位, V114 增量) */
export interface RecruitmentCandidateRow {
  id: string
  name: string
  mobile: string
  intentPosition: string
  /** 挂靠职位对应的 org 岗位 id (空串 = 未挂) */
  positionId: string
  positionName: string
  channelId: string
  channelName: string
  status: number
  statusText: string
  remark: string
  applyDate: string
  createdAt: string
}

/** 招聘职位行 (RecruitmentJobView; appliedCount = 该岗位未删候选人数, 后端聚合 SQL) */
export interface RecruitmentJobRow {
  id: string
  positionId: string
  positionName: string
  title: string
  headcount: number
  recruiting: boolean
  dutyRequire: string
  /** 投放渠道 id 快照 (JSONB 字符串数组; 渠道名前端自查 REC_CHANNELS, 后端不拼列) */
  channelIds: string[]
  appliedCount: number
  createdAt: string
}

/** 职位下拉选项源 (候选人建档/筛选共用; 与职位页签的分页状态分开, 避免筛选条件互相踩) */
export interface RecruitmentJobOption {
  id: string
  positionId: string
  title: string
  positionName: string
  recruiting: boolean
}

/** 面试安排行 (RecruitmentInterviewView; wayText/statusText 后端单源, 缺失折空串) */
export interface RecruitmentInterviewRow {
  id: string
  candidateId: string
  candidateName: string
  positionId: string
  positionName: string
  interviewAt: string
  way: number
  wayText: string
  place: string
  status: number
  statusText: string
  opinion: string
  remark: string
  createdAt: string
}

/** 流转留痕行 (RecruitmentStageLogView; 建档行 fromStatus=null、fromStatusText=空串) */
export interface RecruitmentStageLogRow {
  id: string
  fromStatus: number | null
  fromStatusText: string
  toStatus: number
  toStatusText: string
  remark: string
  createdAt: string
}

/** 漏斗单档计数 (RecruitmentStageCountView) */
export interface RecruitmentStageCountRow {
  status: number
  statusText: string
  count: number
}

/** 候选人分页查询参数 (status/channelId/positionId 空串 = 未筛选; 页码 1 起) */
export interface RecruitmentCandidateQuery {
  status: string
  channelId: string
  positionId: string
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 渠道新增/编辑表单 (照 RecruitmentChannelSaveRequest 实有键) */
export interface RecruitmentChannelForm {
  id: string
  name: string
  enabled: boolean
  sortOrder: number
}

/** 候选人建档/编辑表单 (照 RecruitmentCandidateSaveRequest 实有键; 档位不在表单字段面 —— 编辑不碰状态列) */
export interface RecruitmentCandidateForm {
  id: string
  name: string
  mobile: string
  intentPosition: string
  /** 挂靠职位 (传 org 岗位 id 字符串; 空串 = 不挂/不动原挂靠 —— 后端 updateById 非空列策略) */
  positionId: string
  channelId: string
  remark: string
  /** 空串 = 建档当日 (后端 REC-1040 格式闸) */
  applyDate: string
}

/** 职位分页查询参数 (recruiting 空串 = 全部; keyword 对外职位名模糊) */
export interface RecruitmentJobQuery {
  recruiting: string
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 职位新增/编辑表单 (照 RecruitmentJobSaveRequest; 在招开关不在这里 —— 只经 toggle 改) */
export interface RecruitmentJobForm {
  id: string
  positionId: string
  title: string
  headcount: number
  dutyRequire: string
  channelIds: string[]
}

/** 面试列表查询参数 (scope 三档; status 空串 = 未筛选) */
export interface RecruitmentInterviewQuery {
  scope: string
  status: string
  keyword?: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 面试新建/编辑表单 (照 RecruitmentInterviewSaveRequest; 时刻严格 "yyyy-MM-dd HH:mm" 词面, 后端 REC-1061 闸) */
export interface RecruitmentInterviewForm {
  id: string
  candidateId: string
  interviewAt: string
  way: number
  place: string
  remark: string
}

/** Offer 行 (RecruitmentOfferView; candidateName/positionName 后端批查带入, 缺失折空串。
 *  salaryAmount 经全局序列化出字符串词面 (可空语义折空串); 待发态 sentAt 出空串) */
export interface RecruitmentOfferRow {
  id: string
  candidateId: string
  candidateName: string
  positionId: string
  positionName: string
  salaryText: string
  salaryAmount: string
  entryDate: string
  validUntil: string
  status: number
  statusText: string
  sentAt: string
  opinion: string
  remark: string
  createdAt: string
}

/** 人才库行 (RecruitmentTalentpoolView; tags = JSONB 标签数组快照, joinedAt = 入池时刻词面) */
export interface RecruitmentTalentpoolRow {
  id: string
  candidateId: string
  candidateName: string
  mobile: string
  /** 原候选人档位 (终局档入池时快照, 后端 statusText 单源文案) */
  status: number
  statusText: string
  tags: string[]
  remark: string
  joinedAt: string
}

/** 人才库详情 (GET /recruitment/talentpool; 池位 + 原候选人档案 + 漏斗轨迹只读引用) */
export interface RecruitmentTalentpoolDetail {
  pool: RecruitmentTalentpoolRow
  candidate: RecruitmentCandidateRow
  stageLogs: RecruitmentStageLogRow[]
}

/** Offer 分页查询参数 (status 空串 = 未筛选; keyword 候选人姓名/手机模糊; 页码 1 起) */
export interface RecruitmentOfferQuery {
  status: string
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/** 人才库分页查询参数 (tag 标签等值包含筛, 空串 = 未筛选) */
export interface RecruitmentTalentpoolQuery {
  tag: string
  keyword: string
  page: number
  size: number
  colFilters?: ColumnFilterMap
  sort?: TableSortState
}

/**
 * Offer 签发/编辑表单 (照 RecruitmentOfferSaveRequest; salaryAmount 送字符串词面,
 * 数字/值域闸 REC-1074 与日期格式闸 REC-1073 以后端为准; 编辑不换候选人, candidateId 照原值带上)
 */
export interface RecruitmentOfferForm {
  id: string
  candidateId: string
  salaryText: string
  salaryAmount: string
  entryDate: string
  validUntil: string
  remark: string
}

/** 人才库入池/整新表单 (add 带 candidateId, update 带池位 id; tags 全量覆盖语义, 空数组 = 清标签) */
export interface RecruitmentTalentpoolForm {
  id: string
  candidateId: string
  tags: string[]
  remark: string
}

/** 分页列表容器 */
export interface RecruitmentPage<T> {
  rows: T[]
  total: number
  page: number
  size: number
}

// ──── 响应式状态 (真轨初始空, 等换水; 红线 A4: 状态只生在 data 层) ────
