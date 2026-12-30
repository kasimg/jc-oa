// 招聘域·阶段与面试/录用词表 (刀D3 自 data/recruitment.ts 拆出, 纯搬移零行为变化)
// 覆盖: 阶段码值/选项/流转表/徽标 + 面试方式与状态 + 录用状态 + 可面试/可入池阶段集。
// 纯词表叶 (零 data 层依赖); 台账与读写端点住 hub recruitment.ts。
export const STAGES = {
  screenPending: 30,
  screenPassed: 31,
  screenRejected: 32,
  interviewing: 40,
  interviewRejected: 43,
  hired: 50,
  onboarded: 53,
  givenUp: 54,
} as const

/** 档位下拉/计数卡 (升序八档; 文案与后端 statusText 同词) */
export const STAGE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: STAGES.screenPending, label: '待初筛' },
  { code: STAGES.screenPassed, label: '初筛通过' },
  { code: STAGES.screenRejected, label: '初筛淘汰' },
  { code: STAGES.interviewing, label: '面试中' },
  { code: STAGES.interviewRejected, label: '未录' },
  { code: STAGES.hired, label: '录用' },
  { code: STAGES.onboarded, label: '已入职' },
  { code: STAGES.givenUp, label: '放弃' },
]

/**
 * 单链跃迁许可表 (与 server RecruitmentStageEnum.TRANSITIONS 同表; 前端据此只出许可钮,
 * 终局不可逆与越级跃迁的最终判定仍在后端 REC-1021/1022 —— 列表行状态可能已过期,
 * 拿旧行提交时拒因原句照样经 submitWithToast 上屏, 这层预判只是少点一次死钮)。
 */
const STAGE_TRANSITIONS: Readonly<Record<number, readonly number[]>> = {
  [STAGES.screenPending]: [STAGES.screenPassed, STAGES.screenRejected],
  [STAGES.screenPassed]: [STAGES.interviewing, STAGES.screenRejected],
  [STAGES.interviewing]: [STAGES.hired, STAGES.interviewRejected],
  [STAGES.hired]: [STAGES.onboarded, STAGES.givenUp],
}

/** 本档可流转的目标档 (终局档无出边 = 空数组) */
export function allowedTargets(status: number): readonly number[] {
  return STAGE_TRANSITIONS[status] ?? []
}

/** 档位码 → 文案 (未登记码兜空串不炸展示, 同后端 textOf 口径) */
export function stageLabel(code: number): string {
  return STAGE_OPTIONS.find((o) => o.code === code)?.label ?? ''
}

/** 档位码 → 徽标色档 (内嵌 badge 用, 红线 E4 只禁浮层借用 *-soft; 文案一律吃后端 statusText) */
export function stageBadge(code: number): string {
  if (code === STAGES.onboarded) return 'up'
  if (code === STAGES.screenRejected || code === STAGES.interviewRejected) return 'down'
  if (code === STAGES.interviewing) return 'warn'
  if (code === STAGES.screenPassed) return 'info'
  if (code === STAGES.hired) return 'teal'
  return 'mute'
}

// ──── 面试形式/状态常量 (红线 A3: 标签映射只住 data 层; 码值照后端 RecruitmentInterviewWayEnum / StatusEnum) ────

/** 面试形式码 (1 现场 / 2 电话 / 3 视频; 列表文案吃后端 wayText, 这里只供下拉选项) */
export const INTERVIEW_WAYS = { onsite: 1, phone: 2, video: 3 } as const

export const INTERVIEW_WAY_OPTIONS: readonly { code: number; label: string }[] = [
  { code: INTERVIEW_WAYS.onsite, label: '现场面试' },
  { code: INTERVIEW_WAYS.phone, label: '电话面试' },
  { code: INTERVIEW_WAYS.video, label: '视频面试' },
]

/** 面试状态码 (1 待面 / 2 完成 / 3 爽约 / 4 取消; 完成/爽约走 finish、取消走 cancel, 定格后不可再变) */
export const INTERVIEW_STATUSES = { pending: 1, done: 2, absent: 3, cancelled: 4 } as const

/** 面试状态 → 徽标色档 (文案吃后端 statusText) */
export function interviewStatusBadge(code: number): string {
  if (code === INTERVIEW_STATUSES.done) return 'up'
  if (code === INTERVIEW_STATUSES.absent) return 'down'
  if (code === INTERVIEW_STATUSES.pending) return 'warn'
  return 'mute'
}

/** 可排面的候选人档位 (轻闸 REC-1064 只拦后端侧; 前端按 31/40 出候选人候选, 过期行提交照样原句上屏) */
export const INTERVIEWABLE_STAGES: readonly number[] = [STAGES.screenPassed, STAGES.interviewing]

/** 面试列表视角三档 (scope 折后端 GET 参数; 非法值后端折 upcoming〔自研定案〕) */
export const INTERVIEW_SCOPES: readonly { key: string; label: string }[] = [
  { key: 'today', label: '今日' },
  { key: 'upcoming', label: '即将到来' },
  { key: 'all', label: '全部' },
]

// ──── Offer 链与人才库常量 (V116 深化; 红线 A3: 标签映射只住 data 层; 码值照后端 RecruitmentOfferStatusEnum) ────

/** Offer 五档码 (1 待发 / 2 已发待接受 / 3 已接受 / 4 已拒绝 / 5 已撤回; 3/4/5 终局定格) */
export const OFFER_STATUSES = { pending: 1, sent: 2, accepted: 3, declined: 4, withdrawn: 5 } as const

/** Offer 状态筛选下拉 (文案与后端 statusText 同词; 列表徽标文案仍吃后端回显) */
export const OFFER_STATUS_OPTIONS: readonly { code: number; label: string }[] = [
  { code: OFFER_STATUSES.pending, label: '待发' },
  { code: OFFER_STATUSES.sent, label: '已发待接受' },
  { code: OFFER_STATUSES.accepted, label: '已接受' },
  { code: OFFER_STATUSES.declined, label: '已拒绝' },
  { code: OFFER_STATUSES.withdrawn, label: '已撤回' },
]

/** Offer 状态 → 徽标色档 (内嵌 badge 用; 终局三档各归色, 未登记码兜灰) */
export function offerStatusBadge(code: number): string {
  if (code === OFFER_STATUSES.accepted) return 'up'
  if (code === OFFER_STATUSES.declined) return 'down'
  if (code === OFFER_STATUSES.sent) return 'info'
  if (code === OFFER_STATUSES.pending) return 'warn'
  return 'mute'
}

/**
 * 可入池的终局档位 (REC-1081 展示侧预判: 32 初筛淘汰 / 43 未录 / 54 放弃;
 * 53 已入职走员工口径不归池〔后端自研定案〕)。行状态过期时直填 id 提交照样被拒、原句上屏。
 */
export const POOLABLE_STAGES: readonly number[] = [STAGES.screenRejected, STAGES.interviewRejected, STAGES.givenUp]

// ──── 行形状 (照后端视图 record 的 camelCase 实键) ────

