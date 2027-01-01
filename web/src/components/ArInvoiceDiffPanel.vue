<script setup lang="ts">
// 逐票结算开票差异面板 (ticket 07): 嵌入销项发票详情, 展示核对状态/异常处理进度/差额方向与金额、
// 差异说明、财务确认结果与不可变确认快照、差异历史; 提供重新核对/填写说明/财务确认入口。
// 差异口径: 关联客户结算含税合计 − 发票价税合计; 正数结算较高、负数开票较高; 逐票独立不互抵。
import { computed, ref, watch } from 'vue'
import { CheckCircle2, MessageSquareText, RefreshCw } from 'lucide-vue-next'
import ArDiffExplainModal from '@/components/ArDiffExplainModal.vue'
import ArDiffConfirmModal from '@/components/ArDiffConfirmModal.vue'
import type { Invoice } from '@/data/invoices'
import {
  readInvoiceDiff, recheckReconDiff,
  type ReconInvoiceDiff, type ReconSnapshot, type ReconDiffEvent,
} from '@/data/reconDiff'
import {
  reconCanAct, reconCheckClass, reconDiffAmountText, reconDiffSideClass, reconDiffSideText,
  reconHasConfirmed, reconProgressClass, reconProgressText,
} from '@/biz/reconcile'
import { timelineDocText, timelineSnapshotAmountViews } from '@/biz/bizTimeline'
import { reqSeq } from '@/utils/reqSeq'
import { moneyText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ invoice: Invoice | null, canExplain?: boolean, canConfirm?: boolean }>()

const row = ref<ReconInvoiceDiff | null>(null)
const loading = ref(false)
const loadErr = ref('')
const rechecking = ref(false)
const explainOpen = ref(false)
const confirmOpen = ref(false)
const seq = reqSeq()

const canRecheck = computed(() => Boolean(props.canExplain || props.canConfirm))
const invId = computed(() => props.invoice?.id ?? props.invoice?.no ?? '')
const watchKey = computed(() => {
  const inv = props.invoice
  if (!inv) return ''
  const links = (inv.links ?? []).map((l) => `${l.settleId}:${l.settleAmount}`).join(',')
  return `${inv.id ?? inv.no}|${inv.version ?? 1}|${inv.amount}|${inv.linkStatus ?? ''}|${links}`
})

interface SnapshotBasis {
  formula?: string
  compareRule?: string
  calcRuleVersion?: string
  moneyRuleVersion?: string
  linkedSettleCount?: number
}
interface SnapshotRelation {
  settleId?: string
  attributionMonth?: string
  startOn?: string
  endOn?: string
  linkAmount?: unknown
  settleAmount?: unknown
  settleVersion?: number | null
}
function basisOf(s: ReconSnapshot): SnapshotBasis {
  return s.basis && typeof s.basis === 'object' ? s.basis as SnapshotBasis : {}
}
function relationsOf(s: ReconSnapshot): SnapshotRelation[] {
  return Array.isArray(s.relations) ? s.relations as SnapshotRelation[] : []
}
function eventRoute(ev: ReconDiffEvent): string {
  const check = ev.fromCheckStatus === ev.toCheckStatus ? '' : `${ev.fromCheckStatus} → ${ev.toCheckStatus}`
  const prog = ev.fromProgressStatus === ev.toProgressStatus
    ? '' : `${ev.fromProgressStatus || '—'} → ${ev.toProgressStatus || '—'}`
  return [check, prog].filter(Boolean).join('；')
}

async function reload(): Promise<void> {
  const id = invId.value
  if (!id) {
    row.value = null
    return
  }
  const my = seq.next()
  loading.value = true
  loadErr.value = ''
  try {
    const got = await readInvoiceDiff(id)
    if (!seq.isLatest(my)) return
    row.value = got
  } catch (e) {
    if (seq.isLatest(my)) loadErr.value = e instanceof Error ? e.message : '读取结算开票差异失败'
  } finally {
    if (seq.isLatest(my)) loading.value = false
  }
}

async function doRecheck(): Promise<void> {
  const id = invId.value
  if (!id || rechecking.value) return
  rechecking.value = true
  const ok = await submitWithToast(async () => {
    const got = await recheckReconDiff(id)
    row.value = got
  }, '已按最新结算与发票依据重新核对')
  rechecking.value = false
  if (!ok) await reload()
}

