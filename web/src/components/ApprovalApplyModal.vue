<script setup lang="ts">
// 发起审批弹窗 (11 型) — 照 coding-write-modal 钦定模板; 字段面照 ApprovalApplyRequest 实有键: formType / approverUserIds(string id 有序链 1~10 级, V145 起可空:
// 命中流程配置时链由配置物化 (解耦刀收窄: 无定义/停用/含申请人自选节点才出手选), 缺链拒因 APR-1072 后端原句) /
// reason / startDate / endDate (止日必填吃服务端 endRequired 下发字段: 请假/出差/加班/销假真) /
// ccUserIds 自选抄送 (至多 20 人) / ext 类型扩展 JSON 原文 (弹窗按类型拼好, 只在有内容时随请求带:
// 补卡 workDate/punchedAt 必填闸 APR-1082 以后端原句上屏, punchType 服务端按当日排班就近推导不收前端
// (刀5 表单改版: 补卡日期/班次/时间三字段, 班段候选吃当日排班);
// 出差/公出/加班: 时间三段式开始/结束 (日期+时刻) 必填 (网页端; D38 过渡期服务器不拦) + 只读时长; 地点已从公出/出差组件移除 (D2), 旧单 ext.place 仅回填透传不编辑; 调班 workDate/targetShiftId 必填闸 APR-1150; 销假 originFormId 纯文本透传; 离职员工/类型/原因 V162 回写消费)。
// 刀5 表单改版 (2026-11-15): 请假起止一行合并进 ApprovalLeaveFields (OaRangeField 首用); 领用型内置字段族退役, ext 全权 = 模板 lines 明细行 (asset+number) + 追加自定义控件 (与自定义型同链)。
// 发起人 = 当前会话, 后端自取, 表单不传; 日期语义/链上用户存在性拒因 (APR-1003~1005/1011) 全吃后端原句。
// 抄送/审批链手选候选吃 PERSON_ACCOUNTS 在册真人 (2026-11-07 人员入口统一刀, 值仍 sys_user id); 链路预览人名反查仍借 /api/approval/candidates 全启用账号池 (流程节点成员域, 保留口径), 读失败显旧名单+提示。
// 重提模式 (V162): 传入驳回单行即按旧单预填, formType 锁定, 提交走 /approval/form/resubmit (新单指回旧单)。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ApprovalAssetFields from '@/components/ApprovalAssetFields.vue'
import ApprovalCancelLeaveFields from '@/components/ApprovalCancelLeaveFields.vue'
import ApprovalPatchCardFields from '@/components/ApprovalPatchCardFields.vue'
import ApprovalShiftSwapFields from '@/components/ApprovalShiftSwapFields.vue'
import ApprovalOvertimeFields from '@/components/ApprovalOvertimeFields.vue'
import ApprovalTripOutingFields from '@/components/ApprovalTripOutingFields.vue'
import { appParam } from '@/data/appParams'
import { intersectAllowed } from '@/data/approvalFlowScope'
import AttachPicker from '@/components/AttachPicker.vue'
import ApprovalChainPickFields from '@/components/ApprovalChainPickFields.vue'
import ApprovalChainPreview from '@/components/ApprovalChainPreview.vue'
import ApprovalCtrlArea from '@/components/ApprovalCtrlArea.vue'
import ApprovalLeaveFields from '@/components/ApprovalLeaveFields.vue'
import ApprovalLeaveQualFields from '@/components/ApprovalLeaveQualFields.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import ApprovalBackfillFields from '@/components/ApprovalBackfillFields.vue'
import ApprovalResignFields from '@/components/ApprovalResignFields.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import type { AttachFile } from '@/biz/attach'
import { MAX_FILE_MB } from '@/utils/file'
import {
  APPROVAL_API_ON, APPROVAL_FLOW_DEFS, APPROVAL_TEMPLATES, APPROVAL_USERS,
  ASSET_ISSUE_FORM_TYPE, ASSET_LOAN_FORM_TYPE,
  ASSET_RETURN_FORM_TYPE, ASSET_REPAIR_FORM_TYPE, ASSET_SCRAP_FORM_TYPE,
  CC_MAX,
  CANCEL_LEAVE_FORM_TYPE,
  LEAVE_FORM_TYPE, OUTING_FORM_TYPE, OVERTIME_FORM_TYPE, PATCH_CARD_FORM_TYPE, RESIGN_FORM_TYPE,
  TRIP_FORM_TYPE,
  applyApproval, buildCustomCtrlsPayload, BUILTIN_CTRL_BLOCKED, chainHintText,
  customAmountOnFor, customCtrlRenderList, ctrlTypeId, CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_AMOUNT,
  CUSTOM_CONTROL_LINES,
  endRequiredOf, formTypeLabel, isCustomFormType, launchTypeOptions,
  loadApprovalFlowDefs, loadApprovalUsers, loadCustomTypes, parseCtrlSnapshot, parseFlowTree,
  parseLinesRows, parseLinesSnapshot, previewCondContext, resolveFlowPreview, resubmitApproval,
  ctrlLinesSum, attendanceExtJson, resignExtJson,
  backfillApproval, BACKFILL_IMPORT_BATCH,
  type ApprovalFlowPreview, type ApprovalRow,
} from '@/data/approval'
import { SHIFT_SWAP_FORM_TYPE, shiftSwapExtJson } from '@/data/approvalShiftSwap'
import { ensureAssetBoot } from '@/data/assets'
import {
  loadApprovalBaseCandidates, loadApprovalCoAccountCandidates, loadApprovalProjectCandidates,
} from '@/data/approvalCandidates'
import { PERSON_ARCHIVE, ensurePersonBoot, loadPersonCandidates } from '@/data/personSource'
import { fetchSelfOverview } from '@/data/selfAttendance'
import {
  ATT_LEAVE_TYPES, LEAVE_CODES, isHourLeaveType, leaveTypeRowOf, loadLeaveTypes,
} from '@/data/leave'
import { numOrNull } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'
const props = defineProps<{
  /** 非空 = 重提模式 (预填该驳回单, 类型锁定); 缺省/null = 新建模式 */
  resubmitRow?: ApprovalRow | null
  /** 非重提打开时的初始类型 (V168 资产页维修入口预选 43; 缺省不预选, 由用户选) */
  initialType?: number
  /** 非重提打开时预填的资产编号 (员工中心「我的资产」行级报修/归还入口; 缺省空串 = 不预填) */
  initialAssetCode?: string
  /** 管理员历史补录入口开关 (审批中心页按 admin 会话传; 缺省不出 — 企微导入试点 D4) */
  backfillEnabled?: boolean
}>()
const open = defineModel<boolean>('open', { default: false })
/** 管理员历史补录: 非重提形态且调用方放开才露出; 两项都留空 = 正常发起 */
const canBackfill = computed(() => !!props.backfillEnabled && !props.resubmitRow)
const backfill = reactive({ applicantUserId: '', applyTime: '' })
const emit = defineEmits<{ done: [] }>()
const busy = ref(false)
const form = reactive({
  formType: null as number | null,
  reason: '',
  startDate: '',
  endDate: '',
  // V117 请假扩展 (0 = 未选, 提交折 undefined); 仅 formType=9 请假露出。
  // 三个下拉 ❌ 清空落 null (与哨兵 0 区分: 0 = 「不归假种/全天起止」的显式选择)
  leaveType: 0 as number | null,
  startSlot: 0 as number | null,
  endSlot: 0 as number | null,
  // V145 类型扩展 (按型露出; 提交时拼 ext JSON, 空值键折掉交后端闸)
  place: '', startTime: '', endTime: '',
  originFormId: '',
  workDate: '', targetShiftId: '',
  // 刀5 补卡改版: 卡类型字段移除 (服务端就近推导), punchedAt = HH:mm 手选
  stageNo: 0 as number | null,
  punchedAt: '',
  // V168 资产五型扩展 (ext 载荷键 AssetConstants.FIELD_*; asset=台账编号一物一码)
  assetCode: '',
  assetUse: '',
  assetDueOn: '',
  assetFault: '',
  assetSentOn: '',
  assetVendor: '',
  assetFee: '',
  assetScrapReason: '',
  assetScrapOn: '',
  assetReturnNote: '',
  // 金额 (v5 并入控件区渲染): 值落单据顶层 amount 列; 字符串输入提交转数
  amount: '',
  // 配给刀③: 请假资格字段 (按假种显隐; 键照后端 ApprovalLeaveRuleTexts, 缺失交后端 APR 原句上屏)
  marriageDate: '',
  reMarried: false,
  maternityKind: 0 as number,
  babies: 0 as number,
  relativeType: 0 as number,
  deathDate: '',
  leaveHours: '',
})
/** 附件 (本刀: 全类型通用; 选择器件 AttachPicker, biz=approval 落盘) */
const attachList = ref<AttachFile[]>([])
/** 离职本人发起四栏 (刀⑤ D29): 部门只读自动带出 (当前账号员工档案), 离职日期走顶层 startDate,
 *  原因文字选填 ≤200 字, 备注必填; 员工/离职类型/原因类别不再由客户端选 (服务器定本人与主动型) */
