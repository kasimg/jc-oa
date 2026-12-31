// 审批中心数据层 — /approval 页单源
// 契约照后端实装 (server com.jc.oa.hros.approval, controller + dto 实拿报文核对):
//   读 GET /api/approval/todo|mine|handled (data.rows = {total,page,size,rows[]} 嵌套一层分页壳;
//     mine 支持 formType/status 筛选, 非法筛选值同「未筛选」不报错)、
//     GET /api/approval/detail (data.rows = {form, steps[]} 单个详情对象);
//     Long 键 (id/total/count 等) 经全局 Jackson 序列化成字符串, 本层统一 Number 收敛。
//   写 POST /api/approval/form/apply|approve|reject|undo (回读 ApprovalDetailView, data 直出非壳);
//     HTTP 恒 200, 业务失败走信封 code (APR-1xxx), 本层把 code≠OK 折成 Error(后端原句人话) ——
//     拒因文案单源在后端 ApprovalErrorCode, 不在这层复写 (APR-1030 越权/1040 非发起人/1041 已审后撤/
//     1050 驳回意见必填/1060 非相关人详情等一律原句上屏)。
//   流程定义 (刀A): GET /api/approval/flowdef?formType= (data.rows = def 行或 null, 无分页壳;
//     发起全员, 读口不再投影准入) + POST /api/approval/flowdef/save
//     (画布整树保存, 写点 approval.flowdef.edit; route 写口已退役 —— 流程配置唯一写口);
//     树 JSON 形状单源后端 ApprovalFlowTreeParser, 结构化往返走 serializeFlowTree/parseFlowTree,
//     叶节点形状与旧 route 节点链同源 (serializeNodeList 一份折转, 另支持 dept_tag 第 7 来源)。
// 状态机口径 (1 审批中 → 2 通过 / 3 驳回 / 4 撤销; 类型码照 ApprovalTypeEnum:
//   1录用/2转正申请/3离职申请/4调岗/9请假/10外出/11出差/12加班/13打卡补卡/30调班/32销假;
//   结束日期必填/类型名一律吃服务端 customtype 下发 (launchable/endRequired/name 单源), 日期闸
//   APR-1002~1005 以后端为准; 补卡 ext 必填闸 APR-1082 以后端原句上屏; 刀5 起班次/时刻前端预检,
//   punchType 不收前端)。
// 轨口径照 org/personnel 裁决 (红线 G): 只认真轨 —— mock 种子不做; 写动作抛「未开启真轨」人话。
// 刀D1 拆分 (2026-11-09): 流程树/词表/画布 (approvalFlowShape) 组件与控件词表 (approvalComponents)
//   自定义类型 (approvalCustom) 三列表读端点+展示派生 (approvalLists) 链路预览 (approvalPreview)
//   域开关下沉 approvalShared —— 本文件保留类型值域 + 写动作 + 发起页上下文 + 汇总转发 (引用方 import 不变)。
import { get, post } from '@/api/http'
import { appParam, registerFallback } from '@/data/appParams'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { daysBetween, dateTimeLocalOf } from '@/utils/format'
import { APPROVAL_API_ON } from './approvalShared'
import {
  APPROVAL_FLOW_DEFS, CONDITION_DIMS, toFlowDefRow,
} from './approvalFlowShape'
import {
  APPROVAL_COMPONENTS, APPROVAL_CTRL_POOL, CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_LEAVE_TYPE,
  CUSTOM_CONTROL_LINES, ctrlTypeId,
} from './approvalComponents'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_TEMPLATES, endRequiredOf, isCustomFormType, launchableTemplates, typeNameOf } from './approvalCustom'
import type { ApprovalCustomTypeRow } from './approvalCustom'
import { durationHoursText, outingDurationText, refreshAfterWrite } from './approvalLists'

// ──── 枚举与值域常量 (红线 A3: 状态/类型标签映射只住 data 层; 码值照后端 enums 实装) ────

/** 请假类型码 (ApprovalTypeEnum 请假 = formType 9; 只有该型消费假种 + 半日档) */
export const LEAVE_FORM_TYPE = 9

/** 外出 / 出差 / 加班 / 打卡补卡 / 销假 / 离职类型码 (类型分叉判定用; 离职型 V162 露员工+离职类型/原因) */
export const OUTING_FORM_TYPE = 10
export const TRIP_FORM_TYPE = 11
/** 加班类型码 (工资考勤全链刀② C1: 该型 ext.startTime/endTime HH:mm 时段随视图带出) */
export const OVERTIME_FORM_TYPE = 12
export const PATCH_CARD_FORM_TYPE = 13
export const CANCEL_LEAVE_FORM_TYPE = 32
export const RESIGN_FORM_TYPE = 3

/** 资产五型码 (V168 自研段; ApprovalTypeEnum ASSET_* 单源; ext 载荷键 AssetConstants.FIELD_*) */
export const ASSET_ISSUE_FORM_TYPE = 40
export const ASSET_LOAN_FORM_TYPE = 41
export const ASSET_RETURN_FORM_TYPE = 42
export const ASSET_REPAIR_FORM_TYPE = 43
export const ASSET_SCRAP_FORM_TYPE = 44

/** 半日档选项 (ApprovalLeaveSlotEnum 1上午/2下午; 起止两列皆空 = 全天, 兼容旧整天载荷) */
export const SLOT_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: '上午' },
  { code: 2, label: '下午' },
]

/** 审批链级数上限 (后端 ApprovalProps oa.approval.chain-max-size 同值 = 代码默认; 配置覆盖经 /api/config 下发; 超了 APR-1011 原句兜底) */
export const CHAIN_MAX = 10

