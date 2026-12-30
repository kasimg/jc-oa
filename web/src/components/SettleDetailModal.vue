<script setup lang="ts">
// 结算申请详情·超大居中宽弹窗 (2026-12-30 详情重构):
// 复用 SettleWideModal 共享宽弹窗壳统一遮罩判脏与 busy 协议; 主站 3 处与供应商门户共享单组件。
// 零重复排版: 顶栏翻单/打印/关闭 → 极简头部 (无总额/无发起人, 唯一状态胶囊) → 统一 9 列明细表
// (带列间竖线 + 底部对齐执行侧合计 + 表底共用附件胶囊) → 下置等宽客户侧经营对照 → 横向五节点审批条 → 底栏内联审批与连审。
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { AlertTriangle, Ban, Check, ChevronLeft, ChevronRight, Printer, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import SettleDetailBizBar from '@/components/SettleDetailBizBar.vue'
import SettleDetailFlowBar from '@/components/SettleDetailFlowBar.vue'
import SettleDetailTable from '@/components/SettleDetailTable.vue'
import SettleProjectLink from '@/components/SettleProjectLink.vue'
import SettleWideModal from '@/components/SettleWideModal.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { SETTLE_LAYER_BASE_Z, canSettleCustomer } from '@/biz/settleCustomer'
import { PROJECTS, projBizOwners } from '@/data/projects'
import { applyPassLabels, applyRowActs, applyTone, canApplyPass } from '@/biz/settle'
import { canDeleteApplyBatch } from '@/biz/settleDelete'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { batchApplyFlow, confirmProgress, groupApplyBatches } from '@/biz/settleBatch'
import { PORTAL_APPLY_STATES, applyPortalFlow, applyPortalStatus, applyPortalTone } from '@/biz/settlePortal'
import { approverPersons, supplierPersons } from '@/biz/people'
import { SETTLE_BILLS, projName } from '@/data/settles'
import type { SettleApply } from '@/data/settles'
import { loadApprovalUsers } from '@/data/approval'
import type { AttachFile } from '@/biz/attach'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

export interface SettleDetailNav {
  index: number
  total: number
  hasPrev: boolean
  hasNext: boolean
}

const props = withDefaults(defineProps<{
  apply?: SettleApply | null
  /** 整批行 (列表一批一行传进来); 缺省 = [apply] */
  rows?: SettleApply[]
  readonly?: boolean
  /** 门户复用: 门户 main.ts 未装 pinia, 不触 auth store; 动作由调用方按归属轨给 */
  portal?: boolean
  canPass?: boolean
  canReject?: boolean
  /** 叠层 z-index (客户对账审批入口 z-[70]); 缺省由 Drawer 壳给同一档位 */
  zIndex?: string
  /** 顶栏面包屑前置文案 */
  crumb?: string
  /** 列表翻单态 (缺省不展示上一条/下一条) */
  nav?: SettleDetailNav | null
  /** 是否存在下一条可审批批次 (用于展示「同意并审核下一条」) */
  hasNextApprovable?: boolean
  /** 提交中锁定关窗/切单/按钮 */
  busy?: boolean
  /** 可选内联错误回显（供门户等无外层 toast 的调用方在弹窗内显错） */
  error?: string
  /** 上层叠层打开时由调用方接管关闭, 防 Esc/遮罩抢关 */
  beforeClose?: (() => void) | null
}>(), {
  apply: null,
  rows: undefined,
  canPass: undefined,
  canReject: undefined,
  zIndex: SETTLE_LAYER_BASE_Z,
  crumb: '结算管理',
  nav: null,
  hasNextApprovable: false,
  busy: false,
  error: '',
  beforeClose: null,
})

const emit = defineEmits<{
  close: []
  forceReturn: [note: string]
  pass: [note: string, goNext: boolean]
  reject: [note: string]
  submit: []
  edit: []
  editDraft: []
  del: []
  withdraw: []
  prev: []
  next: []
}>()

const auth = props.portal ? undefined : useAuthStore()
const hasPoint = (point: string): boolean => (auth ? auth.hasPoint(point) : false)

const list = computed<SettleApply[]>(() => (props.rows?.length ? props.rows : (props.apply ? [props.apply] : [])))
const a = computed<SettleApply | null>(() => props.apply ?? list.value[0] ?? null)
// 审批人/供应商确认候选 = APPROVAL_USERS：主站每次打开抽屉重拉（sysadmin 新账号即时可见）；门户不拉
watch(() => (props.portal ? null : a.value), (v) => {
  if (v) void loadApprovalUsers().catch(() => {})
}, { immediate: true })

const portalStatus = computed(() => (a.value ? applyPortalStatus(a.value) : ''))
const PORTAL_PENDING = PORTAL_APPLY_STATES[1]
const group = computed(() => groupApplyBatches(list.value)[0] ?? null)
const first = computed<SettleApply | null>(() => group.value?.rows[0] ?? a.value)
const batchKey = computed(() => (props.portal ? (a.value?.id ?? '') : (group.value?.key ?? a.value?.id ?? '')))
const adminUser = computed(() => auth?.isAdminSession() ?? false)
const canPassProp = computed(() => props.canPass ?? canApplyPass(a.value?.state ?? '', hasPoint, adminUser.value))
const canRejectProp = computed(() => props.canReject ?? hasPoint(PT['settle.reject']))
const proj = computed(() => PROJECTS.find((p) => p.id === first.value?.proj) ?? null)
const meName = computed(() => auth?.account?.name ?? '')
const bizViewer = computed(() => !props.portal && canSettleCustomer(proj.value, meName.value, adminUser.value))

const firstProjLabel = computed(() => (first.value ? projName(first.value.proj) || first.value.proj : ''))
const totalLines = computed(() => (group.value?.rows ?? []).reduce((n, r) => n + r.lines.length, 0))
const multiMonth = computed(() => (group.value?.months.length ?? 0) > 1)
const headTitle = computed(() => {
  const ms = group.value?.months ?? []
  const monthPrefix = ms.length === 1 && ms[0] ? `${ms[0]} ` : ''
  const ver = first.value && first.value.ver > 1 && (group.value?.rows.length ?? 0) === 1 ? `（v${first.value.ver}）` : ''
  return `${monthPrefix}结算申请${ver}`
})
const scaleChip = computed(() => {
  if (props.portal) return `${a.value?.lines.length ?? 0} 项`
  const n = group.value?.rows.length ?? 0
  return `${n} 家 · ${totalLines.value} 项`
})
const progress = computed(() => confirmProgress(group.value?.rows ?? []))
const stateText = computed(() => {
  if (props.portal) return portalStatus.value
  if (!group.value) return ''
  if (!group.value.uniform) return '批内状态不一致'
  if (group.value.state === APPLY_STATES.sup) return `${group.value.state}（${progress.value.confirmed}/${progress.value.total}）`
  return group.value.state
})
const statusCls = computed(() => {
  if (props.portal) return applyPortalTone(portalStatus.value)
  return group.value?.uniform ? applyTone(group.value.state) : 'warn'
})
/** 整批共用附件 (门户严禁展示) */
const attachments = computed<AttachFile[]>(() => (props.portal ? [] : (first.value?.attachments ?? [])))

/** 整批唯一审批流 (门户复用 applyPortalFlow 单源; 缺商务负责人时在节点 2 标警告) */
const batchFlow = computed(() => {
  if (props.portal && a.value) return applyPortalFlow(a.value)
  return batchApplyFlow(group.value?.rows ?? [], SETTLE_BILLS, {
    bizOwners: projBizOwners(proj.value),
    finance: approverPersons('finance'),
    gm: approverPersons('gm'),
    supplier: supplierPersons(first.value?.sup ?? ''),
  })
})

/** 页脚动作集合 (权限判据全走 applyRowActs; 分叉批与 readonly 无动作) */
const footerActs = computed(() => {
  if (props.readonly || props.portal || !group.value || !group.value.uniform) return []
  const row = group.value.rows[0]
  if (!row) return []
  const acts: { k: string, t: string, primary: boolean, danger?: boolean }[] = applyRowActs(row, hasPoint, meName.value, adminUser.value)
    .map((x) => ({ k: x.k as string, t: x.t, primary: x.primary }))
  if (row.state === APPLY_STATES.draft) {
    acts.push({ k: 'editDraft', t: '编辑', primary: false })
  }
  if (canDeleteApplyBatch(group.value, hasPoint, SETTLE_BILLS)) {
    acts.push({ k: 'del', t: '删除', primary: false, danger: true })
  }
  const order = ['withdraw', 'editDraft', 'del', 'reject', 'submit', 'edit', 'pass']
  acts.sort((x, y) => order.indexOf(x.k) - order.indexOf(y.k))
  const doneRow = row.state === APPLY_STATES.done
  return acts.map((x) => ({ ...x, danger: x.danger || (doneRow && x.k === 'reject') }))
})

const hasInlinePass = computed(() => props.portal
  ? (!props.readonly && portalStatus.value === PORTAL_PENDING && canPassProp.value)
  : footerActs.value.some((x) => x.k === 'pass'))
const hasInlineReject = computed(() => props.portal
  ? (!props.readonly && portalStatus.value === PORTAL_PENDING && canRejectProp.value)
  : footerActs.value.some((x) => x.k === 'reject'))
/** 仅在存在可审批或驳回动作时显示内联意见框 (草稿/已回退/纯只读不渲染空输入框) */
const showOpinionBar = computed(() => hasInlinePass.value || hasInlineReject.value)
const isForceReturn = computed(() => !props.portal && first.value?.state === APPLY_STATES.done)
const isFinFinalPass = computed(() => !props.portal && first.value?.state === APPLY_STATES.fin)
const refreshKey = computed(() => `${first.value?.state ?? ''}:${first.value?.ver ?? 0}:${progress.value.confirmed}`)
const passBtnLabel = computed(() => {
  if (props.portal) return applyPassLabels(APPLY_STATES.sup).row
  return footerActs.value.find((x) => x.k === 'pass')?.t ?? '同意'
})
const rejectBtnLabel = computed(() => {
  if (props.portal) return '驳回'
  return footerActs.value.find((x) => x.k === 'reject')?.t ?? '驳回'
})
const secondaryActs = computed(() => footerActs.value.filter((x) => x.k !== 'pass' && x.k !== 'reject'))

// —— 内联审批意见与未提交防误丢判脏 ——
const opinion = shallowRef('')
const opinionErr = shallowRef('')
const opinionEl = ref<HTMLInputElement | null>(null)
const pendingSwitch = shallowRef<'prev' | 'next' | ''>('')

const { isDirty: opinionDirty } = useFormDirty(
  () => (showOpinionBar.value ? opinion.value.trim() : ''),
  () => !!a.value && showOpinionBar.value,
)

// 切换单据或节点/版本推进后清空意见与行内错误（防同单提交后残留导致误判脏）
watch([batchKey, refreshKey], () => {
  opinion.value = ''
  opinionErr.value = ''
  pendingSwitch.value = ''
})

function onPass(goNext: boolean): void {
  if (props.busy) return
  opinionErr.value = ''
  emit('pass', opinion.value.trim(), goNext)
}

function onReject(): void {
  if (props.busy) return
  const note = opinion.value.trim()
  if (!note) {
    opinionErr.value = isForceReturn.value ? '请填写财务驳回原因（必填）' : '请填写驳回原因（必填）'
    opinionEl.value?.focus()
    return
  }
  opinionErr.value = ''
  if (isForceReturn.value) emit('forceReturn', note)
  else emit('reject', note)
}

function onSecondaryAct(k: string): void {
  if (props.busy) return
  if (k === 'withdraw') emit('withdraw')
  else if (k === 'submit') emit('submit')
  else if (k === 'edit') emit('edit')
  else if (k === 'editDraft') emit('editDraft')
  else if (k === 'del') emit('del')
}

function requestNav(dir: 'prev' | 'next'): void {
  if (props.busy || !props.nav) return
  if (dir === 'prev' && !props.nav.hasPrev) return
  if (dir === 'next' && !props.nav.hasNext) return
  if (opinionDirty()) {
    pendingSwitch.value = dir
    return
  }
  if (dir === 'prev') emit('prev')
  else emit('next')
}

function confirmSwitch(): void {
  const dir = pendingSwitch.value
  pendingSwitch.value = ''
  opinion.value = ''
  opinionErr.value = ''
  if (dir === 'prev') emit('prev')
  else if (dir === 'next') emit('next')
}

function printSummary(): void {
  if (typeof window !== 'undefined' && typeof window.print === 'function') window.print()
}

function onKeydown(e: KeyboardEvent): void {
  if (!a.value || props.busy || pendingSwitch.value || document.querySelector('[role="alertdialog"]')) return
  if ((e.metaKey || e.ctrlKey) && e.key === 'Enter' && hasInlinePass.value) {
    e.preventDefault()
    onPass(!props.portal && props.hasNextApprovable)
    return
  }
  const tag = (e.target as HTMLElement | null)?.tagName ?? ''
  if (tag === 'INPUT' || tag === 'TEXTAREA' || !props.nav || props.portal) return
  if (e.key === 'ArrowLeft' && props.nav.hasPrev) {
    e.preventDefault()
    requestNav('prev')
  } else if (e.key === 'ArrowRight' && props.nav.hasNext) {
    e.preventDefault()
    requestNav('next')
  }
}

onMounted(() => { window.addEventListener('keydown', onKeydown) })
onBeforeUnmount(() => { window.removeEventListener('keydown', onKeydown) })
</script>

<template>
  <SettleWideModal
    v-if="a"
    :open="true"
    :title="portal ? `结算申请 ${a.id}` : `结算申请 ${batchKey}`"
    :dirty="opinionDirty"
    :busy="busy"
    :before-close="beforeClose"
    :z-index="zIndex"
    @close="emit('close')"
  >
    <!-- 1. 极简顶栏（翻单 / 路径与单号 / 打印汇总 / 内置关闭） -->
    <template
      v-if="!portal && nav"
      #nav
    >
      <div class="inline-flex items-center overflow-hidden rounded-[8px] border border-line-2 bg-bg">
        <button
          type="button"
          class="inline-flex items-center gap-0.5 px-2.5 py-1 text-[12px] font-medium text-ink-2 hover:bg-panel-2 hover:text-ink disabled:cursor-not-allowed disabled:opacity-40"
          :disabled="!nav.hasPrev || busy"
          @click="requestNav('prev')"
        >
          <ChevronLeft class="h-3.5 w-3.5" />上一条
        </button>
        <span class="h-4 w-px bg-line" />
        <button
          type="button"
          class="inline-flex items-center gap-0.5 px-2.5 py-1 text-[12px] font-medium text-ink-2 hover:bg-panel-2 hover:text-ink disabled:cursor-not-allowed disabled:opacity-40"
          :disabled="!nav.hasNext || busy"
          @click="requestNav('next')"
        >
          下一条<ChevronRight class="h-3.5 w-3.5" />
        </button>
      </div>
    </template>

    <template #crumb>
      <span>{{ portal ? '结算与对账' : crumb }}</span>
      <span>/</span>
      <b class="font-mono text-[12.5px] text-ink">{{ batchKey }}</b>
      <span
        v-if="!portal && nav"
        class="rounded-full bg-panel-2 px-1.5 py-0.5 text-[11px] tabular-nums text-ink-3"
      >{{ nav.index }} / {{ nav.total }}</span>
    </template>

    <template
      v-if="!portal"
      #tools
    >
      <button
        type="button"
        class="inline-flex h-[30px] items-center gap-1.5 rounded-[8px] border border-line-2 bg-bg px-3 text-[12px] font-semibold text-ink-2 hover:bg-panel-2 hover:text-ink"
        @click="printSummary"
      >
        <Printer class="h-3.5 w-3.5" />打印汇总
      </button>
    </template>

    <!-- 2. 可滚动主体：极简头部（不放总额、不放发起人） -->
    <div class="flex flex-col gap-1.5">
      <div class="flex flex-wrap items-center gap-2">
        <span class="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-[7px] bg-accent-soft text-[12px] font-extrabold text-accent">结</span>
        <h2 class="text-[17px] font-bold tracking-[-0.01em] text-ink">
          {{ headTitle }}
        </h2>
        <span class="rounded-full bg-accent-soft px-2.5 py-0.5 text-[11.5px] font-semibold text-accent">{{ scaleChip }}</span>
        <span
          class="badge"
          :class="statusCls"
        >{{ stateText }}</span>
      </div>
      <div
        v-if="first"
        class="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-[12px] text-ink-3"
      >
        <SettleProjectLink
          :proj-id="first.proj"
          :label="firstProjLabel"
          :portal="portal"
        />
        <template v-if="first.at">
          <span class="text-line-2">|</span>
          <span class="tabular-nums">{{ first.at }}</span>
        </template>
        <span
          v-if="first.note && first.state !== APPLY_STATES.returned"
          class="rounded-[6px] bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2"
        >备注：{{ first.note }}</span>
      </div>
    </div>

    <!-- 异常与状态警示横幅 -->
    <div
      v-if="!portal && group && !group.uniform"
      class="flex items-center gap-2 rounded-[9px] border border-warn/30 bg-warn-soft px-3.5 py-2 text-[12.5px] text-ink"
    >
      <AlertTriangle class="h-4 w-4 shrink-0 text-warn" />
      <span>批内状态不一致，不可整批操作</span>
    </div>

    <div
      v-if="portal ? portalStatus === PORTAL_APPLY_STATES[4] : first?.state === APPLY_STATES.returned"
      class="flex items-start gap-2 rounded-[9px] border border-warn/30 bg-warn-soft px-3.5 py-2.5 text-[12.5px] leading-[1.6] text-ink"
    >
      <AlertTriangle class="mt-0.5 h-4 w-4 shrink-0 text-warn" />
      <div>{{ portal ? '已退回我方发起人' : '已回退到发起人' }}。意见：{{ first?.note || '—' }}</div>
    </div>

    <!-- 3. 统一 9 列主明细表（带列间竖线 + 底部对齐执行侧合计 + 表底共用附件胶囊条） -->
    <SettleDetailTable
      v-if="group"
      :rows="group.rows"
      :total="group.total"
      :uniform="group.uniform"
      :multi-month="multiMonth"
      :attachments="attachments"
      :portal="portal"
    />

    <!-- 4. 客户侧与全月经营对照（置列表正下方、与列表等宽对齐；仅商务负责人/管理员可见） -->
    <SettleDetailBizBar
      v-if="bizViewer && group && first"
      :project="first.proj"
      :months="group.months"
      :refresh-key="refreshKey"
    />

    <!-- 5. 横向五节点审批条（暗色悬浮浮卡 + 展开完整轨迹） -->
    <SettleDetailFlowBar
      :flow="batchFlow"
      :portal="portal"
    />

    <!-- 6. 底部操作栏（仅可审批态显示内联意见框；其他态零多余输入框） -->
    <template #footer="{ attemptClose }">
      <input
        v-if="showOpinionBar"
        ref="opinionEl"
        v-model="opinion"
        type="text"
        class="h-[36px] min-w-[260px] flex-1 rounded-[9px] border bg-bg px-3 text-[12.5px] text-ink outline-none transition-shadow focus:border-accent focus:shadow-[0_0_0_3px_rgba(11,111,168,0.1)]"
        :class="opinionErr ? 'border-down shadow-[0_0_0_3px_rgba(192,69,60,0.1)]' : 'border-line-2'"
        :disabled="busy"
        :placeholder="portal ? '确认意见（确认无误可空，驳回必填）…' : (isForceReturn ? '财务驳回原因（必填）…' : '审批意见（同意可空并写入轨迹，驳回必填）…')"
        @input="opinionErr = ''"
      >

      <div class="ml-auto flex flex-wrap items-center gap-2">
        <button
          v-for="act in secondaryActs"
          :key="act.k"
          type="button"
          class="btn"
          :class="{ primary: act.primary, danger: act.danger }"
          :disabled="busy"
          @click="onSecondaryAct(act.k)"
        >
          {{ act.t }}
        </button>

        <button
          v-if="hasInlineReject"
          type="button"
          class="btn danger"
          :disabled="busy"
          @click="onReject"
        >
          <Ban class="h-3.5 w-3.5" />{{ rejectBtnLabel }}
        </button>

        <button
          v-if="hasInlinePass"
          type="button"
          class="btn"
          :disabled="busy"
          @click="onPass(false)"
        >
          <Check class="h-3.5 w-3.5" />{{ passBtnLabel }}
        </button>

        <button
          v-if="!portal && hasInlinePass && hasNextApprovable"
          type="button"
          class="btn primary"
          :disabled="busy"
          @click="onPass(true)"
        >
          <Check class="h-3.5 w-3.5" />同意并审核下一条
          <span class="ml-0.5 font-mono text-[11px] opacity-80">⌘↵</span>
        </button>

        <button
          v-if="!showOpinionBar"
          type="button"
          class="btn"
          :disabled="busy"
          @click="attemptClose()"
        >
          <X class="h-3.5 w-3.5" />关闭
        </button>
      </div>
    </template>

    <template
      v-if="opinionErr || error || showOpinionBar"
      #footer-hint
    >
      <span
        v-if="opinionErr || error"
        class="font-semibold text-down"
      >{{ opinionErr || error }}</span>
      <span
        v-else-if="hasInlinePass"
        class="text-ink-3"
      >
        {{ portal ? '确认无误后自动流转至我方复核' : (nav ? (hasNextApprovable ? '快捷键：⌘↵ 同意并审核下一条 · ← / → 切换上下单 · Esc 关闭' : '快捷键：⌘↵ 同意 · ← / → 切换上下单 · Esc 关闭') : '快捷键：⌘↵ 同意 · Esc 关闭') }}
      </span>
      <span
        v-else-if="nav && !portal"
        class="text-ink-3"
      >
        快捷键：← / → 切换上下单 · Esc 关闭
      </span>
      <span
        v-if="isFinFinalPass"
        class="text-warn"
      >终审通过将转入「已结算」，点击后弹出二次确认</span>
      <span
        v-else-if="isForceReturn"
        class="text-warn"
      >已结算后驳回须全链重走，点击后弹出二次确认</span>
    </template>

    <template #extra>
      <ConfirmBox
        v-if="pendingSwitch"
        title="放弃未提交的审批意见？"
        consequence="切换单据后，当前输入的审批意见将清空。"
        cancel-text="留在当前单"
        ok-text="放弃并切换"
        @close="pendingSwitch = ''"
        @ok="confirmSwitch"
      />
    </template>
  </SettleWideModal>
</template>