const resignDeptName = ref('')
const resignDeptLoading = ref(false)
const resignReasonDesc = ref('')
const resignRemark = ref('')
/** 已选审批链 (sys_user id 字符串, 顺序即审批顺序; V145 起可空 = 交给流程配置) */
const chain = ref<string[]>([])
/** 自选抄送 (与流程抄送节点合并, 服务端并集) */
const ccList = ref<string[]>([])
/** id → 显示名 (链路预览解树反查候选全集) */
const nameOf = (id: string): string =>
  APPROVAL_USERS.find((u) => u.id === id)?.name ?? `用户 #${id}`
const isLeave = computed(() => form.formType === LEAVE_FORM_TYPE)
/** 按小时档假种 (判据单源 isHourLeaveType: 单位=小时 或 事假, 事假库值单位留「天」) */
const isHourUnitLeave = computed(() => isLeave.value && isHourLeaveType(form.leaveType, leaveTypeRowOf(form.leaveType)?.unit ?? null))
/** 年假余额超额 (ApprovalLeaveFields 预检上报; true 时禁提交, 行内红字在子组件) */
const balanceOver = ref(false)
/** 子组件上报禁提交: 补卡无排班/达上限, 公出/出差/加班时间缺失/加班跨天 (互斥) */
const patchBlocked = shallowRef(false)
const attendanceTimeOver = shallowRef(false)
const isPatchCard = computed(() => form.formType === PATCH_CARD_FORM_TYPE)
const isTripOrOuting = computed(() => form.formType === TRIP_FORM_TYPE || form.formType === OUTING_FORM_TYPE)
const isCancelLeave = computed(() => form.formType === CANCEL_LEAVE_FORM_TYPE)
const isResign = computed(() => form.formType === RESIGN_FORM_TYPE)
const isResubmit = computed(() => props.resubmitRow != null)
/** 资产五型 (V168: 40 领用 / 41 租借 / 42 归还 / 43 维修 / 44 报废, 通过经监听器落资产流转) */
const isAsset = computed(() =>
  form.formType === ASSET_ISSUE_FORM_TYPE || form.formType === ASSET_LOAN_FORM_TYPE
  || form.formType === ASSET_RETURN_FORM_TYPE || form.formType === ASSET_REPAIR_FORM_TYPE
  || form.formType === ASSET_SCRAP_FORM_TYPE)
