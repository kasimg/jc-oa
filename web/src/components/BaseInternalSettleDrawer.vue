<script setup lang="ts">
// 基地内部结算月单详情抽屉 (V459 ticket 05):
// - 展示「项目 × 基地 × 自然月」唯一月单状态（区分「未结算」与「已结算 0 元」）、总额与有效明细数
// - 逐条列出已挂载执行计价明细及当月任务日报原始量合计（无任务/日报显示 0 仍可录入）
// - 支持漏结追加、编辑更正（原因必填）、软删除（原因必填，末行删除保留月单与历史）及更正留痕查阅
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { History, Plus, Trash2, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import BaseInternalSettleLineDrawer from '@/components/BaseInternalSettleLineDrawer.vue'
import BaseInternalSettleLogsDrawer from '@/components/BaseInternalSettleLogsDrawer.vue'
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { effectiveText, moneyFormat, moneySum } from '@/biz/money'
import { useFormDirty } from '@/composables/useFormDirty'
import { usePager } from '@/composables/usePager'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  deleteInternalSettleLine,
  fetchInternalSettleDetail,
  internalSettleStatusBadge,
  type InternalSettleDetail,
  type InternalSettleLine,
  type InternalSettleMountedDetail,
} from '@/data/baseOperatingInternalSettle'
import { submitWithToast, toast } from '@/stores/toast'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  settlementId?: string
  projectCode?: string
  baseId?: string
  ym?: string
}>()

const emit = defineEmits<{ changed: [] }>()
const open = defineModel<boolean>('open', { default: false })

const loading = shallowRef(false)
const loadErr = shallowRef('')
const detail = ref<InternalSettleDetail | null>(null)
const seq = reqSeq()

const lineDrawerOpen = shallowRef(false)
const editingLine = shallowRef<InternalSettleLine | null>(null)
const prefillMounted = shallowRef<InternalSettleMountedDetail | null>(null)
const logsOpen = shallowRef(false)

const deleteOpen = shallowRef(false)
const deletingLine = shallowRef<InternalSettleLine | null>(null)
const deleteBusy = shallowRef(false)
const deleteErr = shallowRef('')
const deleteForm = reactive({ reason: '' })
const { isDirty: deleteDirty } = useFormDirty(deleteForm, deleteOpen)
useResetOnOpen(deleteOpen, () => {
  deleteForm.reason = ''
  deleteErr.value = ''
})

async function reload(): Promise<void> {
  if (!open.value) return
  if (!props.settlementId && (!props.projectCode || !props.baseId)) return
  loading.value = true
  loadErr.value = ''
  const my = seq.next()
  try {
    const next = await fetchInternalSettleDetail({
      settlementId: props.settlementId || undefined,
      projectCode: props.projectCode || undefined,
      baseId: props.baseId || undefined,
      ym: props.ym || undefined,
    })
    if (seq.isLatest(my)) detail.value = next
  } catch (e) {
    if (seq.isLatest(my)) {
      detail.value = null
      loadErr.value = e instanceof Error && e.message ? e.message : '读取内部结算月单失败'
    }
  }
  if (seq.isLatest(my)) loading.value = false
}

watch(
  [open, () => props.settlementId, () => props.projectCode, () => props.baseId, () => props.ym],
  ([isOpen]) => {
    if (isOpen) void reload()
  },
  { immediate: true },
)

const header = computed(() => detail.value?.header ?? null)
const mountedDetails = computed(() => detail.value?.mountedDetails ?? [])
const lines = computed(() => detail.value?.lines ?? [])
const logs = computed(() => detail.value?.logs ?? [])
const canEdit = computed(() => Boolean(detail.value?.canEdit))
const liveTotal = computed(() => moneySum(lines.value.map((l) => l.lineAmount)))
const { page: mountedPage, pageSize: mountedPageSize } = usePager(() => mountedDetails.value)
const { page: linePage, pageSize: linePageSize } = usePager(() => lines.value)

const mountedCols: OaCol<InternalSettleMountedDetail>[] = [
  { key: 'comboText', title: '执行计价明细', strong: true },
  {
    key: 'baseApPrice',
    title: '参考单价',
    num: true,
    width: 'w-[100px]',
    text: (r) => effectiveText(r.baseApPrice, '未定'),
  },
  { key: 'taskCount', title: '任务数', num: true, width: 'w-[76px]' },
  { key: 'refDailyQty', title: '当月日报参考量', num: true, width: 'w-[120px]', strong: true },
  { key: 'activeLineCount', title: '已录明细', num: true, width: 'w-[84px]' },
  {
    key: 'op',
    title: '操作',
    width: 'w-[110px]',
    type: 'actions',
    acts: () => (canEdit.value ? [{ k: 'add', t: '录入明细', icon: 'plus' }] : []),
  },
]

