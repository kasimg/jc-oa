<script setup lang="ts">
// 审批详情抽屉 — 单据信息 + 审批链轨迹 (seq 升序, 含未处理节点) + 按视角的动作区
// 动作可见性由「打开来源页签」决定 (待我审批 = canReview / 我发起且审批中 = canUndo),
// 后端仍是最终闸: 越权 APR-1030、非发起人 APR-1040、已审后撤销 APR-1041、
// 终局后动作 APR-1032、驳回缺意见 APR-1050、非相关人 APR-1060 —— 拒因原句经
// data 层折 Error、视图 submitWithToast 上屏 (红线 A9/A10, 本组件不手写 try/catch toast)。
// V145 刀2: 轨迹行带节点种类 (nodeKind 2 = 抄送, 灰显不出动作徽标) 与签批方式文案;
// 单据区补 抄送人名单 (ccUserIds) 与 时长 (durationHours 有值时)。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Paperclip, X } from 'lucide-vue-next'
import BaseExpenseApprovalProgress from '@/components/BaseExpenseApprovalProgress.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { downloadLink, previewLink } from '@/biz/preview'
import {
  APPROVAL_STATES, APPROVAL_TEMPLATES, APPROVAL_USERS, ASSET_ISSUE_FORM_TYPE, ASSET_LOAN_FORM_TYPE,
  ASSET_RETURN_FORM_TYPE, ASSET_REPAIR_FORM_TYPE, ASSET_SCRAP_FORM_TYPE,
  CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_ATTACH, LEAVE_FORM_TYPE, OUTING_FORM_TYPE, OVERTIME_FORM_TYPE, TRIP_FORM_TYPE,
  actionBadge, approveApproval, componentFieldSetting, ctrlTypeId, dateRangeText,
  durationHoursText, durationMinutesText, fetchApprovalDetail, isCcStep, isCustomFormType,
  leaveDurationText, loadApprovalUsers, loadCustomTypes,
  parseCtrlSnapshot, parseEntityValue, parseLinesBlocks, rejectApproval, statusBadge,
  undoApproval,
  type ApprovalDetail,
} from '@/data/approval'
import {
  LEAVE_CODES, MATERNITY_KIND_OPTIONS, RELATIVE_TYPE_OPTIONS,
  isHourLeaveType, leaveTypeRowOf, leaveTypeTextOf, loadLeaveTypes,
} from '@/data/leave'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

/** 附件大小人话 (KB/MB 二档; 与 AttachBox 同口径的轻量版) */
function attachSize(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1)} MB`
  return `${Math.max(1, Math.round(bytes / 1024))} KB`
}

const props = defineProps<{
  /** 目标单据 id (空串 = 未选单) */
  formId: string
  /** 从「待我审批」页签打开: 会话即当前节点应处理人, 出同意/驳回区 */
  canReview: boolean
  /** 从「我发起的」页签打开且单据审批中: 出撤销区 */
  canUndo: boolean
}>()
const emit = defineEmits<{ changed: [] }>()
const open = defineModel<boolean>('open', { default: false })

const detail = ref<ApprovalDetail | null>(null)
const loadError = ref('')
const busy = ref(false)
const draft = reactive({ comment: '', undoReason: '' })
const { isDirty } = useFormDirty(draft, open)

// ──── 审批轨迹表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页
// (批2 详情子表先例), 换单回第一页; 抄送行灰显 (行级 rowClass + 处理人/动作列 cell 槽条件类逐字保真);
// 原自绘轻量表随壳统一 .tbl 形态 (批5 board 先例) ────
type StepRow = ApprovalDetail['steps'][number]
const stepPage = shallowRef(1)
const stepPageSize = shallowRef(20)
watch(detail, () => { stepPage.value = 1 })
const stepCols: OaCol<StepRow>[] = [
  { key: 'seq', title: '级', text: (s) => String(s.seq) },
  { key: 'approver', title: '处理人' },
  { key: 'signMode', title: '签批方式', tdClass: 'text-ink-2', text: (s) => s.signModeText || '—' },
  { key: 'action', title: '动作' },
  { key: 'comment', title: '意见', tdClass: 'max-w-[220px] truncate text-ink-2', tip: (s) => s.comment, text: (s) => s.comment || '—' },
  { key: 'actedAt', title: '时间', tdClass: 'text-ink-2', text: (s) => s.actedAt || '—' },
]

/** 抄送人 id → 显示名 (候选借 sysadmin 账号端点, 读不到时露 id 本身) */
const nameOf = (id: string): string =>
  APPROVAL_USERS.find((u) => u.id === id)?.name ?? `用户 #${id}`