/** 领用型 (刀5 表单改版): 内置字段族退役, 表单 = 模板 lines 明细行 (资产+数量) + 可追加自定义控件 */
const isAssetIssue = computed(() => form.formType === ASSET_ISSUE_FORM_TYPE)
const isAssetLoan = computed(() => form.formType === ASSET_LOAN_FORM_TYPE)
const isAssetRepair = computed(() => form.formType === ASSET_REPAIR_FORM_TYPE)
const isAssetScrap = computed(() => form.formType === ASSET_SCRAP_FORM_TYPE)
/** 自定义审批类型 (2000+): 通用表单 = 事由必填 + 附件 + 金额控件 + 动态控件（刀3 类型级开关） */
const isCustom = computed(() => isCustomFormType(form.formType))
/** 该自定义型是否启用金额控件 (缺行/缺 controls = 存量口径有金额; 单源 data 层 customAmountOnFor; v5 只管补键与提交载荷) */
const customAmountOn = computed(() => customAmountOnFor(form.formType))
/** 发起渲染清单源行: APPROVAL_TEMPLATES 全量超集 (19 预设行 + 2000+ 段), 全型同吃 */
const renderTypeRow = computed(() => APPROVAL_TEMPLATES[String(form.formType)] ?? null)
/** 发起渲染清单; 内置型剔控件库四件 + 组件字段键 (顶层列承载, leaveType 注入即在此拦) */
const customControls = computed(() => {
  const controls = customCtrlRenderList(renderTypeRow.value ?? undefined)
    .filter((k) => isCustomFormType(form.formType) || form.formType === ASSET_ISSUE_FORM_TYPE
      || ![...BUILTIN_CTRL_BLOCKED, ...(renderTypeRow.value?.fields ?? []).map((f) => f.key)].includes(ctrlTypeId(k)))
  // 金额只属自定义型: 内建/40 残留 amount 键不渲染 (40 金额服务端恒空, 渲染=白填)
  const list = isCustomFormType(form.formType) ? controls : controls.filter((k) => ctrlTypeId(k) !== CUSTOM_CONTROL_AMOUNT)
  // v5 金额并入控件区: 类型启金额但清单缺该键 (缓存未到/行缺) 补一键 = 存量口径兜底; 明细金额列型 customAmountOn 假不加
  if (customAmountOn.value && !list.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_AMOUNT)) list.push(CUSTOM_CONTROL_AMOUNT)
  return list
})
/** 控件区开 (自定义型/领用型恒开; 内置型模板配了控件才开; 原 v-if 三合一收口) */
const ctrlAreaOn = computed(() => isCustom.value || isAssetIssue.value || customControls.value.length > 0)
/** 控件区位置 (控件排序刀): 模板 controlsFirst = 通用控件区在业务字段组之前; 缺省/存量 = 字段组在上 */
const controlsFirst = computed(() => renderTypeRow.value?.controlsFirst === true)
/** 段 B 附件控件驱动: 模板配了 attach 控件才出附件区 (2026-11-16 起内置型同规, 无组件默认必带) */
const attachCtrlOn = computed(() => customControls.value.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_ATTACH))
/** attach 控件设置 (名字/必传/数量上限全按模板配置; 无 = null, 内置型也 null) */
const attachCtrlMeta = computed(() => {
  const key = customControls.value.find((k) => ctrlTypeId(k) === CUSTOM_CONTROL_ATTACH)
  return key ? customMeta.value[key] : undefined
})
const attachMaxFiles = computed(() => attachCtrlMeta.value?.maxFiles ?? appParam('approval.attachMaxFiles'))
const attachLabel = computed(() => `${attachCtrlMeta.value?.name || '附件'}（${attachCtrlMeta.value?.required ? '必传' : '可空'}，至多 ${attachMaxFiles.value} 个，单个不超过 ${MAX_FILE_MB}MB）`)
/** 类型含明细控件 → 抽屉加宽一档 (560 → 880; 明细行横排控件在 560 里挤不下) */
const hasLines = computed(() => customControls.value.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_LINES))
const customMeta = computed(() => renderTypeRow.value?.meta ?? {})
/** 动态控件填写值 (键 = 控件键; 切型/打开清空, 重提预填回灌); 金额键走单据顶层 amount, 不落这里 */
const ctrlValues = reactive<Record<string, string>>({})
/** 控件区渲染值 (v5 金额并入控件区): 清单含金额键时并入单据顶层 amount (渲染/载荷同吃) */
const ctrlValuesForArea = computed<Record<string, string>>(() => (
  customControls.value.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_AMOUNT)
    ? { ...ctrlValues, [CUSTOM_CONTROL_AMOUNT]: form.amount }
    : ctrlValues))
function onCtrlChange(key: string, value: string): void {
  // v5 金额控件并入控件区: 金额值落单据顶层 amount 列 (不进 ctrlValues / ext.ctrls)
  if (ctrlTypeId(key) === CUSTOM_CONTROL_AMOUNT) {
    form.amount = value
    return
  }
  ctrlValues[key] = value
  // 段 B: 明细金额列合计回填金额栏 (预览镜像与提交载荷一致; 服务端权威重算落列)
  if (ctrlTypeId(key) === CUSTOM_CONTROL_LINES) form.amount = ctrlLinesSum(value)
}
/** 清动态控件值 (切型/重开; 保留键位形状无意义, 全清) */
function resetCtrlValues(): void {
  Object.keys(ctrlValues).forEach((k) => delete ctrlValues[k])
}
/** OaSelect 回传 string → number 模型桥接; 清空回空串 = 未选 (折 null, 不落 0 ——
 *  0 不在码值域里, 裸显示且提交必被 APR-1002 拒) */