const lineCols = computed<OaCol<InternalSettleLine>[]>(() => [
  { key: 'comboText', title: '执行计价明细', strong: true },
  { key: 'refDailyQty', title: '日报参考量', num: true, width: 'w-[96px]', tdClass: 'text-ink-2' },
  { key: 'approvedQty', title: '核准完成量', num: true, width: 'w-[96px]' },
  {
    key: 'unitPrice',
    title: '结算单价',
    num: true,
    width: 'w-[100px]',
    text: (r) => effectiveText(r.unitPrice, '0.00'),
  },
  { key: 'coef', title: '系数', num: true, width: 'w-[68px]', text: (r) => `${r.coef}%` },
  {
    key: 'bonus',
    title: '奖惩',
    num: true,
    width: 'w-[86px]',
    text: (r) => moneyFormat(r.bonus),
  },
  {
    key: 'lineAmount',
    title: '入账金额',
    num: true,
    width: 'w-[110px]',
    strong: true,
    text: (r) => moneyFormat(r.lineAmount),
  },
  { key: 'remark', title: '备注', width: 'w-[130px]', text: (r) => r.remark || '—' },
  ...(canEdit.value
    ? [
        {
          key: 'op',
          title: '操作',
          width: 'w-[128px]',
          type: 'actions',
          acts: (): OaRowAct[] => [
            { k: 'edit', t: '更正', icon: 'pencil' },
            { k: 'del', t: '删除', icon: 'trash' },
          ],
        } as OaCol<InternalSettleLine>,
      ]
    : []),
])

function openAdd(mounted?: InternalSettleMountedDetail): void {
  editingLine.value = null
  prefillMounted.value = mounted ?? null
  lineDrawerOpen.value = true
}

function onMountedAct(row: InternalSettleMountedDetail): void {
  openAdd(row)
}

function onLineAct(row: InternalSettleLine, key: string): void {
  if (key === 'del') {
    deletingLine.value = row
    deleteOpen.value = true
    return
  }
  editingLine.value = row
  prefillMounted.value = null
  lineDrawerOpen.value = true
}

function onLineSaved(next: InternalSettleDetail): void {
  detail.value = next
  emit('changed')
}