/** 公出/出差/加班时长: 读服务端算好的 ext.durationMinutes 折 0.1 小时 (D39); 无该键 = 「—」
 *  (旧单/过渡期手机端无时刻单, T4) —— 详情不再前端现算 (试算只留发起页只读展示) */
function serverDurationText(formType: number, ext: string): string {
  return formType === OUTING_FORM_TYPE || formType === TRIP_FORM_TYPE
    || formType === OVERTIME_FORM_TYPE ? durationMinutesText(ext) : '—'
}

/** 公出/出差/加班共用服务端分钟数展示 (三型同口径, T1/T2/T4) */
const attendanceDurationValue = computed(() => {
  const f = detail.value?.form
  return f ? serverDurationText(f.formType, f.ext) : '—'
})

/** 请假时长 (切片2 D40 分档): 小时档读服务端 ext.durationMinutes 折「X.X 小时」,
 *  天档读 ext.durationDays 出「X 天」; 旧单缺键/假种字典未到兜既有 durationHours 文案 */
const leaveDurationValue = computed(() => {
  const f = detail.value?.form
  return f ? leaveDurationText(
    isHourLeaveType(f.leaveType, leaveTypeRowOf(f.leaveType)?.unit ?? null), f.ext, f.durationHours,
  ) : '—'
})

/** 资产五型 ext 载荷渲染 (V168): 按型出键值行, 值缺折「—」 (发起侧拼的键是子集也稳) */
const isAssetForm = computed(() => {
  const t = detail.value?.form.formType
  return t === ASSET_ISSUE_FORM_TYPE || t === ASSET_LOAN_FORM_TYPE
    || t === ASSET_RETURN_FORM_TYPE || t === ASSET_REPAIR_FORM_TYPE
    || t === ASSET_SCRAP_FORM_TYPE
})
const assetExtRows = computed<{ label: string; value: string }[]>(() => {
  const f = detail.value?.form
  if (!f) return []
  let ext: Record<string, unknown> = {}
  try {
    ext = f.ext ? (JSON.parse(f.ext) as Record<string, unknown>) : {}
  } catch {
    ext = {}
  }
  const s = (k: string): string => (ext[k] === null || ext[k] === undefined ? '' : String(ext[k]))
  const dash = (v: string): string => (v.trim() ? v : '—')
  // 描述字段标题随模板当前名 (v5 样式单源): 缺行/缺名回退现标签; 锁定/系统行不读设置
  const lbl = (k: string, fallback: string): string => componentFieldSetting(f.formType, k).name || fallback
  // 领用新形状 (刀5, ext.lines 明细快照) 不出键值行 —— 走下方 linesBlocks 通用回显;
  // 旧单 (ext.asset 单键) 照旧行, 在途单显示不断链
  if (f.formType === ASSET_ISSUE_FORM_TYPE && !s('asset')) return []
  const rows = [{ label: '资产编号', value: dash(s('asset')) }]
  if (f.formType === ASSET_ISSUE_FORM_TYPE) rows.push({ label: lbl('use', '用途'), value: dash(s('use')) })
  if (f.formType === ASSET_LOAN_FORM_TYPE) rows.push({ label: '预计归还日期', value: dash(s('dueOn')) })
  if (f.formType === ASSET_RETURN_FORM_TYPE) rows.push({ label: lbl('note', '归还说明'), value: dash(s('note')) })
  if (f.formType === ASSET_REPAIR_FORM_TYPE) rows.push(
    { label: lbl('fault', '故障描述'), value: dash(s('fault')) },
    { label: '送修日期', value: dash(s('sentOn')) },
    { label: lbl('vendor', '送修厂商'), value: dash(s('vendor')) },
    { label: lbl('fee', '费用预估（元）'), value: dash(s('fee')) })
  if (f.formType === ASSET_SCRAP_FORM_TYPE) rows.push(
    { label: lbl('reason', '报废原因'), value: dash(s('reason')) },
    { label: '报废日期', value: dash(s('scrapOn')) })
  return rows
})