function onFormType(v: string): void {
  form.formType = numOrNull(v)
  resetSinglePicks()
}
/** 离职部门只读带出: 当前账号 → 员工档案 → 部门名 (失败留空不挡提交, 部门仅展示) */
const resignDeptReq = reqSeq()
async function loadResignDept(): Promise<void> {
  const seq = resignDeptReq.next()
  resignDeptLoading.value = true
  try {
    await ensurePersonBoot()
    const self = await fetchSelfOverview()
    if (!resignDeptReq.isLatest(seq)) return
    const row = PERSON_ARCHIVE.find((r) => r.employeeId === self.employeeId)
    resignDeptName.value = row?.departmentName ?? ''
  } catch {
    if (resignDeptReq.isLatest(seq)) resignDeptName.value = ''
  } finally {
    if (resignDeptReq.isLatest(seq)) resignDeptLoading.value = false
  }
}
/** 选中类型的流程定义行 (缺键=还没拉到 / null=未建 → 都出手选链兜底) */
const flowDefRow = computed(() =>
  form.formType === null ? null : APPROVAL_FLOW_DEFS[String(form.formType)] ?? null)
/** 链路预览 (审批解耦刀: 定义启用才解; 求值上下文每维一个取值器吃当前填写值,
 *  切型/改值实时跟; 摸糊态兜底见 data 层 maybe 两字段) */
const flowPreview = computed<ApprovalFlowPreview | null>(() => {
  const def = flowDefRow.value
  if (!def || !def.enabled) return null
  return resolveFlowPreview(parseFlowTree(def.tree), previewCondContext({
    formType: form.formType ?? 0,
    leaveType: form.leaveType,
    amount: String(form.amount),
    startDate: form.startDate,
    endDate: form.endDate,
    ctrlValues,
  }), nameOf)
})
/** 手选链收窄: 无定义/含「申请人自选」节点 = 出手选, 摸糊态保守出 (2026-11-09 刀); allowAppend 节点同出入口但追加纯选填 (2026-11-16 刀) */
const manualChain = computed(() => !flowPreview.value || flowPreview.value.needsChoice
  || flowPreview.value.maybeChoice || !!flowPreview.value.needsAppend || !!flowPreview.value.maybeAppend)
/** 抄送选择器严格跟随模板 (2026-11-05 刀; 摸糊 maybeCcChoice 2026-11-09 刀; allowAppend 同口径出
 *  追加选填 2026-11-16 刀); 重提预填了自选抄送仍放行编辑。手选区提示词单源 data 层 */
const showCcPicker = computed(() => !!flowPreview.value?.needsCcChoice || !!flowPreview.value?.maybeCcChoice
  || !!flowPreview.value?.needsAppend || !!flowPreview.value?.maybeAppend || ccList.value.length > 0)
const chainNote = computed(() => chainHintText(flowPreview.value, !chain.value.length))
// 单人节点选定 (下标 = flowdef singleNodes 序; 渲染在 ApprovalChainPickFields, 提交体在此拼)
const singlePicks = reactive<Record<number, string>>({})
const singleNodes = computed(() => flowDefRow.value?.singleNodes ?? [])
function resetSinglePicks(): void {
  for (const key of Object.keys(singlePicks)) delete singlePicks[Number(key)]
}
const assetLoadFailed = ref(false)
const { isDirty } = useFormDirty(() => ({ form, backfill, attachList: attachList.value, resignReasonDesc: resignReasonDesc.value, resignRemark: resignRemark.value, chain: chain.value, ccList: ccList.value, singlePicks, ctrlValues }), open)
/**
 * 可发起类型 (单源 = 服务端 customtype 行 launchable; 自建型看 enabled, 预设型看 apply_hidden,
 * 前端零码表零排除表)。重提模式类型锁定旧单 (下拉禁用), 清单同源不过滤。
 */
const applyableTypes = computed(() => launchTypeOptions())
/** 审批类型下拉换装 OaSelect (值域 string): 内置在前、自定义在后, 只显示流程名 (无「内置 · / 自定义 ·」前缀),
 *  码面 number 桥接 (onFormType)。重提旧单类型已停发/隐藏 (不在发起清单) 时补一行行名 ——
 *  锁定态回显不能落裸码 */
const formTypeSelectOpts = computed(() => {
  const opts = [
    ...applyableTypes.value.filter((t) => !t.custom).map((t) => ({ v: String(t.code), t: t.label })),
    ...applyableTypes.value.filter((t) => t.custom).map((t) => ({ v: String(t.code), t: t.label })),
  ]
  const cur = form.formType
  if (cur !== null && !opts.some((o) => o.v === String(cur))) {
    opts.push({ v: String(cur), t: formTypeLabel(cur) || `类型 ${cur}` })
  }
  return opts
})
/** 未选 (null) 保持未选 —— 发起什么类型是用户的决定, 不预选; 已选值若被停发/停用拦下
 *  折回未选, 也不悄悄换成别的型 (拉缓存前后各校正一次)。缓存全空 = 还没拉到 (入口预选型
 *  如资产页 initialType 不能被清), 拉到后再校正; v4 D10: 模块入口显式预选的退役型照旧放行
 *  (退役只藏发起清单, 资产/人事/薪酬/考勤模块内入口不受影响) */
function ensureTypeAllowed(): void {
  if (props.resubmitRow || form.formType === null) return
  if (!Object.keys(APPROVAL_TEMPLATES).length) return
  if (form.formType === props.initialType) return
  if (!applyableTypes.value.some((t) => t.code === form.formType)) form.formType = null
}
const endRequired = computed(() => endRequiredOf(form.formType))
/** 自定义型 (2000+) 全去预设: 起止日期/申请事由不出, 单上要什么由类型模板的控件决定
 *  (2026-11-12 拍板: 内置型才是「自带字段」的特例, 终局全自定义); 内置型照旧 */