/** 抄送人上限 (ApprovalApplyRequest @Size(max=20) 同值) */
export const CC_MAX = 20

/** 附件个数上限 (本刀; 后端 oa.approval.attach-max-files 同值 = 代码默认) */
export const ATTACH_MAX = 10
registerFallback('approval.chainMaxSize', CHAIN_MAX)
registerFallback('approval.attachMaxFiles', ATTACH_MAX)

// ──── 行形状 (照后端视图 record 的 camelCase 实键; Long 键序列化成字符串) ────

/**
 * 单据行 (ApprovalFormView; reason = 申请事由, 兼作列表标题/摘要列)。
 * V145 扩列: ccUserIds 抄送人 id 数值列表 (JSONB 快照在服务端 Mapping 展开, Long 键经全局序列化
 * 收敛成字符串) / ext 类型扩展 JSON 原文 (前端按类型解析) / durationHours 一位小数小时
 * (补卡/调班 null) / routeId 命中路由留痕 (申请人自选链旧单 null)。
 */
export interface ApprovalRow {
  id: string
  formType: number
  formTypeText: string
  status: number
  statusText: string
  applicantUserId: string
  applicantName: string
  reason: string
  startDate: string
  endDate: string
  /** 请假扩展三列 (V117; 非请假型 null; 重提预填消费) */
  leaveType: number | null
  startSlot: number | null
  endSlot: number | null
  /** 加班时段 (工资考勤全链刀② C1; ext.startTime/endTime HH:mm 原样, 其余型空串) */
  startTime: string
  endTime: string
  undoReason: string
  createdAt: string
  ccUserIds: string[]
  ext: string
  durationHours: number | null
  routeId: string | null
  /** 单据金额 (本刀下发; 自定义型通用表单载荷, 其余型多为 null) */
  amount: number | null
  /** 附件 (本刀; JSONB 原文 [{id,name,size,type,at,by,path}], 服务端原文直发, 前端 JSON.parse) */
  attachments: ApprovalAttachFile[]
}

/** 审批附件元数据 (盘上实体在 FileStore biz=approval, path 相对路径; id 前端随机串) */
export interface ApprovalAttachFile {
  id: string
  name: string
  size: number
  type: string
  at: string
  by: string
  path: string
}

/** 审批链节点行 (ApprovalStepView; action null = 未处理; V145 扩 nodeKind 1审批/2抄送 + 签批方式文案) */
export interface ApprovalStepRow {
  id: string
  seq: number
  approverUserId: string
  approverName: string
  action: number | null
  actionText: string
  comment: string
  actedAt: string
  nodeKind: number
  signModeText: string
}

/** 单据详情 (ApprovalDetailView) */
export interface ApprovalDetail {
  form: ApprovalRow
  steps: ApprovalStepRow[]
}

/** 已处理行 (ApprovalHandledRowView = 单据 + 我在那张单上的动作留痕) */
export interface ApprovalHandledRow {
  form: ApprovalRow
  action: number | null
  actionText: string
  comment: string
  actedAt: string
}

/** 分页列表容器 (三个页签各一份) */
export interface ApprovalPage {
  rows: ApprovalRow[]
  total: number
  page: number
  size: number
}

/**
 * 发起审批表单 (照 ApprovalApplyRequest; 发起人 = 当前会话, 禁前端传)。
 * V145 刀2: approverIds 改可空 —— 命中路由时链由路由节点链物化, 仅「路由含申请人自选节点 /
 * 无任何路由」才需要选 (缺链拒因 APR-1072 以后端原句上屏); ccUserIds 自选抄送 (至多 20 人);
 * ext 类型扩展 JSON 原文 (弹窗按类型拼好, 只在有内容时随请求带)。
 */
export interface ApprovalApplyForm {
  formType: number | null
  approverIds: string[]
  /** 单人节点发起选定 (刀①: 每个「单人 + 范围多人」节点一人; 与 approverIds 队列分离) */
  singleUserIds?: string[]
  reason: string
  startDate: string
  endDate: string
  /** 请假扩展 (V117, 均可空): leaveType 1~4 / startSlot、endSlot 1上午 2下午; 非请假型或留空即全天未归因 */
  leaveType?: number | null
  startSlot?: number | null
  endSlot?: number | null
  ccUserIds: string[]
  ext: string
  /** 金额 (本刀; 自定义型选填, 落 hros_approval_form.amount, 条件「金额」维消费) */
  amount?: number | string | null
  /** 附件 (本刀; 全类型可选, FileStore biz=approval 落盘后的元数据数组) */
  attachments?: ApprovalAttachFile[]
}

/** 审批人下拉候选 (GET /api/sysadmin/users 的消费侧投影, 仅 id + 显示名) */
export interface ApprovalUserOption {
  id: string
  name: string
  /** 账号名 (重名区分的 acct 语义; 2026-11-08 SYS_ACCOUNTS 退役刀行扩, V162 端点行扩五字段) */
  username: string
  /** 角色码/角色名 (BR-SYS-8 单级并集同源解析; 无角色空串) */
  role: string
  roleName: string
  /** internal / supplier */
  type: string
  /** 供应商编号 (S-00xx 形; internal 为 null) */
  supplierId: string | null
}

// ──── 流程定义读 (刀A; 刀2 变体体系退役, 缓存与保存口在 approvalFlowShape) ────