/**
 * 金额标题 (v5 样式单源): 自定义型吃模板当前金额控件名 (缺行/无金额控件回「金额」);
 * 内置型顶层金额恒「金额」。值仍吃单据快照 (老单显示新名, 与类型名同口径)。
 */
const amountTitle = computed(() => {
  const f = detail.value?.form
  if (!f || !isCustomFormType(f.formType)) return '金额'
  const row = APPROVAL_TEMPLATES[String(f.formType)]
  const key = row?.controls.find((k) => ctrlTypeId(k) === CUSTOM_CONTROL_AMOUNT)
  return (key ? row?.meta[key]?.name : '') || '金额'
})

/**
 * 通用控件快照行 (刀3; 吃 form.ext.ctrls 服务端权威快照 —— 改控件名不影响
 * 已交单显示)。有快照自决: 分型不再设闸 (内置型本刀起也能配通用控件), 存量旧内置单
 * ext 无 ctrls 键 parseCtrlSnapshot 自然折空不出块。条件维刀: 假期类型值是假种码,
 * 译字典名显示 (leaveTypeTextOf 字典优先兜底码表; 详情抽屉打开时字典已在缓存, 静默补拉兜底)。
 */
const customCtrlRows = computed(() => {
  const f = detail.value?.form
  if (!f) return []
  return parseCtrlSnapshot(f.ext).map((r) => {
    // 段 B 业务实体控件: 快照 v = JSON {id,name} 文本快照, 回显名称 (脏值折原文)
    if (r.t === 'project' || r.t === 'coAccount' || r.t === 'base') {
      return { ...r, v: parseEntityValue(r.v)?.name ?? r.v }
    }
    if (r.k !== 'leaveType') return r
    const codeNum = Number(r.v)
    return { ...r, v: Number.isFinite(codeNum) ? leaveTypeTextOf(codeNum) : r.v }
  })
})

/**
 * 明细回显块 (段 B): form.ext.lines 快照直出 —— 列头吃 cols 服务端权威 (模板改名删列
 * 不影响已交单显示), 行对象子键 = 子控件实例 id, 行内附件 (attach 类子键, 重复列各显各的)
 * 按行出下载链接。
 * 同 customCtrlRows: 有快照自决, 无 lines 键的旧单 (含旧内置单) 折空。
 */
const linesBlocks = computed(() => {
  const f = detail.value?.form
  if (!f) return []
  return parseLinesBlocks(f.ext)
})

/** 明细行内单元格人话 (dictPick/文本直出; attach 列由模板单独渲染不入此) */
function cellText(row: Record<string, unknown>, col: string): string {
  const v = row[col]
  return typeof v === 'string' && v.trim() ? v : '—'
}

/** 明细行内附件 (按列取该 attach 实例子键数组; 重复附件列各显各的, 形状不识别折空) */
function rowAttaches(row: Record<string, unknown>, col: string): { name: string; path: string }[] {
  const v = row[col]
  if (!Array.isArray(v)) return []
  const out: { name: string; path: string }[] = []
  for (const a of v) {
    if (a && typeof a === 'object' && 'name' in a && 'path' in a
      && typeof a.name === 'string' && typeof a.path === 'string') {
      out.push({ name: a.name, path: a.path })
    }
  }
  return out
}

/**
 * 请假资格字段行 (2026-11-07 补显刀): 婚(3)/产(7)/丧(4) 按假种出 ext 资格键值 —— 发起侧
 * ApprovalApplyModal 写入, 审批人在详情核资格。其余假种/非请假型恒空不出块; 值缺折「—」。
 */