async function confirmDelete(): Promise<void> {
  if (deleteBusy.value || !deletingLine.value) return
  if (!deleteForm.reason.trim()) {
    deleteErr.value = '请填写删除原因'
    toast(deleteErr.value, 'err')
    return
  }
  deleteErr.value = ''
  deleteBusy.value = true
  const box: { next?: InternalSettleDetail } = {}
  if (await submitWithToast(async () => {
    if (!deletingLine.value) return
    box.next = await deleteInternalSettleLine({
      lineId: deletingLine.value.id,
      reason: deleteForm.reason.trim(),
    })
  }, '已软删除内部结算明细')) {
    if (box.next) detail.value = box.next
    deleteOpen.value = false
    emit('changed')
  }
  deleteBusy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="lg"
    :title="header ? `基地内部结算 · ${header.projectName} × ${header.baseName}` : '基地内部结算月单'"
    @close="open = false"
  >
    <template
      v-if="header"
      #subtitle
    >
      归属月 {{ header.attributionMonth }} · 项目编号 {{ header.projectCode }} · 仅内部核算（不进入供应商门户、开票或对外付款）
    </template>

    <div class="mt-4 space-y-5">
      <Banner
        v-if="loadErr"
        tone="down"
      >
        {{ loadErr }}
      </Banner>

      <div
        v-if="header"
        class="flex flex-wrap items-center justify-between gap-3 rounded-[9px] border border-line bg-surface-2 px-4 py-3"
      >
        <div class="flex flex-wrap items-center gap-4 text-[13px]">
          <span :class="['badge', internalSettleStatusBadge(header.status)]">
            {{ header.statusText }}
          </span>
          <span class="text-ink-2">
            归属月 <b class="tabular-nums text-ink">{{ header.attributionMonth }}</b>
          </span>
          <span class="text-ink-2">
            有效明细 <b class="num text-ink">{{ header.activeLineCount }}</b> 条
          </span>
          <span class="text-ink-2">
            月单合计 <b class="num text-[15px] text-ink">{{ moneyFormat(liveTotal) }}</b> 元
          </span>
        </div>

        <div class="flex items-center gap-2">
          <button
            class="btn sm"
            @click="logsOpen = true"
          >
            <History class="h-3.5 w-3.5" /> 更正留痕 ({{ logs.length }})
          </button>
          <button
            v-if="canEdit && mountedDetails.length"
            class="btn primary sm"
            @click="openAdd()"
          >
            <Plus class="h-3.5 w-3.5" /> 追加明细
          </button>
        </div>
      </div>

      <div>
        <div class="mb-2 flex items-center justify-between">
          <h4 class="text-[13px] font-semibold text-ink">
            已挂载执行计价明细与当月日报参考量
          </h4>
          <span class="text-[12px] text-ink-3">
            参考量统计当月全部基地经营任务日报（含计绩效与不计绩效），无任务/日报显示 0 仍可录入
          </span>
        </div>
        <OaTable
          v-model:page="mountedPage"
          v-model:page-size="mountedPageSize"
          :cap="false"
          :cols="mountedCols"
          :rows="mountedDetails"
          :row-key="(r: InternalSettleMountedDetail) => r.detailId"
          empty-text="该项目尚未向本基地挂载执行计价明细"
          @act="onMountedAct"
        />
      </div>

      <div>
        <div class="mb-2 flex items-center justify-between">
          <h4 class="text-[13px] font-semibold text-ink">
            当月内部结算生效明细
          </h4>
          <span
            v-if="header?.status === 'UNSETTLED'"
            class="text-[12px] text-ink-3"
          >
            当前无有效明细（未结算）；软删除末行仍保留月单与更正留痕
          </span>
          <span
            v-else-if="header?.status === 'SETTLED_ZERO'"
            class="text-[12px] text-warn"
          >
            当前存在有效明细且入账合计为零（已结算 0 元）
          </span>
        </div>
        <OaTable
          v-model:page="linePage"
          v-model:page-size="linePageSize"
          :cap="false"
          :cols="lineCols"
          :rows="lines"
          :row-key="(r: InternalSettleLine) => r.id"
          empty-text="暂无生效内部结算明细"
          @act="onLineAct"
        />
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-between">
        <span class="text-[12px] text-ink-3">
          {{ loading ? '加载中…' : '金额按 OaMoneyUtils / web money.ts 单次 HALF_UP 取分' }}
        </span>
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-4 w-4" /> 关闭
        </button>
      </div>
    </template>

    <BaseInternalSettleLineDrawer
      v-if="header"
      v-model:open="lineDrawerOpen"
      :project-code="header.projectCode"
      :base-id="header.baseId"
      :attribution-month="header.attributionMonth"
      :mounted-details="mountedDetails"
      :edit-line="editingLine"
      :prefill-detail="prefillMounted"
      @saved="onLineSaved"
    />

    <BaseInternalSettleLogsDrawer
      v-if="header"
      v-model:open="logsOpen"
      :title-suffix="`${header.projectName} × ${header.baseName} (${header.attributionMonth})`"
      :logs="logs"
    />

    <Drawer
      :open="deleteOpen"
      size="sm"
      title="软删除内部结算明细"
      :dirty="deleteDirty"
      :busy="deleteBusy"
      @close="deleteOpen = false"
    >
      <div class="mt-3 space-y-3 text-[13px]">
        <p class="text-ink-2">
          删除后该明细不再计入月单总额，但月单主表与历次操作留痕将永久保留；若为最后一行，月单状态转为「未结算」。
        </p>
        <div
          v-if="deletingLine"
          class="rounded-[8px] border border-line bg-surface-2 px-3 py-2 text-[12.5px] text-ink-2"
        >
          <div>{{ deletingLine.comboText }}</div>
          <div class="mt-0.5 tabular-nums">
            核准量 {{ deletingLine.approvedQty }} · 入账 {{ moneyFormat(deletingLine.lineAmount) }} 元
          </div>
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
            删除原因<span class="text-down">*</span>
          </label>
          <OaTextarea
            v-model="deleteForm.reason"
            placeholder="请填写删除原因（必填，如：归属月份录错）"
          />
          <div
            v-if="deleteErr"
            class="mt-1 text-[12px] font-semibold text-down"
          >
            {{ deleteErr }}
          </div>
        </div>
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            :disabled="deleteBusy"
            @click="deleteOpen = false"
          >
            <X class="h-4 w-4" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="deleteBusy"
            @click="confirmDelete"
          >
            <Trash2 class="h-4 w-4" /> 确认删除
          </button>
        </div>
      </template>
    </Drawer>
  </Drawer>
</template>