/**
 * 流程模板全集 (刀A): 组件词表 19 预设码 + 已拉到的模板行 (含 2000+ 段) 并发 GET /approval/flowdef,
 * 字典型台账口径 —— 单型网络失败该型缺键 (消费方视为未建定义, 画布空白), 整体不 throw。
 * def=null 表示该型未建默认流程 (画布空白, 行为同旧「无路由走自选链」)。
 * 本刀起 rows 另出 approverUserIds/ccUserIds (发起侧自选追加允许集, 后端已展开为 sys_user id;
 * null/缺键 = 不限), choiceUserIds (申请人自选范围允许集, 同上; null = 不限), 随行入缓存供发起弹窗候选过滤。
 * rows 四键含 singleNodes (单人节点发起选人候选, 缺键折空表), 同样随行入缓存。
 */
export async function loadApprovalFlowDefs(): Promise<void> {
  // 组件词表 19 预设码兜底 (customtype 拉取失败也保流程设计器可编辑)
  // + 已拉到的模板行 (含 2000+ 自建); 去重并发
  const codes = [...new Set([...APPROVAL_COMPONENTS.map((c) => c.code),
    ...Object.values(APPROVAL_TEMPLATES).map((t) => t.formType)])]
  await Promise.all(codes.map(async (code) => {
    try {
      const shell = unwrap(await get<Envelope<{
        rows?: {
          def?: Record<string, unknown> | null
          approverUserIds?: unknown
          ccUserIds?: unknown
          choiceUserIds?: unknown
          singleNodes?: unknown
        } | null
      }>>(`/approval/flowdef?formType=${code}`), '读取流程定义')
      const raw = shell.rows?.def as Record<string, unknown> | null | undefined
      APPROVAL_FLOW_DEFS[String(code)] = raw && 'formType' in raw
        ? toFlowDefRow(raw, shell.rows?.approverUserIds, shell.rows?.ccUserIds, shell.rows?.singleNodes,
          shell.rows?.choiceUserIds)
        : null
    } catch {
      delete APPROVAL_FLOW_DEFS[String(code)]
    }
  }))
}

// ──── 写动作 (红线 A9: 失败一律 throw Error(后端原句); 视图只经 submitWithToast 收口) ────

/**
 * 发起/重提共用的薄预检 + 请求体拼装 (id/formType 不进公共体):
 * 链长/止日必填二分 + 抄送上限; 请假扩展三列仅请假型透传。
 * 事由/起始日必填只对内置型 —— 自定义型 (2000+) 全去预设, 两者可空 (2026-11-12)。
 */
function buildApprovalPayload(form: ApprovalApplyForm, formType: number | null): Record<string, unknown> {
  const ids = form.approverIds.map((s) => s.trim()).filter(Boolean)
  if (ids.length > appParam('approval.chainMaxSize')) {
    throw new Error(`审批链至多 ${appParam('approval.chainMaxSize')} 级`)
  }
  const custom = isCustomFormType(formType)
  if (!custom && !form.reason.trim()) throw new Error('申请事由为必填')
  if (!custom && !form.startDate) throw new Error('开始日期为必填')
  if (endRequiredOf(formType) && !form.endDate) throw new Error('该类型需填写结束日期')
  const ccIds = form.ccUserIds.map((s) => s.trim()).filter(Boolean)
  if (ccIds.length > CC_MAX) throw new Error(`抄送人至多 ${CC_MAX} 人`)
  const attachments = form.attachments ?? []
  if (attachments.length > appParam('approval.attachMaxFiles')) {
    throw new Error(`附件至多 ${appParam('approval.attachMaxFiles')} 个`)
  }
  const singleIds = (form.singleUserIds ?? []).map((s) => s.trim()).filter(Boolean)
  return {
    approverUserIds: ids.length ? ids : undefined,
    singleUserIds: singleIds.length ? singleIds : undefined,
    reason: form.reason.trim() || undefined,
    startDate: form.startDate || undefined,
    endDate: form.endDate || undefined,
    // 请假扩展三列仅请假型透传 (0/null 折 undefined 交后端按全天/未归因兼容旧载荷)
    leaveType: formType === LEAVE_FORM_TYPE ? (form.leaveType || undefined) : undefined,
    startSlot: formType === LEAVE_FORM_TYPE ? (form.startSlot || undefined) : undefined,
    endSlot: formType === LEAVE_FORM_TYPE ? (form.endSlot || undefined) : undefined,
    ccUserIds: ccIds.length ? ccIds : undefined,
    ext: form.ext.trim() || undefined,
    amount: form.amount || undefined,
    attachments: attachments.length ? attachments : undefined,
  }
}

/**
 * 补卡月度用量读面 (workDate = 补卡日期所在自然月; 空串 = 当前自然月)。
 * 与发起闸同源 (ApprovalPatchCardRuleValidator): used 含审批中 + 已通过, limit 组上限优先、
 * 未配落全局; 读面形状异常/失败折 null (组件不显示不拦, 后端 APR-1123 权威兜底)。
 */
export async function fetchPatchCardUsage(workDate: string): Promise<PatchCardUsage | null> {
  const query = workDate ? `?workDate=${encodeURIComponent(workDate)}` : ''
  const shell = unwrap(await get<Envelope<{ rows?: unknown }>>(
    `/approval/patchcard/usage${query}`), '读取补卡次数')
  const row = shell.rows
  if (!row || typeof row !== 'object' || Array.isArray(row)) return null
  const used = Number((row as Record<string, unknown>).used)
  const limit = Number((row as Record<string, unknown>).limit)
  return Number.isFinite(used) && Number.isFinite(limit) ? { used, limit } : null
}