function onExplainDone(next: ReconInvoiceDiff): void {
  row.value = next
}
function onConfirmDone(next: ReconInvoiceDiff): void {
  row.value = next
}

watch(watchKey, (key) => {
  if (!key) {
    row.value = null
    return
  }
  void reload()
}, { immediate: true })
</script>

<template>
  <section class="rounded-[10px] border border-line bg-panel p-4">
    <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
      <div class="text-[13px] font-bold text-ink">
        结算开票差异
      </div>
      <div
        v-if="canRecheck"
        class="flex flex-wrap gap-2"
      >
        <button
          class="btn"
          :disabled="loading || rechecking"
          @click="doRecheck"
        >
          <RefreshCw class="h-3.5 w-3.5" /> 重新核对
        </button>
        <button
          v-if="row && canExplain && reconCanAct(row)"
          class="btn"
          @click="explainOpen = true"
        >
          <MessageSquareText class="h-3.5 w-3.5" /> 填写说明
        </button>
        <button
          v-if="row && canConfirm && reconCanAct(row)"
          class="btn primary"
          @click="confirmOpen = true"
        >
          <CheckCircle2 class="h-3.5 w-3.5" /> 财务确认
        </button>
      </div>
    </div>

    <div
      v-if="loading && !row"
      class="text-ink-3"
    >
      正在读取结算开票差异…
    </div>
    <div
      v-else-if="loadErr"
      class="font-semibold text-down"
    >
      {{ loadErr }}
    </div>
    <div
      v-else-if="row"
      class="space-y-3"
    >
      <div class="flex flex-wrap items-center gap-2">
        <span
          class="rounded-full px-2.5 py-0.5 text-[12px] font-semibold"
          :class="reconCheckClass(row.checkStatus)"
        >{{ row.checkStatus }}</span>
        <span
          v-if="row.progressStatus"
          class="rounded-full px-2.5 py-0.5 text-[12px] font-semibold"
          :class="reconProgressClass(row.progressStatus)"
        >{{ reconProgressText(row.progressStatus) }}</span>
        <span
          class="text-[12px] font-semibold"
          :class="reconDiffSideClass(row)"
        >{{ reconDiffSideText(row) }}</span>
        <span class="text-ink-3">核对依据 v{{ row.basisVersion ?? 1 }}</span>
      </div>

      <div class="grid grid-cols-3 gap-x-4 gap-y-2 rounded-[8px] border border-line bg-panel-2 px-3 py-2.5">
        <div>
          <div class="text-[11.5px] text-ink-3">
            发票价税合计
          </div>
          <div class="font-semibold text-ink">
            {{ moneyText(row.invoiceAmount) }}
          </div>
        </div>
        <div>
          <div class="text-[11.5px] text-ink-3">
            关联客户结算含税合计
          </div>
          <div class="font-semibold text-ink">
            {{ moneyText(row.linkedAmount) }}
          </div>
        </div>
        <div>
          <div class="text-[11.5px] text-ink-3">
            结算开票差额
          </div>
          <div
            class="font-semibold"
            :class="reconDiffSideClass(row)"
          >
            {{ reconDiffAmountText(row) }}
          </div>
        </div>
      </div>

      <div
        v-if="row.explanation"
        class="rounded-[8px] border border-line bg-panel-2 px-3 py-2"
      >
        <div class="text-[11.5px] text-ink-3">
          差异说明 · {{ row.explainedBy || '—' }} {{ row.explainedAt || '' }}
        </div>
        <div class="mt-1 whitespace-pre-wrap text-ink-2">
          {{ row.explanation }}
        </div>
      </div>

      <div
        v-if="reconHasConfirmed(row) || row.snapshots.length"
        class="rounded-[8px] border border-line bg-panel-2 px-3 py-2"
      >
        <div class="font-semibold text-ink">
          财务确认
        </div>
        <div class="mt-1 text-ink-2">
          {{ row.confirmedBy || '—' }} {{ row.confirmedAt || '' }} · 确认结论 {{ row.confirmedConclusion || '—' }}
        </div>
        <div class="mt-0.5 text-ink-2">
          确认原因：{{ row.confirmedReason || '—' }}
          <span class="ml-2 text-ink-3">确认差额 {{ row.confirmedDiff ? moneyText(row.confirmedDiff) : '—' }}</span>
        </div>
      </div>

      <div
        v-for="(snap, si) in row.snapshots"
        :key="snap.trailId || si"
        class="rounded-[8px] border border-line bg-panel-2 px-3 py-2.5"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="font-semibold text-ink">
            确认快照 #{{ row.snapshots.length - si }}
          </div>
          <div class="text-[11.5px] text-ink-3">
            {{ snap.confirmedBy }} · {{ snap.confirmedAt }} · 规则 {{ snap.ruleVersion || '—' }}
          </div>
        </div>
        <div class="mt-1.5 text-ink-2">
          确认原因：{{ snap.reason || '—' }}；结论：{{ snap.conclusion || '—' }}；确认差额：{{ moneyText(snap.diff) }}
        </div>
        <div class="mt-1.5">
          <div class="text-[11.5px] font-semibold text-ink-3">
            原单据与版本
          </div>
          <div
            v-for="(d, di) in snap.documents"
            :key="`${d.docType}-${d.docId}-${di}`"
            class="text-ink-2"
          >
            {{ timelineDocText(d) }}
          </div>
        </div>
        <div
          v-if="relationsOf(snap).length"
          class="mt-1.5"
        >
          <div class="text-[11.5px] font-semibold text-ink-3">
            关联结算期
          </div>
          <div
            v-for="(rel, ri) in relationsOf(snap)"
            :key="`${rel.settleId}-${ri}`"
            class="text-ink-2"
          >
            结算 #{{ rel.settleId }} · {{ rel.attributionMonth || '—' }} 月
            {{ rel.startOn || '—' }} ~ {{ rel.endOn || '—' }} · 关联 {{ moneyText(String(rel.linkAmount ?? '')) }}
            · 结算 {{ moneyText(String(rel.settleAmount ?? '')) }}
            <span
              v-if="rel.settleVersion != null"
              class="text-ink-3"
            >（v{{ rel.settleVersion }}）</span>
          </div>
        </div>
        <div class="mt-1.5">
          <div class="text-[11.5px] font-semibold text-ink-3">
            计算依据
          </div>
          <div class="text-ink-2">
            {{ basisOf(snap).formula || '结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计' }}
          </div>
          <div class="text-ink-3">
            {{ basisOf(snap).compareRule || '逐票比对到分，零容差' }}
            <span v-if="basisOf(snap).calcRuleVersion">；核对规则 {{ basisOf(snap).calcRuleVersion }}</span>
            <span v-if="basisOf(snap).moneyRuleVersion">；金额规则 {{ basisOf(snap).moneyRuleVersion }}</span>
          </div>
        </div>
        <div class="mt-1.5 grid grid-cols-3 gap-x-3 gap-y-1">
          <div
            v-for="a in timelineSnapshotAmountViews(snap.amounts)"
            :key="a.key"
          >
            <span class="text-ink-3">{{ a.label }}：</span>{{ a.value }}
          </div>
        </div>
      </div>

      <div
        v-if="row.events.length"
        class="rounded-[8px] border border-line bg-panel-2 px-3 py-2"
      >
        <div class="font-semibold text-ink">
          差异历史
        </div>
        <div
          v-for="ev in row.events"
          :key="ev.id"
          class="mt-1.5 border-t border-line/60 pt-1.5 text-ink-2 first:border-t-0 first:pt-0"
        >
          <div>
            <span class="text-ink-3">{{ ev.at }} {{ ev.actorName || '系统' }}</span>
            · {{ ev.eventText || ev.eventType }}
            <span
              v-if="eventRoute(ev)"
              class="ml-1 text-ink-3"
            >{{ eventRoute(ev) }}</span>
            <span
              v-if="ev.basisVersion != null"
              class="ml-1 text-ink-3"
            >依据 v{{ ev.basisVersion }}</span>
          </div>
          <div
            v-if="ev.note"
            class="mt-0.5 text-ink-3"
          >
            {{ ev.note }}
          </div>
        </div>
      </div>
      <div
        v-if="row.checkStatus"
        class="text-[11.5px] text-ink-3"
      >
        确认仅固化对账结论与快照，不改账务、不核销应收、不解锁付款或流程；逐票差异不跨票互抵。
      </div>
    </div>

    <ArDiffExplainModal
      v-model:open="explainOpen"
      :diff="row"
      @done="onExplainDone"
    />
    <ArDiffConfirmModal
      v-model:open="confirmOpen"
      :diff="row"
      @done="onConfirmDone"
      @stale="reload"
    />
  </section>
</template>