const leaveQualRows = computed<{ label: string; value: string }[]>(() => {
  const f = detail.value?.form
  if (!f || f.formType !== LEAVE_FORM_TYPE) return []
  let ext: Record<string, unknown> = {}
  try {
    ext = f.ext ? (JSON.parse(f.ext) as Record<string, unknown>) : {}
  } catch {
    ext = {}
  }
  const s = (k: string): string => (ext[k] === null || ext[k] === undefined ? '' : String(ext[k]).trim())
  const dash = (v: string): string => (v ? v : '—')
  if (f.leaveType === LEAVE_CODES.marriage) {
    return [
      { label: '结婚登记日期', value: dash(s('marriageDate')) },
      { label: '再婚', value: s('reMarried') === '' ? '—' : (['true', '1'].includes(s('reMarried')) ? '是' : '否') },
    ]
  }
  if (f.leaveType === LEAVE_CODES.maternity) {
    const kind = Number(s('maternityKind'))
    return [
      { label: '产假子类型', value: MATERNITY_KIND_OPTIONS.find((o) => o.code === kind)?.label ?? dash(s('maternityKind')) },
      { label: '多胞胎数 (活产婴儿)', value: s('babies') || '0' },
    ]
  }
  if (f.leaveType === LEAVE_CODES.bereavement) {
    const rel = Number(s('relativeType'))
    return [
      { label: '亲属关系', value: RELATIVE_TYPE_OPTIONS.find((o) => o.code === rel)?.label ?? dash(s('relativeType')) },
      { label: '亲属去世日期', value: dash(s('deathDate')) },
    ]
  }
  return []
})

const detailSeq = reqSeq()