/**
 * 发起审批 (提交即「审批中」, 无草稿态)。
 * V145 刀2: 审批链改可空 —— 命中路由时链由路由规则物化, 前端不再硬性必填
 * (「无路由且未选」的后端闸 APR-1072 原句上屏)。补卡 ext 必填闸 (APR-1082)
 * 不做字段级预检, 拒因原句带字段名直接上屏。
 */
export async function applyApproval(form: ApprovalApplyForm): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '发起审批')
  if (form.formType === null) throw new Error('审批类型为必填')
  const body = { formType: form.formType, ...buildApprovalPayload(form, form.formType) }
  unwrap(await post<Envelope<unknown>>('/approval/form/apply', body), '发起审批')
  await refreshAfterWrite()
}

/** 企微导入试点的固定批次标记 (V277; 非空 = 全链静默, 可按批整删) */
export const BACKFILL_IMPORT_BATCH = 'wecom-pilot-v1'

/**
 * 管理员历史补录 (企微导入试点 D4): 原申请人 + 原发起时间 + 批次标记, 后端仅 admin (APR-1144);
 * 补录单按原时间落 created_at 并全链静默。applyTime 入参形 = OaDateTimeField 的
 * 「yyyy-MM-dd HH:mm:ss」, 转 ISO「T」形在 utils/format 单源后随请求走。
 */
export async function backfillApproval(
  form: ApprovalApplyForm,
  opts: { applicantUserId: string; applyTime: string; importBatch: string },
): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '补录历史审批单')
  if (form.formType === null) throw new Error('审批类型为必填')
  if (!opts.applicantUserId) throw new Error('请选择原申请人')
  if (!opts.applyTime) throw new Error('请填写原发起时间')
  const body = {
    formType: form.formType,
    ...buildApprovalPayload(form, form.formType),
    applicantUserId: opts.applicantUserId,
    applyTime: dateTimeLocalOf(opts.applyTime),
    importBatch: opts.importBatch,
  }
  unwrap(await post<Envelope<unknown>>('/approval/form/backfill', body), '补录历史审批单')
  await refreshAfterWrite()
}

/** 同意当前节点 (仅当前处理人; 意见可空; 越权 APR-1030 / 终局后动作 APR-1032 原句上屏) */
export async function approveApproval(id: string, comment: string): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '同意审批')
  unwrap(await post<Envelope<unknown>>('/approval/form/approve', {
    id, comment: comment.trim() || undefined,
  }), '同意审批')
  await refreshAfterWrite()
}

/** 驳回当前节点 (意见必填 = 后端 APR-1050 双钉第二道, 前端同口径预拦; 驳回即终局) */
export async function rejectApproval(id: string, comment: string): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '驳回审批')
  if (!comment.trim()) throw new Error('驳回意见为必填')
  unwrap(await post<Envelope<unknown>>('/approval/form/reject', { id, comment: comment.trim() }), '驳回审批')
  await refreshAfterWrite()
}

/** 撤销 (仅发起人 + 审批中 + 未审前; APR-1040/1041/1032 拒因原句上屏; 原因 ≤50 字) */
export async function undoApproval(id: string, reason: string): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '撤销审批')
  if (reason.trim().length > 50) throw new Error('撤销原因过长（至多 50 字）')
  unwrap(await post<Envelope<unknown>>('/approval/form/undo', {
    id, reason: reason.trim() || undefined,
  }), '撤销审批')
  await refreshAfterWrite()
}

/** 催办 (V162: 仅发起人 + 审批中; 当前节点未处理审批人各收一条站内信, 回提醒人数) */
export async function urgeApproval(id: string): Promise<number> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '催办审批')
  const n = unwrap(await post<Envelope<number | string>>('/approval/form/urge', { id }), '催办审批')
  return Number(n)
}

/** 驳回单重新提交 (V162: 仅发起人 + 仅已驳回; 新单指回旧单, 旧单留痕保留; formType 由后端取旧单) */
export async function resubmitApproval(id: string, form: ApprovalApplyForm): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '重新提交审批')
  if (form.formType === null) throw new Error('审批类型为必填')
  const body = { id, ...buildApprovalPayload(form, form.formType) }
  unwrap(await post<Envelope<unknown>>('/approval/form/resubmit', body), '重新提交审批')
  await refreshAfterWrite()
}

// ──── 条件维度派生 (F2 元数据 + 模板预设; 吃词表/值域/组件/自定义缓存, 留 hub 防回指环) ────

/**
 * 按型可用条件维度 (F2 元数据; 照后端 ApprovalConditionDimEnum.availableDims 抄):
 * 请假(9) 部门+时长+时长天+假种; 考勤四型(10/11/12/32) 部门+时长+时长天 (配给刀③: 天数维
 * 跨班次不失真); 薪酬三型(100/101/103) 部门+金额; 其余内置型只有部门 —— 刀2 起全类型
 * 加员工标签+发起人维 (照后端 availableDims 同步: 发起人承载发起准入)。
 * 自定义型(2000+) 不在本函数折 —— 预设集走 dimsPresetFor 按行推导 (组件/控件), 缓存缺行
 * 时兜底部门+标签 (2026-11-13 金额维度贯通: 拿不到模板不再恒给金额, 拉到再给)。
 */
export function dimsForFormType(formType: number): string[] {
  if (formType === LEAVE_FORM_TYPE) {
    return [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator,
      CONDITION_DIMS.duration, CONDITION_DIMS.durationDays, CONDITION_DIMS.leaveType]
  }
  if ([OUTING_FORM_TYPE, TRIP_FORM_TYPE, 12, CANCEL_LEAVE_FORM_TYPE].includes(formType)) {
    return [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator,
      CONDITION_DIMS.duration, CONDITION_DIMS.durationDays]
  }
  if ([100, 101, 103].includes(formType)) {
    return [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator,
      CONDITION_DIMS.amount]
  }
  return [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator]
}

