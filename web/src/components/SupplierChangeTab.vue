<script setup lang="ts">
// 供应商信息变更页签 (2026-10-14 自 views/supplier/index.vue 抽出, A4 巨页拆分; 2026-10-16 布局改版):
// 列表=table.tbl 六列行 (单号/提交人/提交时间/字段数/状态/入口, at 倒序不加分页);
// 行尾入口开详情抽屉 = 通用 Drawer 壳 (基础信息+字段变更表+ApprovalFlow 流转, 手写时间线已删),
// 审批动作在抽屉 footer (仅商务+待确认), 驳回仍走 F106 双形态弹窗收必填原因。
// pendingCount (页签角标/横幅/fillState 判据) 留父页 —— 同一公式两处现算, 数据同源 rec.changeReqs。
import { computed, ref, shallowRef, watch } from 'vue'
import { Ban, Check, Package, TriangleAlert, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaActiveFilterBar from '@/components/OaActiveFilterBar.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { REJECT_NOTE_FALLBACK, REJECT_REASON_MSG, dispVal, fieldLabel, reviewChangeReq, type ChangeReq, type Supplier } from '@/data/suppliers'
import { CHANGE_STATES } from '@/biz/state-texts.gen';
import { changeReqBadge } from '@/biz/supplier'
import type { ApprovalFlowNode } from '@/biz/flowView'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const props = defineProps<{ rec: Supplier, isSupplier: boolean }>()
const emit = defineEmits<{ changed: [] }>()
// P2 按钮闸 (刀5-F4): 商务确认/驳回=supplier.edit (POST /api/supplier/change-review)。双形态: 本组件
// 随主站供应商详情页被门户复用而门户 main.ts 未装 pinia, supplier 形态 auth 恒 undefined (canReview
// 已先拦 isSupplier, 归属轨不闸); canReview 短路在前, auth 判定只对商务侧生效。
const auth = props.isSupplier ? undefined : useAuthStore()

const reqs = computed(() => [...props.rec.changeReqs].sort((a, b) => b.at.localeCompare(a.at)))

/** 商务+待确认 = 抽屉 footer 出审批钮、行尾入口文案「审批」; 供应商与已办单只读看详情 */
function canReview(q: ChangeReq): boolean {
  return !props.isSupplier && q.state === CHANGE_STATES.pending
}

/** 供应商形态状态词面: 待商务确认 → 待我方确认 (内部态与后端投影词两轨同出口) */
function dispState(s: string): string {
  return props.isSupplier && s === CHANGE_STATES.pending ? '待我方确认' : s
}
/** 色档查表键: 供应商词「待我方确认」反归内部态, 徽标单源仍吃 biz/supplier changeReqBadge */
function stateKey(s: string): string {
  return props.isSupplier && s === '待我方确认' ? CHANGE_STATES.pending : s
}

function entryText(q: ChangeReq): string {
  return canReview(q) ? '审批' : '详情'
}

// ──── 列表 (OaTable 刀3批2: 行尾入口收编 actions (审批 primary / 详情); 原无分页迁后带统一分页;
// 状态徽标色档吃 biz/supplier changeReqBadge 单源。详情抽屉内「字段变更」表 OaTable (刀4 maxHeight 模式) ────
const rqPage = shallowRef(1)
const rqSize = shallowRef(20)
const reqTableRef = ref<{ openColFilter?: (key: string, el?: HTMLElement) => void } | null>(null)
const reqCols: OaCol<ChangeReq>[] = [
  { key: 'id', title: '单号', num: true, strong: true, filterType: 'text' },
  { key: 'by', title: '提交人', filterType: 'enum' },
  { key: 'at', title: '提交时间', num: true, filterType: 'date', filterValue: (q) => q.at || '', sortValue: (q) => q.at || '', tdClass: 'text-ink-3' },
  { key: 'fields', title: '字段数', num: true, filterType: 'num', filterValue: (q) => q.fields.length, sortValue: (q) => q.fields.length, text: (q) => String(q.fields.length) },
  { key: 'state', title: '状态', filterType: 'enum', filterValue: (q) => dispState(q.state), text: (q) => dispState(q.state) },
  {
    key: 'op',
    title: '操作',
    width: 'w-[90px]',
    type: 'actions',
    acts: (q) => [{ k: 'open', t: entryText(q), icon: 'eye', primary: canReview(q) }],
  },
]
const {
  colFilters: reqColFilters,
  sort: reqSort,
  filteredRows: reqFiltered,
  conflictCols: reqConflicts,
  facetLoader: reqFacetLoader,
  filterEpoch: reqEpoch,
  clearColFilters: clearReqFilters,
} = useTableHeaderFilter(() => reqs.value, () => reqCols)

function removeReqFilter(key: string): void {
  const next = { ...reqColFilters.value }
  delete next[key]
  reqColFilters.value = next
}
function onReqAct(q: ChangeReq, k: string): void {
  if (k === 'open') openDetail(q)
}

// —— 详情抽屉: 整行不绑点击 (免误触), 入口只走行尾按钮 —— //
const detailOpen = ref(false)
const cur = ref<ChangeReq | null>(null)

function openDetail(q: ChangeReq): void {
  cur.value = q
  detailOpen.value = true
}

const detailTitle = computed(() => (cur.value ? `变更申请 ${cur.value.id}` : '变更申请'))

// ──── 抽屉内「字段变更」表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带
// 统一分页 (批2 详情子表先例); 行集随 cur 换单, 换单回第一页; 原表无空态行, 迁后得壳标准空态词面 ────
type ChangeField = ChangeReq['fields'][number]
const fieldPage = shallowRef(1)
const fieldPageSize = shallowRef(20)
watch(cur, () => { fieldPage.value = 1 })
const fieldCols: OaCol<ChangeField>[] = [
  { key: 'field', title: '字段', strong: true, text: (f) => fieldLabel(f) },
  { key: 'from', title: '原值', tdClass: 'text-ink-3', text: (f) => dispVal(f.k, f.from) },
  { key: 'to', title: '新值', strong: true, text: (f) => dispVal(f.k, f.to) },
]

/** 两节点流转喂 ApprovalFlow 统一渲染: 供应商发起恒 done; 确认节点 待确认=cur / 已生效=done / 已驳回=no+原因进 note；
 *  供应商形态节点/角色/操作人换我方词面，且不输出内部审批人账号 */
const flow = computed<ApprovalFlowNode[]>(() => {
  const q = cur.value
  if (!q) return []
  const reviewed = q.state !== CHANGE_STATES.pending
  const st = reviewed ? (q.state === CHANGE_STATES.active ? 'done' : 'no') : 'cur'
  const note = q.state === CHANGE_STATES.rejected ? q.rejectNote || REJECT_NOTE_FALLBACK : undefined
  if (props.isSupplier) {
    return [
      { n: '供应商发起', kind: '业务', role: '供应商', who: q.by, at: q.at, st: 'done' },
      { n: '我方确认', kind: '业务', role: '我方', st, at: reviewed ? q.reviewedAt : undefined, note },
    ]
  }
  return [
    { n: '供应商发起', kind: '业务', role: '供应商', who: q.by, at: q.at, st: 'done' },
    {
      n: '商务确认',
      kind: '业务',
      role: '商务',
      st,
      who: reviewed ? q.reviewedBy : undefined,
      acct: reviewed ? q.reviewedByAcct || undefined : undefined,
      at: reviewed ? q.reviewedAt : undefined,
      note,
    },
  ]
})

/**
 * 变更申请的动作弹窗 (F106 双形态)。SRC 那一个 Modal 在 req 那一支按 ok 分两样：标题、
 * 确认钮、danger 各一套，且**驳回要收一句原因**。原来这页 confirm 走弹窗、reject 点一下就生效
 * = 商务可以驳得无声无息，供应商侧只看到一个「已驳回」而不知道该改什么。
 */
const reqAct = ref<{ q: ChangeReq, ok: boolean } | null>(null)
const reqReason = ref('')
const reqBusy = ref(false)
const reqErr = ref('')
const { isDirty: rejectDirty } = useFormDirty(
  () => ({ reqReason: reqReason.value }),
  () => !!(reqAct.value && !reqAct.value.ok),
)

function openReqAct(q: ChangeReq, ok: boolean): void {
  reqAct.value = { q, ok }
  reqReason.value = ''
  reqErr.value = ''
}

// 标题与确认钮逐字照 SRC SupplierDetail.vue:725-733 的 req 两支
const reqActTitle = computed(() => (reqAct.value?.ok ? '确认变更并更新主档？' : '驳回这次变更？'))
const reqActOkText = computed(() => (reqAct.value?.ok ? '确认并生效' : '驳回'))

async function runReqAct(): Promise<void> {
  const s = props.rec
  const act = reqAct.value
  if (!act || reqBusy.value) return
  reqErr.value = ''
  // 必填先在弹窗里判掉，红字落在同一层：关窗把话留在页头错误条里，人以为已经驳过了
  if (!act.ok && !reqReason.value.trim()) {
    reqErr.value = REJECT_REASON_MSG
    toast(REJECT_REASON_MSG, 'err')
    return
  }
  reqBusy.value = true
  try {
    await reviewChangeReq(s.id, act.q.id, act.ok ? 'confirm' : 'reject', reqReason.value)
    reqAct.value = null
    detailOpen.value = false // 审批完成同关抽屉 (列表/角标由父页 syncRec 刷)
    toast(act.ok ? '变更已确认并更新主档' : '变更已驳回')
    emit('changed') // 写成功后父页 syncRec 重 find 当前行 (mock 同对象 / API 轨已换行)
  } catch (e) {
    reqErr.value = e instanceof Error ? e.message : String(e)
    toast(reqErr.value, 'err')
  } finally {
    reqBusy.value = false
  }
}
</script>

<template>
  <div class="card mt-4 px-[18px] py-4">
    <div class="flex flex-wrap items-center justify-between gap-2">
      <div class="text-[15px] font-bold">
        信息变更申请
      </div>
      <OaActiveFilterBar
        :cols="reqCols as OaCol<unknown>[]"
        :col-filters="reqColFilters"
        :conflict-cols="reqConflicts"
        @open="(k, el) => reqTableRef?.openColFilter?.(k, el)"
        @remove="removeReqFilter"
        @clear-all="clearReqFilters"
      />
    </div>

    <OaTable
      ref="reqTableRef"
      v-model:page="rqPage"
      v-model:page-size="rqSize"
      v-model:col-filters="reqColFilters"
      v-model:sort="reqSort"
      header-filter
      :show-inline-filter-bar="false"
      class="mt-3"
      :cols="reqCols"
      :rows="reqFiltered"
      :facet-loader="reqFacetLoader"
      :conflict-cols="reqConflicts"
      :filter-epoch="reqEpoch"
      :row-key="(q: ChangeReq) => q.id"
      empty-text="还没有变更申请"
      @act="onReqAct"
      @clear-all="clearReqFilters"
    >
      <template #cell-state="{ row }">
        <span :class="changeReqBadge(stateKey(row.state))">{{ dispState(row.state) }}</span>
      </template>
      <template #empty>
        <div class="mx-auto grid h-12 w-12 place-items-center rounded-[12px] bg-accent-soft">
          <Package class="h-6 w-6 text-accent" />
        </div>
        <div class="mt-3 text-[13.5px] font-bold">
          还没有变更申请
        </div>
        <div class="mt-1.5 text-[12.5px] text-ink-3">
          由供应商在门户主档页发起
        </div>
      </template>
    </OaTable>
  </div>

  <!-- 详情抽屉 (通用壳, 遮罩不关是仓契约); 供应商可开但只读: footer 只在商务+待确认时才有这层。
       @close 必须挂: 壳的 × 只 emit('close'), v-model:open 只接 update:open —— 漏挂 = × 死钮,
       已生效单无 footer、抽屉永远关不掉 (2026-10-19 走查实撞) -->
  <Drawer
    v-model:open="detailOpen"
    :title="detailTitle"
    @close="detailOpen = false"
  >
    <div
      v-if="cur"
      class="pb-2"
    >
      <div class="divide-y divide-line rounded-[9px] border border-line">
        <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
          <span class="text-ink-3">供应商</span>
          <span class="font-semibold text-ink">{{ rec.name }}</span>
        </div>
        <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
          <span class="text-ink-3">单号</span>
          <span class="num font-semibold text-ink">{{ cur.id }}</span>
        </div>
        <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
          <span class="text-ink-3">状态</span>
          <span :class="changeReqBadge(stateKey(cur.state))">{{ dispState(cur.state) }}</span>
        </div>
        <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
          <span class="text-ink-3">提交人</span>
          <span class="text-ink">{{ cur.by }}</span>
        </div>
        <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
          <span class="text-ink-3">提交时间</span>
          <span class="num text-ink">{{ cur.at }}</span>
        </div>
        <template v-if="cur.reviewedBy">
          <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
            <span class="text-ink-3">审批人</span>
            <span class="text-ink">{{ isSupplier ? '我方' : cur.reviewedBy }}</span>
          </div>
          <div class="flex items-center justify-between px-4 py-[9px] text-[13px]">
            <span class="text-ink-3">审批时间</span>
            <span class="num text-ink">{{ cur.reviewedAt }}</span>
          </div>
        </template>
        <div
          v-if="cur.state === CHANGE_STATES.rejected"
          class="flex items-start justify-between gap-6 px-4 py-[9px] text-[13px]"
        >
          <span class="shrink-0 text-ink-3">驳回原因</span>
          <span class="text-right font-semibold text-down">{{ cur.rejectNote || REJECT_NOTE_FALLBACK }}</span>
        </div>
      </div>

      <!-- 商务审核可见的收款账户警示 (异名收款 / 跨供应商同卡; 供应商端恒空不下发) -->
      <div
        v-if="!isSupplier && cur.accountWarnings?.length"
        class="mt-4 rounded-[10px] border border-down/30 bg-down-soft px-4 py-3 text-[12.5px] leading-[1.7] text-down"
      >
        <div class="flex items-center gap-1.5 font-semibold">
          <TriangleAlert class="h-4 w-4 shrink-0" /> 收款账户风险提醒（请商务复核确认）
        </div>
        <ul class="mt-1 list-disc space-y-0.5 pl-5">
          <li
            v-for="(w, wi) in cur.accountWarnings"
            :key="wi"
          >
            {{ w }}
          </li>
        </ul>
      </div>

      <div class="mt-5 text-[12.5px] font-semibold text-ink-2">
        字段变更（{{ cur.fields.length }} 个）
      </div>
      <OaTable
        v-model:page="fieldPage"
        v-model:page-size="fieldPageSize"
        :cap="false"
        class="mt-2"
        :cols="fieldCols"
        :rows="cur.fields"
        empty-text="这单没有字段明细"
      />

      <div class="mt-5 text-[12.5px] font-semibold text-ink-2">
        流程流转
      </div>
      <div class="mt-3">
        <ApprovalFlow :flow="flow" />
      </div>
    </div>

    <!-- 审批钮只对 商务(持 supplier.edit)+待确认 出现: 供应商 (isSupplier) 开抽屉没有 footer 这层 -->
    <template
      v-if="cur && canReview(cur) && auth?.hasPoint(PT['supplier.edit'])"
      #footer
    >
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="openReqAct(cur, false)"
        >
          <Ban class="h-3.5 w-3.5" /> 驳回
        </button>
        <button
          class="btn primary"
          @click="openReqAct(cur, true)"
        >
          <Check class="h-3.5 w-3.5" /> 通过
        </button>
      </div>
    </template>
  </Drawer>

  <!-- 变更申请动作 (F106 双形态): 确认支纯确认仍走 ConfirmBox; 驳回支收必填原因 = 有输入 →
       Drawer sm (2026-11-16 表单弹窗原则: 有输入一律侧边; 标题·后果句·按钮文案与校验语义 1:1) -->
  <ConfirmBox
    v-if="reqAct && reqAct.ok"
    :title="reqActTitle"
    :ok-text="reqActOkText"
    cancel-text="取消"
    ok-variant="primary"
    :busy="reqBusy"
    @close="reqAct = null"
    @ok="runReqAct"
  >
    <div class="mt-3 rounded-[10px] bg-accent-soft px-4 py-3 text-[13px] leading-[1.7] text-ink-2">
      确认后 <b class="text-ink">{{ reqAct.q.fields.length }}</b> 个字段会<b class="text-ink">直接写入主档</b>。
    </div>
    <div
      v-if="reqErr"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ reqErr }}
    </div>
  </ConfirmBox>

  <Drawer
    v-if="reqAct && !reqAct.ok"
    :open="true"
    size="sm"
    :title="reqActTitle"
    :dirty="rejectDirty"
    :busy="reqBusy"
    @close="reqAct = null"
  >
    <OaModalCard>
      <div class="rounded-[10px] bg-warn-soft px-4 py-3 text-[13px] leading-[1.7] text-ink-2">
        驳回后主档保持不变。
      </div>
      <OaFormField
        class="mt-4"
        label="驳回原因"
        required
        :error="reqErr"
      >
        <OaTextarea
          v-model="reqReason"
          maxlength="500"
          placeholder="如：营业执照已过期，请补一季度新的材料"
          @input="reqErr = ''"
        />
      </OaFormField>
    </OaModalCard>
    <template #footer-hint>
      <span
        v-if="reqErr"
        class="text-[12.5px] font-semibold text-down"
      >{{ reqErr }}</span>
    </template>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="reqAct = null"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn danger"
          :disabled="reqBusy"
          @click="runReqAct"
        >
          {{ reqActOkText }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