async function reload(): Promise<void> {
  if (!props.formId) return
  const my = detailSeq.next()
  loadError.value = ''
  try {
    const d = await fetchApprovalDetail(props.formId)
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新选中单据
    detail.value = d
  } catch (e) {
    if (!detailSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    // 读面失败落抽屉行内文案 (APR-1060「非相关人」这类拒因原地看, 不混进写反馈门面)
    detail.value = null
    loadError.value = e instanceof Error ? e.message : '读取审批详情失败，请重试'
  }
}

watch(() => [open.value, props.formId], ([isOpen]) => {
  if (isOpen) {
    draft.comment = ''
    draft.undoReason = ''
    // 候选每次打开都重拉 (sysadmin 新建账号即时可见; 失败文案已在 data 层落 APPROVAL_USERS_ERROR)
    void loadApprovalUsers()
    // 假种字典 (条件维刀: 自定义单快照假期类型值译名; 静默失败折兜底码表)
    void loadLeaveTypes().catch(() => {})
    // 模板缓存 (v5: 金额/描述字段标题随模板当前名; 打开即重拉, 禁 length 守卫挡掉会话内新设置;
    // 与详情并行, 不阻塞读取; 失败静默留默认标签)
    void loadCustomTypes().catch(() => {})
    void reload()
  }
}, { immediate: true })

async function act(kind: 'approve' | 'reject' | 'undo'): Promise<void> {
  const form = detail.value?.form
  if (!form || busy.value) return
  busy.value = true
  const fn = kind === 'approve'
    ? approveApproval(form.id, draft.comment)
    : kind === 'reject'
      ? rejectApproval(form.id, draft.comment)
      : undoApproval(form.id, draft.undoReason)
  const okMsg = kind === 'approve' ? '已同意，审批链继续流转'
    : kind === 'reject' ? '已驳回，单据终局' : '已撤销，单据终局'
  if (await submitWithToast(() => fn, okMsg)) {
    draft.comment = ''
    draft.undoReason = ''
    emit('changed')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    title="审批详情"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <p
      v-if="loadError"
      class="rounded-[10px] border border-line bg-panel px-4 py-3 text-[12.5px] text-down"
    >
      {{ loadError }}
    </p>
    <div
      v-else-if="detail"
      class="mt-2 space-y-4"
    >
      <!-- 单据信息 -->
      <div class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
        <div>
          <div class="text-ink-3">
            类型
          </div>
          <div class="mt-0.5 font-semibold text-ink">
            {{ detail.form.formTypeText || '—' }}
          </div>
        </div>
        <div>
          <div class="text-ink-3">
            状态
          </div>
          <div class="mt-0.5">
            <span
              class="badge"
              :class="statusBadge(detail.form.status)"
            >{{ detail.form.statusText }}</span>
          </div>
        </div>
        <div>
          <div class="text-ink-3">
            发起人
          </div>
          <div class="mt-0.5 font-semibold text-ink">
            {{ detail.form.applicantName || '—' }}
          </div>
        </div>
        <div>
          <div class="text-ink-3">
            日期
          </div>
          <div class="mt-0.5 text-ink-2">
            {{ dateRangeText(detail.form) }}
          </div>
        </div>
        <div
          v-if="detail.form.formType === LEAVE_FORM_TYPE && detail.form.leaveType !== null"
        >
          <div class="text-ink-3">
            {{ componentFieldSetting(LEAVE_FORM_TYPE, 'leaveType').name || '请假类型' }}
          </div>
          <div class="mt-0.5 font-semibold text-ink">
            {{ leaveTypeTextOf(detail.form.leaveType) }}
          </div>
        </div>
        <div
          v-if="detail.form.formType === OVERTIME_FORM_TYPE && detail.form.startTime"
        >
          <div class="text-ink-3">
            加班时段
          </div>
          <div class="mt-0.5 text-ink-2">
            {{ detail.form.startTime }} ~ {{ detail.form.endTime || '—' }}
          </div>
        </div>
        <div
          v-if="detail.form.formType === OVERTIME_FORM_TYPE"
        >
          <div class="text-ink-3">
            加班时长
          </div>
          <div
            class="mt-0.5 text-ink-2"
            data-test="overtime-duration"
          >
            {{ attendanceDurationValue }}
          </div>
        </div>
        <div
          v-if="detail.form.formType === OUTING_FORM_TYPE || detail.form.formType === TRIP_FORM_TYPE"
        >
          <div class="text-ink-3">
            外出时长
          </div>
          <div
            class="mt-0.5 text-ink-2"
            :data-test="detail.form.formType === OUTING_FORM_TYPE ? 'outing-duration' : 'trip-duration'"
          >
            {{ attendanceDurationValue }}
          </div>
        </div>
        <div
          v-if="detail.form.formType === LEAVE_FORM_TYPE"
        >
          <div class="text-ink-3">
            请假时长
          </div>
          <div
            class="mt-0.5 text-ink-2"
            data-test="leave-duration"
          >
            {{ leaveDurationValue }}
          </div>
        </div>
        <div
          v-if="detail.form.durationHours !== null
            && detail.form.formType !== OUTING_FORM_TYPE
            && detail.form.formType !== TRIP_FORM_TYPE
            && detail.form.formType !== OVERTIME_FORM_TYPE
            && detail.form.formType !== LEAVE_FORM_TYPE"
        >
          <div class="text-ink-3">
            时长
          </div>
          <div class="mt-0.5 text-ink-2">
            {{ durationHoursText(detail.form.durationHours) }}
          </div>
        </div>
        <div
          v-if="detail.form.amount !== null"
        >
          <div class="text-ink-3">
            {{ amountTitle }}
          </div>
          <div class="mt-0.5 text-ink-2">
            {{ detail.form.amount }} 元
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-ink-3">
            申请事由
          </div>
          <div class="mt-0.5 text-ink">
            {{ detail.form.reason || '—' }}
          </div>
        </div>
        <div
          v-if="detail.form.ccUserIds.length"
          class="col-span-2"
        >
          <div class="text-ink-3">
            抄送人
          </div>
          <div class="mt-0.5 text-ink-2">
            {{ detail.form.ccUserIds.map(nameOf).join('、') }}
          </div>
        </div>
        <div
          v-if="detail.form.undoReason"
          class="col-span-2"
        >
          <div class="text-ink-3">
            撤销原因
          </div>
          <div class="mt-0.5 text-ink-2">
            {{ detail.form.undoReason }}
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-ink-3">
            提交时间
          </div>
          <div class="mt-0.5 text-ink-2">
            {{ detail.form.createdAt || '—' }}
          </div>
        </div>
      </div>

      <!-- 附件 (本刀: 全类型通用; 直链下载走归属闸) -->
      <div
        v-if="detail.form.attachments.length"
        class="rounded-[10px] border border-line px-4 py-3"
      >
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          附件（{{ detail.form.attachments.length }}）
        </div>
        <ul class="space-y-1.5">
          <li
            v-for="a in detail.form.attachments"
            :key="a.id"
            class="flex items-center justify-between gap-3 text-[12.5px]"
          >
            <span class="min-w-0 truncate text-ink"><Paperclip class="mr-1 inline h-3 w-3 text-ink-3" />{{ a.name }}</span>
            <span class="flex shrink-0 items-center gap-2">
              <span class="text-[11.5px] text-ink-3">{{ attachSize(a.size) }} · {{ a.by || detail.form.applicantName }}</span>
              <span class="flex shrink-0 items-center gap-1">
                <!-- 双钮 (2026-12-22 预览单源): 可预览「预览」+「下载」, 不可预览仅「下载」, 无实体件不出钮 -->
                <a
                  v-if="previewLink(a)"
                  class="btn sm"
                  :href="previewLink(a)"
                  target="_blank"
                  rel="noopener"
                >预览</a>
                <a
                  v-if="downloadLink(a)"
                  class="btn sm"
                  :href="downloadLink(a)"
                  target="_blank"
                  rel="noopener"
                >下载</a>
              </span>
            </span>
          </li>
        </ul>
      </div>

      <!-- 资产五型扩展载荷 (V168): 键值直出, 审批通过后这些字段落资产流转 -->
      <div
        v-if="isAssetForm"
        class="rounded-[10px] border border-line px-4 py-3"
      >
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          资产信息
        </div>
        <div class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
          <div
            v-for="r in assetExtRows"
            :key="r.label"
          >
            <div class="text-ink-3">
              {{ r.label }}
            </div>
            <div class="mt-0.5 break-all font-mono text-ink-2">
              {{ r.value }}
            </div>
          </div>
        </div>
      </div>

      <!-- 通用控件快照 (刀3: 自定义型表单内容, 服务端权威快照直出) -->
      <div
        v-if="customCtrlRows.length"
        class="rounded-[10px] border border-line px-4 py-3"
      >
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          表单内容
        </div>
        <div class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
          <div
            v-for="r in customCtrlRows"
            :key="r.k"
          >
            <div class="text-ink-3">
              {{ r.n || r.k }}
            </div>
            <div class="mt-0.5 break-all text-ink-2">
              {{ r.v }}
            </div>
          </div>
        </div>
      </div>

      <!-- 明细快照 (段 B: 按行回显, 列头吃 cols 权威快照; 行内附件按行出链接。
           grid 而非裸 table: 表单快照回显不属数据列表, 不入 OaTable 统一射程) -->
      <div
        v-for="block in linesBlocks"
        :key="block.k"
        class="rounded-[10px] border border-line px-4 py-3"
      >
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          {{ block.n }}（{{ block.rows.length }} 行）
        </div>
        <div
          class="grid border-b border-line pb-1.5 text-[12.5px] font-semibold text-ink-3"
          :style="{ gridTemplateColumns: `repeat(${Math.max(block.cols.length, 1)}, minmax(0, 1fr))` }"
        >
          <span
            v-for="c in block.cols"
            :key="c.t"
            class="pr-3"
          >{{ c.n || c.t }}</span>
        </div>
        <div
          v-for="(row, i) in block.rows"
          :key="i"
          class="grid border-b border-line/60 py-1.5 text-[12.5px] text-ink-2 last:border-0"
          :style="{ gridTemplateColumns: `repeat(${Math.max(block.cols.length, 1)}, minmax(0, 1fr))` }"
        >
          <span
            v-for="c in block.cols"
            :key="c.t"
            class="break-all pr-3"
          >
            <template v-if="ctrlTypeId(c.t) === CUSTOM_CONTROL_ATTACH">
              <!-- 行内附件逐件双钮 (同整单附件判据): 可预览「预览」+「下载」, 不可预览仅「下载」 -->
              <span
                v-for="a in rowAttaches(row, c.t)"
                :key="a.path"
                class="mr-2 inline-flex items-center gap-1 whitespace-nowrap"
              >
                <span class="text-ink">{{ a.name }}</span>
                <a
                  v-if="previewLink(a)"
                  class="btn sm"
                  :href="previewLink(a)"
                  target="_blank"
                  rel="noopener"
                >预览</a>
                <a
                  v-if="downloadLink(a)"
                  class="btn sm"
                  :href="downloadLink(a)"
                  target="_blank"
                  rel="noopener"
                >下载</a>
              </span>
              <span v-if="!rowAttaches(row, c.t).length">—</span>
            </template>
            <template v-else>
              {{ cellText(row, c.t) }}
            </template>
          </span>
        </div>
      </div>

      <!-- 请假资格信息 (2026-11-07 补显刀): 婚/产/丧 ext 资格键值直出, 审批人核资格用 -->
      <div
        v-if="leaveQualRows.length"
        class="rounded-[10px] border border-line px-4 py-3"
      >
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          资格信息
        </div>
        <div class="grid grid-cols-2 gap-x-4 gap-y-2 text-[12.5px]">
          <div
            v-for="r in leaveQualRows"
            :key="r.label"
          >
            <div class="text-ink-3">
              {{ r.label }}
            </div>
            <div class="mt-0.5 break-all text-ink-2">
              {{ r.value }}
            </div>
          </div>
        </div>
      </div>

      <!-- 基地支出付款进度（2140 终审通过单，申请人或有权限人员可见） -->
      <BaseExpenseApprovalProgress
        :form-id="detail.form.id"
        :form-type="detail.form.formType"
        :status="detail.form.status"
      />

      <!-- 审批链轨迹 -->
      <div>
        <div class="mb-2 text-[12.5px] font-semibold text-ink">
          审批轨迹
        </div>
        <OaTable
          v-model:page="stepPage"
          v-model:page-size="stepPageSize"
          :cap="false"
          :cols="stepCols"
          :rows="detail.steps"
          :row-key="(s: StepRow) => s.id"
          :row-class="(s: StepRow) => (isCcStep(s) ? 'text-ink-3' : '')"
        >
          <template #cell-approver="{ row }">
            <span
              v-if="isCcStep(row)"
              class="text-ink-3"
            >{{ row.approverName || '—' }}</span>
            <span
              v-else
              class="font-semibold text-ink"
            >{{ row.approverName || '—' }}</span>
          </template>
          <template #cell-action="{ row }">
            <!-- 抄送行灰显: 只出「抄送」徽标, 不出审批动作 -->
            <span
              v-if="isCcStep(row)"
              class="badge mute"
            >抄送</span>
            <span
              v-else
              class="badge"
              :class="actionBadge(row.action)"
            >{{ row.actionText }}</span>
          </template>
        </OaTable>
      </div>

      <!-- 动作区 (同意/驳回: 待我审批视角; 撤销: 发起人审批中视角) -->
      <OaModalCard
        v-if="canReview && detail.form.status === APPROVAL_STATES.running"
        title="审批意见"
      >
        <div class="space-y-3">
          <OaFormField label="审批意见（同意可空，驳回必填）">
            <OaTextarea
              v-model="draft.comment"
              maxlength="500"
            />
          </OaFormField>
          <div class="flex justify-end gap-2">
            <button
              class="btn danger sm"
              :disabled="busy"
              @click="act('reject')"
            >
              驳回
            </button>
            <button
              class="btn primary sm"
              :disabled="busy"
              @click="act('approve')"
            >
              同意
            </button>
          </div>
        </div>
      </OaModalCard>
      <OaModalCard
        v-if="canUndo && detail.form.status === APPROVAL_STATES.running"
        title="撤销申请"
      >
        <div class="space-y-3">
          <OaFormField label="撤销原因（可空，至多 50 字）">
            <input
              v-model="draft.undoReason"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
            >
          </OaFormField>
          <div class="flex justify-end">
            <button
              class="btn sm"
              :disabled="busy"
              @click="act('undo')"
            >
              撤销本单
            </button>
          </div>
        </div>
      </OaModalCard>
    </div>
    <p
      v-else
      class="py-6 text-center text-[12.5px] text-ink-3"
    >
      正在读取单据与审批轨迹…
    </p>
    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