const customNoPreset = computed(() => isCustom.value)
/** 重提预填 (旧单行 → 表单; ext JSON 反解各类型字段, 脏值折空) */
function prefillFrom(row: ApprovalRow): void {
  let ext: Record<string, unknown> = {}
  try {
    ext = row.ext ? (JSON.parse(row.ext) as Record<string, unknown>) : {}
  } catch {
    ext = {}
  }
  const s = (k: string): string => (ext[k] === null || ext[k] === undefined ? '' : String(ext[k]))
  Object.assign(form, {
    formType: row.formType,
    reason: row.reason,
    startDate: row.startDate,
    endDate: row.endDate || '',
    leaveType: row.leaveType ?? 0,
    startSlot: row.startSlot ?? 0,
    endSlot: row.endSlot ?? 0,
    place: s('place'), startTime: s('startTime'), endTime: s('endTime'),
    originFormId: s('originFormId'),
    workDate: s('workDate'), targetShiftId: s('targetShiftId'),
    stageNo: Number(s('stageNo')) || 0,
    punchedAt: s('punchedAt').length >= 16 ? s('punchedAt').slice(11, 16) : '',
    assetCode: s('asset'),
    assetUse: s('use'),
    assetDueOn: s('dueOn'),
    assetFault: s('fault'),
    assetSentOn: s('sentOn'),
    assetVendor: s('vendor'),
    assetFee: s('fee'),
    assetScrapReason: s('reason'),
    assetScrapOn: s('scrapOn'),
    assetReturnNote: s('note'),
  })
  resignReasonDesc.value = s('leaveReasonDesc')
  resignRemark.value = s('remark')
  ccList.value = [...row.ccUserIds]
  form.amount = row.amount !== null ? String(row.amount) : ''
  attachList.value = [...row.attachments]
  // 动态控件回灌 (刀3: 吃服务端快照, 改控件名不影响重提预填; 段 B: lines 行数据回灌)
  resetCtrlValues()
  for (const row2 of parseCtrlSnapshot(row.ext)) {
    ctrlValues[row2.k] = row2.v
  }
  Object.assign(ctrlValues, parseLinesSnapshot(row.ext))
  // 领用旧形状兼容 (刀5 前驳回单重提): 旧 ext.asset 单键折一行明细预填 (数量回默认 1)
  if (row.formType === ASSET_ISSUE_FORM_TYPE && !ctrlValues.lines && s('asset')) {
    ctrlValues.lines = JSON.stringify([{ asset: s('asset') }])
  }
}
watch(open, (v) => {
  if (!v) return
  resetSinglePicks()
  backfill.applicantUserId = ''
  backfill.applyTime = ''
  if (props.resubmitRow) {
    chain.value = []
    prefillFrom(props.resubmitRow)
  } else {
    Object.assign(form, {
      formType: props.initialType ?? null, reason: '', startDate: '', endDate: '', leaveType: 0, startSlot: 0, endSlot: 0,
      marriageDate: '', reMarried: false, maternityKind: 0, babies: 0, relativeType: 0, deathDate: '', leaveHours: '',
      place: '', startTime: '', endTime: '', originFormId: '', workDate: '', targetShiftId: '', stageNo: 0, punchedAt: '',
      assetCode: '', assetUse: '', assetDueOn: '', assetFault: '', assetSentOn: '',
      assetVendor: '', assetFee: '', assetScrapReason: '', assetScrapOn: '', assetReturnNote: '',
      amount: '',
    })
    // 预填资产编号 (员工中心行级入口): 台账里没这台时下拉按「值无选项」原样显示编号本体
    // (OaSelect 的 labelTextOf 回退 v), 不阻塞提交 —— 编号一物一码, 服务端按它落账。
    form.assetCode = props.initialAssetCode ?? ''
    resignReasonDesc.value = ''
    resignRemark.value = ''
    chain.value = []
    ccList.value = []
    attachList.value = []
    resetCtrlValues()
  }
  // 候选每次打开都重拉 (数据链路定律②: 账号/员工台账弹窗打开即拉, 失败旧名单留原地兜底)。
  // 两池分工 (2026-11-07 人员入口统一刀): loadApprovalUsers 全启用账号池只喂 nameOf 的链路
  // 预览反查 (流程节点成员域, 保留口径); 抄送/手选链候选已收窄进 ApprovalUserPickList
  // (吃 PERSON_ACCOUNTS 在册真人), 由 loadPersonCandidates 供水。
  void loadApprovalUsers().catch(() => {})
  void loadPersonCandidates().catch(() => {})
  // 段 B 实体候选窄端点台账 (打开即拉, 失败旧名单留原地兜底)
  void Promise.all([loadApprovalProjectCandidates(), loadApprovalCoAccountCandidates(),
    loadApprovalBaseCandidates()]).catch(() => {})
  // 假种字典缺位时补拉 (静默, 失败落兜底码表)
  if (!ATT_LEAVE_TYPES.length) void loadLeaveTypes().catch(() => {})
  // 发起清单 (单源 = customtype 行): 打开即拉, 拉完再校正一次默认类型 (同步段先按旧缓存校正)。
  // 自定义类型台账先拉 (定律②: 双缓存只被审批中心 boot 与设计页灌装, 本弹窗自拉三个入口才
  // 都能见到自定义型; flowDefs 码表吃同缓存, 串行保证自定义型定义同轮到位。失败旧缓存留原地)
  ensureTypeAllowed()
  void loadCustomTypes().then(() => loadApprovalFlowDefs()).then(() => ensureTypeAllowed())
  // 资产候选换水 (资产五型下拉; 失败不打断 — 折手填编号兜底)
  assetLoadFailed.value = false
  void ensureAssetBoot().catch(() => {
    assetLoadFailed.value = true
  })
})