/** 行模板是否配了明细金额列 (镜像后端 ApprovalCustomTypeMapping.linesAmountOn: controls 里
 *  每个 lines 实例的 children 含 amount 类型即真 —— 按 ctrlTypeId 判, 防御 amount 实例 id) */
function rowLinesAmountOn(row: ApprovalCustomTypeRow): boolean {
  return row.controls.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_LINES
    && (row.meta[k]?.children ?? []).some((c) => ctrlTypeId(c.t) === CUSTOM_CONTROL_AMOUNT))
}

/**
 * 模板预设维度 (照后端 FlowDefWriteService.presetOf + ApprovalConditionDimEnum.customDims,
 * 条件维刀): 内置型 = 组件自带维 (dimsForFormType); 自定义型按行折 —— 部门/员工标签/发起人
 * 恒有 (刀2: 发起人承载发起准入), 金额挂金额控件**或明细金额列** (2026-11-13 贯通: 明细合计
 * 回填 form.amount, 运行时等价), 假种挂假期类型供给 (绑 leave 组件或控件池挂 leaveType;
 * resign 同名 leaveType 是离职类型不算)。
 * 条件抽屉维度显隐单源 = 本集 (condDims 开关机制已退役)。
 */
export function dimsPresetFor(formType: number): string[] {
  const row = APPROVAL_TEMPLATES[String(formType)]
  if (!row || !isCustomFormType(formType)) {
    return dimsForFormType(formType)
  }
  const dims: string[] = [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator]
  if (row.controls.includes(CUSTOM_CONTROL_AMOUNT) || rowLinesAmountOn(row)) {
    dims.push(CONDITION_DIMS.amount)
  }
  if (row.component === 'leave' || row.controls.includes(CUSTOM_CONTROL_LEAVE_TYPE)) {
    dims.push(CONDITION_DIMS.leaveType)
  }
  return dims
}

// ──── 设计器控件库候选池 (内置型子集; 吃 isCustomFormType/领用码, 留 hub 防 approvalCustom 回指环) ────

/** 内置型控件库禁用三件: 金额/假期类型与内置顶层列双轨, 明细是领用域件。
 *  附件 (attach) 2026-11-16 移出禁用 —— 内置型模板可自行配 attach 控件, 无组件默认必带附件区。 */
export const BUILTIN_CTRL_BLOCKED: readonly string[] = [
  CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_LEAVE_TYPE, CUSTOM_CONTROL_LINES,
]

/** 设计器通用控件候选 (内置型减四件, 领用 40 与 2000+ 全池; 业务页签两件不走本函数) */
export function ctrlPoolFor(formType: number | null | undefined): typeof APPROVAL_CTRL_POOL {
  if (isCustomFormType(formType) || formType === ASSET_ISSUE_FORM_TYPE) return APPROVAL_CTRL_POOL
  return APPROVAL_CTRL_POOL.filter((c) => !BUILTIN_CTRL_BLOCKED.includes(c.key))
}

// ──── 类型选项派生 (发起下拉/列表筛选; 单源 = 服务端 customtype 下发行, 零前端码表) ────

/** 发起类型选项 (只认 launchable 行; label = 行 name, 排序同流程列表 —— 发起下拉与审批列表
 *  筛选同一份模板缓存折出, 改名两表面同步; 停发/隐藏行不出, 但类型名回显照常) */
export function launchTypeOptions():
{ code: number; label: string; endRequired: boolean; custom: boolean }[] {
  return launchableTemplates().map((t) => ({
    code: t.formType, label: t.name, endRequired: t.endRequired, custom: !t.preset,
  }))
}

/** 类型名 (设计器回显/重提展示; 吃模板缓存全量行 —— 停发/隐藏/停用行照常回显, 历史不空白) */
export function formTypeLabel(code: number): string {
  return typeNameOf(code)
}

/** 表头筛选类型字典标签 (数字码折模板名, 空/非数字兜原值) */
export function formTypeFilterLabel(value: string): string {
  const code = Number(value)
  if (!value || !Number.isFinite(code)) return value
  return typeNameOf(code) || value
}

// ──── 路由写口已退役 (刀A: 流程配置唯一写口 = saveApprovalFlowDef 画布整树; 路由表进只读
// 维护态, 运行时「定义未建回退 route」在服务端完成, 前端不再消费) ────

// ──── 发起页条件求值上下文 (吃值域/自定义缓存, 留 hub 防回指环; 解树在 approvalPreview) ────

/** 起止日历跨度天数 (止−起+1, 走 utils/format.daysBetween 单源)。与后端
 *  ApprovalDurationUtils.spanDays 同式 (parity 单测钉死); 半日档不参与 —— 半日档只进
 *  小时折算。缺起日 = null (天数维判不了); 止日空 = 单日; 倒挂照算 (≤0 不命中正区间)。 */
export function spanDaysOf(
  startDate: string | null | undefined, endDate: string | null | undefined,
): number | null {
  if (!startDate) return null
  return daysBetween(startDate, endDate || startDate) + 1
}

/** HH:mm → 当日分钟 (非法折 null; 与服务端 LocalTime 值域同口径) */
function hhmmMinutesOf(text: string): number | null {
  const m = /^(\d{2}):(\d{2})$/.exec(text.trim())
  if (!m) return null
  const h = Number(m[1])
  const min = Number(m[2])
  if (h > 23 || min > 59) return null
  return h * 60 + min
}