// 补卡/调班日期即单据起始日 (后端 startDate 恒必填, 一处填写两处落账)
watch(() => form.workDate, (v) => {
  if ((isPatchCard.value || form.formType === SHIFT_SWAP_FORM_TYPE) && v) form.startDate = v
})
// 资产五型内切型清非通用残留 (ext 只带本型键, 详情渲染不露杂键); 动态控件值随型清空
watch(() => form.formType, (v) => {
  resetCtrlValues()
  // 离职型: 部门只读自动带出 (刀⑤ D29; 失败留空不挡提交)
  if (v === RESIGN_FORM_TYPE) void loadResignDept()
  // 切型清已传附件 (2026-11-12): 不清的话上一型传过的附件会带到新类型上, 看着像「默认自带附件」。
  // 重提形态不清 —— 预填的旧单附件正是要带回来的 (watch 是异步的, 清掉就把它冲了)
  if (!props.resubmitRow) attachList.value = []
  // 切型清时刻残留 (2026-11-19): OUTING/OVERTIME/事假共用 startTime/endTime, 重提跳过防冲预填
  if (!props.resubmitRow) Object.assign(form, { place: '', startTime: '', endTime: '', targetShiftId: '' })
  if (!isAsset.value) return
  form.assetUse = ''
  form.assetDueOn = ''
  form.assetFault = ''
  form.assetSentOn = ''
  form.assetVendor = ''
  form.assetFee = ''
  form.assetScrapReason = ''
  form.assetScrapOn = ''
  form.assetReturnNote = ''
})

/** 请假 ext (配给刀③): 资格字段按假种拼 — 婚假登记日期+再婚 / 产假子类型+多胞胎 / 丧假亲属+去世日期 /
 *  事假单日小时假; 键照后端 ApprovalLeaveRuleTexts, 必填缺失不预检交后端 APR-1109~1122 原句上屏 */