/**
 * 公出外出时长 (小时, 1 位小数): 两端时刻完整直差, 跨天按完整直差
 * (11-20 09:00 ~ 11-21 12:00 = 27.0); 时刻缺失/非法/同日倒挂一律 null (展示「—」)。
 * 纯展示折算 —— 服务端只做成对合法闸, 时长不落库、不影响任何回写。
 */
export function outingDurationHours(
  startDate: string, startTime: string, endDate: string, endTime: string,
): number | null {
  const s = hhmmMinutesOf(startTime)
  const e = hhmmMinutesOf(endTime)
  if (s === null || e === null || !startDate || !endDate) return null
  const total = daysBetween(startDate, endDate) * 1440 + e - s
  return total > 0 ? Math.round(total / 6) / 10 : null
}

/**
 * 加班时长 (小时, 1 位小数): 同日开始/结束时刻直差 (加班恒单日 —— 跨天由后端
 * OVERTIME_SINGLE_DAY 拒, 不参与折算); 时刻缺失/非法/同日倒挂一律 null (展示「—」)。
 * 表内为预估试算 —— 批准后实发补偿时长仍按打卡口径 (AttendanceOvertimeHandler 不动)。
 */
export function overtimeDurationHours(startTime: string, endTime: string): number | null {
  const s = hhmmMinutesOf(startTime)
  const e = hhmmMinutesOf(endTime)
  if (s === null || e === null) return null
  const diff = e - s
  return diff > 0 ? Math.round(diff / 6) / 10 : null
}

/** 加班 ext 原文 (时刻选填; 空对象折空串 = 请求不带, 成对性与值域交后端既有 APR-1107 原句上屏) */
export function overtimeExtJson(startTime: string, endTime: string): string {
  return startTime || endTime
    ? JSON.stringify({ startTime: startTime || undefined, endTime: endTime || undefined })
    : ''
}

/** 加班起止跨天 (网页端 D1 必填 + 同日闸; 后端 APR-1108 同口径, 空日期不判) */
export function overtimeCrossDay(startDate: string, endDate: string): boolean {
  return !!startDate && !!endDate && startDate !== endDate
}

/** 离职原因文字上限 (刀⑤ D37, 离职单 leave_reason_desc VARCHAR(200) 同宽) */
export const RESIGN_DESC_MAX = 200

/** 离职本人发起 ext (刀⑤ D29): 只带原因文字与备注 (备注网页端必填); employeeId/离职类型/
 *  原因类别由服务器权威写入 (本人闸, APR-1140/1141), 客户端不传也不可传他人 */
export function resignExtJson(input: { leaveReasonDesc: string, remark: string }): string {
  const remark = input.remark.trim()
  if (!remark) throw new Error('离职备注为必填')
  const desc = input.leaveReasonDesc.trim()
  if (desc.length > RESIGN_DESC_MAX) throw new Error(`离职原因不能超过 ${RESIGN_DESC_MAX} 字`)
  return JSON.stringify({ leaveReasonDesc: desc || undefined, remark })
}

/** 时间三段式发起字段 (公出/出差/加班共用; 与父弹窗 reactive 表单同形) */
interface AttendanceTimeFields {
  startDate: string
  endDate: string
  startTime: string
  endTime: string
  /** 旧单回填地点 (公出/出差组件已移除输入口, D2; 有值透传) */
  place: string
}

/**
 * 时间三段式 ext 拼装 (公出/出差/加班单源): 网页端开始/结束 (日期+时刻) 必填 (D1);
 * 加班限当天 (后端 APR-1108 同口径)。失败 throw 人话 (视图 submitWithToast 上屏),
 * 服务端过渡期放行无时刻单 (D38) —— 本闸只落网页端。
 */
export function attendanceExtJson(formType: number | null, input: AttendanceTimeFields): string {
  if (!input.startDate || !input.startTime || !input.endDate || !input.endTime) {
    throw new Error('请选择开始时间和结束时间（日期与时刻都必填）')
  }
  if (formType === OVERTIME_FORM_TYPE) {
    if (overtimeCrossDay(input.startDate, input.endDate)) throw new Error('加班限当天')
    return overtimeExtJson(input.startTime, input.endTime)
  }
  const ext: Record<string, unknown> = {}
  if (input.place.trim()) ext.place = input.place.trim()
  ext.startTime = input.startTime
  ext.endTime = input.endTime
  return JSON.stringify(ext)
}

/** 申请单 ext 新键 · 服务端算好的实际分钟数 (公出/出差/加班/请假; D39 键名单源) */
export const APPROVAL_EXT_DURATION_MINUTES = 'durationMinutes'
/** 申请单 ext 新键 · 按天请假日历天数 (切片2; 半天档 0.5 —— 详情「X 天」显示用) */
export const APPROVAL_EXT_DURATION_DAYS = 'durationDays'

/** ext 正数键 → 数值 (无 ext/无键/非正/非数 = null) */
function extPositiveNumberOf(ext: string | null | undefined, key: string): number | null {
  if (!ext) return null
  let parsed: unknown
  try {
    parsed = JSON.parse(ext)
  } catch {
    return null
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return null
  const raw = (parsed as Record<string, unknown>)[key]
  if (typeof raw !== 'number' || !Number.isFinite(raw) || raw <= 0) return null
  return raw
}

/** ext.durationMinutes → 分钟 (无 ext/无键/非正/非数 = null; 详情「—」判据) */
export function durationMinutesOf(ext: string | null | undefined): number | null {
  const raw = extPositiveNumberOf(ext, APPROVAL_EXT_DURATION_MINUTES)
  return raw === null ? null : Math.round(raw)
}

/** ext.durationDays → 日历天数 (按天请假; 无键/非正 = null → 详情兜旧文案) */
export function durationDaysOf(ext: string | null | undefined): number | null {
  return extPositiveNumberOf(ext, APPROVAL_EXT_DURATION_DAYS)
}

/** 服务端分钟数 → 「X.X 小时」/ 无该键「—」(0.1 小时显示口径与发起页试算同源 outingDurationText) */
export function durationMinutesText(ext: string | null | undefined): string {
  const minutes = durationMinutesOf(ext)
  return outingDurationText(minutes === null ? null : Math.round(minutes / 6) / 10)
}

/**
 * 请假详情时长 (切片2 D40 分档): 小时档读服务端 ext.durationMinutes 折「X.X 小时」;
 * 天档读 ext.durationDays 出「X 天」(日历天数单源); 旧单缺键/判据未加载兜既有
 * durationHours 文案 (不炸也不现算), 全缺「—」。hour 由调用方按 isHourLeaveType 判 (单源)。
 */
export function leaveDurationText(
  hour: boolean, ext: string | null | undefined, durationHours: number | null,
): string {
  if (hour) {
    const minutesText = durationMinutesText(ext)
    if (minutesText !== '—') return minutesText
    return durationHours === null ? '—' : durationHoursText(durationHours)
  }
  const days = durationDaysOf(ext)
  if (days !== null) return `${days} 天`
  return durationHours === null ? '—' : durationHoursText(durationHours)
}

/** 补卡月度用量 (GET /api/approval/patchcard/usage; limit 0 = 不限) */
export interface PatchCardUsage {
  used: number
  limit: number
}

/** 补卡发起页「本月已补 N/M 次」词面 (limit 0 = 不限 → 「本月已补 N 次」) */
export function patchCardUsageText(used: number, limit: number): string {
  return limit > 0 ? `本月已补 ${used}/${limit} 次` : `本月已补 ${used} 次`
}

/** 补卡达上限禁提交判据 (0 = 不限永不拦; 口径 = 审批中 + 已通过同计, 与 APR-1123 同源) */
export function patchCardLimitReached(used: number, limit: number): boolean {
  return limit > 0 && used >= limit
}

/** 发起页条件求值上下文 (2026-11-09 自选预览盲区刀): 每维一个取值器, null = 该维前端
 *  判不了 (走 conditional 兜底)。字段集刻意与 apply 请求值同域 —— 将来「流程预演单源化」
 *  把来源换成服务端预演接口时, 判定消费端 (needsChoice/maybe/segments) 零改动。 */
interface PreviewCondContext {
  leaveType: string
  amount: number | null
  spanDays: number | null
}

/** 自定义型金额控件开关 (缺行/缺 controls = 存量口径有金额; 表单形状挂类型不挂模板;
 *  发起页 customAmountOn 同源此式 —— 只管「整单金额输入框」出不出) */
export function customAmountOnFor(formType: number | null | undefined): boolean {
  return isCustomFormType(formType)
    && (APPROVAL_CUSTOM_TYPES[String(formType)]?.controls
      ?? [CUSTOM_CONTROL_AMOUNT]).includes(CUSTOM_CONTROL_AMOUNT)
}

/** 自定义型是否提供「金额」条件维 (2026-11-13 贯通): 整单金额控件 **或** 明细金额列
 *  (明细合计回填 form.amount, 运行时等价; 后端 presetOf 同判据)。发起页金额输入框仍只认
 *  customAmountOnFor (明细型的金额由合计回填, 不再出输入框)。 */
function customAmountDimOnFor(formType: number | null | undefined): boolean {
  if (!isCustomFormType(formType)) return false
  const row = APPROVAL_CUSTOM_TYPES[String(formType)]
  if (!row) return true // 缺行 = 存量口径有金额 (同 customAmountOnFor)
  return row.controls.includes(CUSTOM_CONTROL_AMOUNT) || rowLinesAmountOn(row)
}

/** 值控件灰字单源 (v5): 设计器提示优先; 缺提示按必填出「必填」, 选填出兜底词 (缺省「可留空」) */
export const ctrlPlaceholder = (hint: string, required: boolean, optional = '可留空'): string =>
  hint || (required ? '必填' : optional)

/** 内置型组件字段设置 (v5 样式单源): 名字/必填/提示读模板当前行; 缺行/缺键 = 空名 (回退现标签) / 非必填 / 空提示 */
export function componentFieldSetting(formType: number | null | undefined, key: string):
{ name: string, required: boolean, hint: string } {
  const row = formType == null ? undefined : APPROVAL_TEMPLATES[String(formType)]
  const meta = row?.meta[key]
  const field = row?.fields?.find((f) => f.key === key)
  return { name: meta?.name ?? '', required: meta?.required === true || field?.requiredLocked === true, hint: meta?.hint ?? '' }
}

/** 控件值 → 求值上下文 (假种: 内置走假期类型下拉, 自定义走 leaveType 控件;
 *  金额: 金额维提供 (金额控件或明细金额列) 才数值化, 空串 = null; 天数: 起止日期折跨度) */
export function previewCondContext(input: {
  formType: number
  leaveType: number | null
  amount: string
  startDate: string
  endDate: string
  ctrlValues: Record<string, string>
}): PreviewCondContext {
  return {
    leaveType: input.formType === LEAVE_FORM_TYPE
      ? String(input.leaveType || '')
      : String(input.ctrlValues['leaveType'] ?? ''),
    amount: customAmountDimOnFor(input.formType) && input.amount.trim() ? Number(input.amount) : null,
    spanDays: spanDaysOf(input.startDate, input.endDate),
  }
}

// ──── 展示派生辅助在 approvalLists (徽标/状态词/半日档/日期区间/时长/抄送行, 见文尾转发) ────

// ──── 子模块转发 (刀D1 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export { APPROVAL_API_ON } from './approvalShared'
export type {
  ApprovalRouteNodeInput, FlowBranchInput, FlowConditionInput, FlowNodeInput,
  ApprovalFlowDefRow, ApprovalFlowDefForm, SingleChoiceNodeRow,
} from './approvalFlowShape'
export {
  NODE_KINDS, NODE_KIND_TEXT, STEP_NODE_KINDS, NODE_MODES, NODE_MODE_OPTIONS, NODE_MODE_TEXT,
  NODE_APPROACHES, NODE_APPROACH_OPTIONS, SINGLE_SOURCE_KEYS, isSingleMode, sourceOptionsForMode,
  NODE_SOURCES, NODE_SOURCE_OPTIONS, NODE_CHAIN_LEVEL_OPTIONS, DEDUP_MODE_OPTIONS,
  EMPTY_NODE_MODE_OPTIONS, DURATION_OP_OPTIONS, durationOpText, DURATION_OP_BETWEEN,
  CONDITION_DIMS, CONDITION_DIM_OPTIONS, conditionDimText, dimIsSetValued,
  INITIATOR_KINDS, INITIATOR_KIND_OPTIONS,
  serializeFlowTree, parseFlowTree, saveApprovalFlowDef, serializeRouteNodes, parseRouteNodes,
  nodePlaceholderText, APPROVAL_FLOW_DEFS,
} from './approvalFlowShape'
export {
  FLOW_TREE_BRANCH_MAX, newBlankNode, newBranchSeedNodes, newBranchRow,
  newBranchNode, insertBranchWithTail, renumberBranches, removeBranchAndMaybeDissolve,
  newInitiatorNode, initiatorNodeText,
  nodeSummary, nodeSummaryWithSingle, conditionText, branchSummary,
} from './approvalFlowCanvas'
export type {
  ApprovalComponentOption, ApprovalComponentField, ApprovalCtrlMeta, ApprovalCtrlSnapshot,
  ApprovalCtrlChild, LinesRow,
} from './approvalComponents'
export {
  APPROVAL_COMPONENT_GROUPS, APPROVAL_COMPONENTS, componentOfKey,
  CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_TEXT, CUSTOM_CONTROL_TEXTAREA, CUSTOM_CONTROL_NUMBER,
  CUSTOM_CONTROL_DATE, CUSTOM_CONTROL_NOTE, CUSTOM_CONTROL_MEMBER, CUSTOM_CONTROL_DEPT,
  CUSTOM_CONTROL_LEAVE_TYPE,
  CUSTOM_CONTROL_DICT_PICK, CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_LINES,
  CUSTOM_CONTROL_PROJECT, CUSTOM_CONTROL_CO_ACCOUNT, CUSTOM_CONTROL_BASE, CUSTOM_CONTROL_ASSET,
  LINES_CHILD_POOL, LINES_CHILD_NAMES, REPEATABLE_LINES_CHILD, SINGLE_LINES_CHILD,
  REIM_FORM_TYPE, REIM_LINES_CHILDREN,
  APPROVAL_CTRL_POOL, ctrlTypeId, ctrlDefaultName, ctrlInstanceName, ctrlRepeatable,
  nextCtrlInstanceId, nextChildInstanceId, linesChildCandidates, ctrlTypeOf, ctrlValueMax,
  parseCtrlSnapshot, buildCustomCtrlsPayload,
  parseLinesRows, linesAmountOf, ctrlLinesSum, parseLinesSnapshot, parseLinesBlocks,
  entityValueJson, parseEntityValue,
} from './approvalComponents'
export type { ApprovalEntityOption } from './approvalCandidates'
export {
  APPROVAL_PROJECT_CANDIDATES, APPROVAL_CO_ACCOUNT_CANDIDATES, APPROVAL_BASE_CANDIDATES,
  loadApprovalProjectCandidates, loadApprovalCoAccountCandidates, loadApprovalBaseCandidates,
} from './approvalCandidates'
export type { ApprovalCustomTypeRow, ApprovalCustomTypeFormInput } from './approvalCustom'
export {
  CUSTOM_TYPE_BASE, isCustomFormType, APPROVAL_CUSTOM_TYPES, APPROVAL_TEMPLATES,
  loadCustomTypes, createCustomType, renameCustomType, toggleCustomType, deleteCustomType,
  sortCustomTypes, customCtrlRenderList,
  templatesOrdered, endRequiredOf,
} from './approvalCustom'
export {
  APPROVAL_STATES, STATUS_OPTIONS, ACTION_OPTIONS, APPROVAL_TODO, APPROVAL_MINE, APPROVAL_HANDLED,
  APPROVAL_USERS, APPROVAL_USERS_ERROR,
  loadTodoPage, loadMinePage, loadHandledPage, fetchApprovalDetail,
  queryApprovalTodoFacets, queryApprovalMineFacets, queryApprovalHandledFacets,
  loadApprovalUsers, ensureApprovalBoot,
  actionBadge, approvalActionLabel, approvalStatusLabel, approvalStatusText,
  statusBadge, slotText, dateRangeText, durationHoursText, isCcStep, outingDurationText,
} from './approvalLists'
export type { ApprovalFlowSegment, ApprovalFlowPreview } from './approvalPreview'
export { chainHintText, resolveFlowPreview } from './approvalPreview'