function buildLeaveExt(): string {
  const payload: Record<string, unknown> = {}
  if (form.leaveType === LEAVE_CODES.marriage) {
    payload.marriageDate = form.marriageDate || undefined
    payload.reMarried = form.reMarried || undefined
  }
  if (form.leaveType === LEAVE_CODES.maternity) {
    payload.maternityKind = form.maternityKind || undefined
    payload.babies = form.babies || undefined
  }
  if (form.leaveType === LEAVE_CODES.bereavement) {
    payload.relativeType = form.relativeType || undefined
    payload.deathDate = form.deathDate || undefined
  }
  if (isHourUnitLeave.value) {
    // 小时档假种 (切片2 按单位判定): 时长由子组件照两端时刻完整直减写回 form.leaveHours; 缺失/≤0 兜底拦 (后端读 ext.hours 并与自算比对 APR-1139)
    const hours = Number(form.leaveHours)
    if (!Number.isFinite(hours) || hours <= 0) throw new Error('请先选择开始/结束时刻：请假时长由时间自动计算，结束须晚于开始')
    Object.assign(payload, { hours, startTime: form.startTime || undefined, endTime: form.endTime || undefined })
  }
  return JSON.stringify(payload)
}
/** 按类型拼 ext JSON 原文 (空对象折空串 = 请求不带; 必填缺失不预检, 交后端 APR-1082 原句带字段名上屏) */
function buildExt(): string {
  // 自定义型 (刀3): ext 全权 = 通用控件载荷 (必填/长度/格式前置闸与后端 APR-1099 同口径; v5 金额必填同闸, 值走顶层 amount)
  if (isCustom.value) {
    return buildCustomCtrlsPayload(customControls.value, customMeta.value, ctrlValuesForArea.value)
  }
  if (isResign.value) {
    return resignExtJson({ leaveReasonDesc: resignReasonDesc.value, remark: resignRemark.value })
  }
  if (isAsset.value) {
    if (isAssetIssue.value) {
      // 刀5 领用明细行: ext 全权 = 模板控件载荷 (lines 明细 + 追加自定义件, 与自定义型同链);
      // 行资产未选交 collectLinesRows 必填闸, 逐行数量 ≥1 在此前置拦 (行键 = number 子件)
      const rows = parseLinesRows(ctrlValues.lines) ?? []
      for (let i = 0; i < rows.length; i++) {
        const qty = Number(rows[i]?.number)
        if (!Number.isFinite(qty) || qty < 1) {
          throw new Error(`领用明细第 ${i + 1} 行的数量须不小于 1`)
        }
      }
      return buildCustomCtrlsPayload(customControls.value, customMeta.value, ctrlValuesForArea.value)
    }
    if (!form.assetCode.trim()) throw new Error('请选择资产')
    if (isAssetLoan.value && !form.assetDueOn) throw new Error('请填写预计归还日期')
    if (isAssetRepair.value) {
      if (!form.assetFault.trim()) throw new Error('请填写故障描述')
      if (!form.assetSentOn) throw new Error('请填写送修日期')
    }
    if (isAssetScrap.value) {
      if (!form.assetScrapReason.trim()) throw new Error('请填写报废原因')
      if (!form.assetScrapOn) throw new Error('请填写报废日期')
    }
    return JSON.stringify({
      asset: form.assetCode.trim(),
      use: form.assetUse.trim() || undefined,
      dueOn: form.assetDueOn || undefined,
      fault: form.assetFault.trim() || undefined,
      sentOn: form.assetSentOn || undefined,
      vendor: form.assetVendor.trim() || undefined,
      fee: form.assetFee.trim() || undefined,
      reason: form.assetScrapReason.trim() || undefined,
      scrapOn: form.assetScrapOn || undefined,
      note: form.assetReturnNote.trim() || undefined,
    })
  }
  if (isLeave.value) {
    return buildLeaveExt()
  }
  if (isPatchCard.value) {
    // 时间必填 (后端 APR-1082 同口径); 班次不再由用户选 (恒单段且 stageNo 不参与后端校验,
    // 空值折 1 落列) —— 组件按日期自动置 1; 删掉的原「请选择补卡班次」硬闸正是固定制组死锁口
    if (!form.punchedAt) throw new Error('请选择补卡时间')
    return JSON.stringify({
      workDate: form.workDate || undefined,
      stageNo: form.stageNo || undefined,
      punchedAt: form.workDate && form.punchedAt
        ? `${form.workDate} ${form.punchedAt}:00`
        : undefined,
    })
  }
  if (isTripOrOuting.value || form.formType === OVERTIME_FORM_TYPE) {
    return attendanceExtJson(form.formType, form)
  }
  if (form.formType === SHIFT_SWAP_FORM_TYPE) return shiftSwapExtJson(form.workDate, form.targetShiftId)
  if (isCancelLeave.value && form.originFormId.trim()) {
    return JSON.stringify({ originFormId: form.originFormId.trim() })
  }
  return ''
}
/** 内置型: 模板配了通用控件时快照并入 ext, 内置顶层键不被覆盖 */
function withCtrls(ext: string): string {
  const ctrls = buildCustomCtrlsPayload(customControls.value, customMeta.value, ctrlValuesForArea.value)
  return ctrls ? JSON.stringify({ ...JSON.parse(ext || '{}'), ...JSON.parse(ctrls) }) : ext
}
async function submit(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const row = props.resubmitRow
  const backfillOn = canBackfill.value && !!backfill.applicantUserId
  // payload 组装 (含 buildExt 的必填 throw) 必须落在 act 闭包内由门面兜住:
  // 门外抛 = unhandled rejection, busy 永久 true 弹窗锁死 (照 PersonnelEmployeeModal.save 先例)
  const act = async (): Promise<void> => {
    if (backfillOn && !backfill.applyTime) throw new Error('补录须填写原发起时间')
    // 自选链/自选抄送前端硬拦 (2026-11-05 刀): 词面与后端 APR-1072 单源同义;
    // allowAppend 追加是选填, 不入硬拦 (2026-11-16 刀)
    if ((!flowPreview.value || flowPreview.value.needsChoice || flowPreview.value.maybeChoice)
      && !chain.value.length) {
      throw new Error('该审批流程要求申请人自选审批人，请先在下方选人入链')
    }
    if (flowPreview.value?.needsCcChoice && !ccList.value.length) {
      throw new Error('该审批流程要求申请人自选抄送人，请先添加抄送人')
    }
    // 必传附件前置拦 (后端 ATTACH_INVALID 同句, 但等提交完再报红条让人白填一遍)
    if (attachCtrlMeta.value?.required && !attachList.value.length) {
      throw new Error(`请上传「${attachCtrlMeta.value.name || '附件'}」`)
    }
    // 单人节点必选前置拦 (刀①: 每个待选节点须选一人; 范围外/未选后端 APR-1138 兜底)
    if (singleNodes.value.some((_, i) => !singlePicks[i])) {
      throw new Error('该审批流程有「单人」审批节点，请先为每个单人节点选定一名审批人')
    }
    const payload = {
      formType: form.formType,
      approverIds: [...chain.value],
      singleUserIds: singleNodes.value.map((_, i) => singlePicks[i] ?? '').filter(Boolean),
      reason: form.reason,
      startDate: form.startDate,
      endDate: form.endDate,
      leaveType: form.leaveType,
      startSlot: form.startSlot,
      endSlot: form.endSlot,
      ccUserIds: [...ccList.value],
      ext: isCustom.value || isAssetIssue.value ? buildExt() : withCtrls(buildExt()),
      // 金额仅自定义型通用表单带 (选填; 其他型恒空串折 undefined)。
      // String 包: type=number 的 v-model 恒回 number (Vue 内建 castNumber), 手填即非串——
      // trim 直接炸 (刀4 费用模板无 lines 首踩, 走查暴露的 main 既有 bug)
      amount: customAmountOn.value && String(form.amount).trim() ? Number(form.amount) : undefined,
      attachments: [...attachList.value],
    }
    return row ? resubmitApproval(row.id, payload)
      : backfillOn
        ? backfillApproval(payload, {
          applicantUserId: backfill.applicantUserId,
          applyTime: backfill.applyTime,
          importBatch: BACKFILL_IMPORT_BATCH,
        })
        : applyApproval(payload)
  }
  const okMsg = row ? '已重新提交，等待审批'
    : backfillOn ? '历史审批单已补录，等待审批' : '审批单已提交，等待审批'
  if (await submitWithToast(act, okMsg)) {
    emit('done')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    :size="hasLines ? 'md' : 'sm'"
    :title="isResubmit ? '重新提交审批' : '发起审批'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      <template v-if="!isResubmit">
        任一级驳回即终局。
      </template>
    </template>
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">审批类型<span class="text-down">*</span></label>
        <!-- 换装 OaSelect: optgroup 摊平为词面前缀; formType 无可发起型折 null 时显占位 (原 select 同显空白) -->
        <OaSelect
          :model-value="String(form.formType ?? '')"
          class="w-full"
          size="md"
          :disabled="isResubmit"
          :options="formTypeSelectOpts"
          @update:model-value="onFormType"
        />
      </div>

      <!-- 管理员历史补录 (企微导入试点 D4): 两项都填 = 按原申请人/原时间补录, 留空 = 正常发起 -->
      <ApprovalBackfillFields
        v-if="canBackfill"
        v-model:applicant="backfill.applicantUserId"
        v-model:apply-time="backfill.applyTime"
      />

      <!-- 链路预览 (解耦刀: 模板配齐时回显「谁审批 → 抄给谁」, 配了就看得见) -->
      <ApprovalChainPreview
        v-if="flowPreview"
        :preview="flowPreview"
      />

      <!-- 控件区位置随模板 controlsFirst (控件排序刀): true = 通用控件区在业务字段组之前 -->
      <ApprovalCtrlArea
        v-if="ctrlAreaOn && controlsFirst"
        :controls="customControls"
        :meta="customMeta"
        :values="ctrlValuesForArea"
        @change="onCtrlChange"
      />

      <!-- 离职本人发起四栏 (刀⑤ D29; 巨文件闸拆 ApprovalResignFields): 部门只读带出 +
           离职日期必填 + 离职原因选填(≤200) + 离职备注必填; 员工/类型/原因类别服务器定本人与主动型 -->
      <ApprovalResignFields
        v-if="isResign"
        v-model:start-date="form.startDate"
        v-model:reason-desc="resignReasonDesc"
        v-model:remark="resignRemark"
        :dept-name="resignDeptName"
        :dept-loading="resignDeptLoading"
      />

      <!-- 补卡: 日期/班次/时间三字段 (开始日期随补卡日期带出; 刀5 表单改版) -->
      <ApprovalPatchCardFields
        v-if="isPatchCard"
        :form="form"
        @update:over="patchBlocked = $event"
      />
      <ApprovalShiftSwapFields
        v-else-if="form.formType === SHIFT_SWAP_FORM_TYPE"
        :form="form"
      />
      <!-- 其余型: 起止日期 (止日必填二分照类型字典; 自定义/请假/时间三段式三型/离职不出 —— 起止收进各自子组件或单栏) -->
      <template v-else-if="!customNoPreset && !isLeave && !isTripOrOuting && form.formType !== OVERTIME_FORM_TYPE && !isResign">
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">开始日期<span class="text-down">*</span></label>
            <OaDateField
              v-model="form.startDate"
              class="h-9 w-full text-[13px]"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">结束日期<span
              v-if="endRequired"
              class="text-down"
            >*</span></label>
            <OaDateField
              v-model="form.endDate"
              class="h-9 w-full text-[13px]"
            />
          </div>
        </div>
      </template>

      <!-- 资产四型 (V168): 资产选择 + 各型业务字段 (通过后监听器自动落资产流转; 刀D4 字段族抽 ApprovalAssetFields; 领用型不出 — 明细走动态控件区 lines) -->
      <ApprovalAssetFields
        v-if="isAsset && !isAssetIssue"
        :form="form"
        :load-failed="assetLoadFailed"
      />

      <template v-if="isLeave">
        <!-- 假期类型区 (小时制刀拆 ApprovalLeaveFields: 起止 range 一行 + 事假隐藏半天档改日期+时:分自动算时长, 年假/调休带余额提示) -->
        <ApprovalLeaveFields
          v-model:leave-type="form.leaveType"
          v-model:start-slot="form.startSlot"
          v-model:end-slot="form.endSlot"
          v-model:leave-hours="form.leaveHours"
          v-model:start-date="form.startDate"
          v-model:end-date="form.endDate"
          v-model:start-time="form.startTime"
          v-model:end-time="form.endTime"
          @update:over="balanceOver = $event"
        />
        <!-- 配给刀③: 假种资格字段 (按假种显隐; 刀D4 巨文件闸拆 ApprovalLeaveQualFields) -->
        <ApprovalLeaveQualFields
          v-model:marriage-date="form.marriageDate"
          v-model:re-married="form.reMarried"
          v-model:maternity-kind="form.maternityKind"
          v-model:babies="form.babies"
          v-model:relative-type="form.relativeType"
          v-model:death-date="form.deathDate"
          :leave-type="form.leaveType ?? 0"
        />
      </template>

      <!-- 出差/公出: 开始时间/结束时间 (日期+时刻, 必填) + 只读外出时长 (巨文件闸拆 ApprovalTripOutingFields) -->
      <ApprovalTripOutingFields
        v-if="isTripOrOuting"
        :form="form"
        @update:over="attendanceTimeOver = $event"
      />
      <!-- 加班: 开始时间/结束时间 (日期+时刻, 必填) + 只读加班时长 + 跨天「加班限当天」拦提交 -->
      <ApprovalOvertimeFields
        v-if="form.formType === OVERTIME_FORM_TYPE"
        :form="form"
        @update:over="attendanceTimeOver = $event"
      />
      <!-- 销假: 原单号 (v5 拆件 ApprovalCancelLeaveFields: 名字/必填/提示随模板) -->
      <ApprovalCancelLeaveFields
        v-if="isCancelLeave"
        v-model="form.originFormId"
      />

      <!-- 控件区 (刀3: 按启用清单渲染, hint=placeholder 必填出星, 说明文字灰底); 位置随 controlsFirst;
           v5: 自定义型金额控件并入此区 (值仍落单据顶层 amount 列) -->
      <ApprovalCtrlArea
        v-if="ctrlAreaOn && !controlsFirst"
        :controls="customControls"
        :meta="customMeta"
        :values="ctrlValuesForArea"
        @change="onCtrlChange"
      />

      <!-- 申请事由 (2026-11-12: 自定义型不出, 需要就在模板里加「多行输入」控件) -->
      <div v-if="!customNoPreset">
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">申请事由<span class="text-down">*</span></label>
        <OaTextarea
          v-model="form.reason"
          maxlength="500"
          placeholder="例如：probe 冒烟请假两天"
        />
      </div>

      <!-- 附件 (段 B 控件驱动 2026-11-16: 一律模板配了 attach 控件才出; 内置型不再恒出, 无组件默认必带) -->
      <AttachPicker
        v-if="attachCtrlOn"
        v-model="attachList"
        :api-on="APPROVAL_API_ON"
        biz="approval"
        :limit="attachMaxFiles"
        :label="attachLabel"
      />

      <!-- 选人区块 (刀① 抽出 ApprovalChainPickFields): 单人节点选人 + 自选抄送 + 手选审批链 -->
      <ApprovalChainPickFields
        v-model:chain="chain"
        v-model:cc="ccList"
        v-model:picks="singlePicks"
        :single-nodes="singleNodes"
        :show-cc="showCcPicker"
        :manual-chain="manualChain"
        :chain-note="chainNote"
        :cc-max="CC_MAX"
        :chain-max="appParam('approval.chainMaxSize')"
        :cc-allowed="flowDefRow?.ccUserIds ?? null"
        :approver-allowed="intersectAllowed(flowDefRow?.approverUserIds ?? null, flowDefRow?.choiceUserIds ?? null)"
      />
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy || balanceOver || patchBlocked || attendanceTimeOver"
          :title="balanceOver ? '当前请假信息不能提交，原因见表单提示'
            : patchBlocked || attendanceTimeOver ? '表单信息不完整，不能提交，原因见表单提示' : ''"
          @click="submit"
        >
          <Send class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '提交审批单' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
