<script setup lang="ts">
// 内部结算页（08 号工单 / ADR 0015 & ADR 0031）：
// - 左侧可收起 BasePortalFilterRail 统一承载自然月、状态、关键词筛选
// - 顶栏 #bp-topbar-page-actions 放置「新建内部结算单」Preset 1 居中白卡弹窗
// - 内容区复用 BasePortalGrid 公共网格（底部合计行 + 纯底色无胶囊）
// - 按「项目 × 基地 × 自然月」归入同一月单，带出当月经产量审批通过的参考完成量
// - 严格区分「基地核准量」与「个人超量值」，保存即计入基地收入与项目内部基地成本，不进外部开票/付款池
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { Plus, Trash2 } from 'lucide-vue-next'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import { activeBaseId, portalContext } from '../../context'
import type {
  InternalSettleDetail,
  InternalSettleMountedDetail,
  InternalSettleStatus,
} from '@/data/baseOperatingInternalSettle'
import {
  deletePortalInternalSettleLine,
  loadApprovedYieldRefs,
  loadPortalInternalSettleDetail,
  loadPortalInternalSettleHeaders,
  loadPortalInternalSettleOptions,
  mapDetailLinesToGridRows,
  savePortalInternalSettleLine,
} from './internalSettleApi'
import {
  INTERNAL_SETTLE_STATUS_LABELS,
  buildInternalSettleHeaderColumns,
  buildInternalSettleLineColumns,
  calcInternalSettleLineAmount,
  filterInternalSettleHeaders,
  mergeApprovedYieldRef,
  validateInternalSettleForm,
  type ApprovedYieldRefRow,
  type InternalSettleFilterState,
  type InternalSettleGridHeaderRow,
  type InternalSettleGridLineRow,
} from './internalSettleModel'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { toast } from '@/stores/toast'

function currentYmString(): string {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  return `${y}-${m}`
}

const currentYm = currentYmString()
const topbarMounted = ref(false)
const loading = ref(false)
const detailLoading = ref(false)
const submitting = ref(false)
const errorMessage = ref('')

const headers = ref<InternalSettleGridHeaderRow[]>([])
const approvedRefs = ref<ApprovedYieldRefRow[]>([])
const projects = ref<{ id: string; code: string; name: string }[]>([])
const mountedDetails = ref<InternalSettleMountedDetail[]>([])

const activeDetail = ref<InternalSettleDetail | null>(null)
const detailModalOpen = ref(false)

const filter = reactive<InternalSettleFilterState>({
  baseId: '',
  ym: currentYm,
  status: 'all',
  keyword: '',
})

const lineForm = reactive({
  lineId: '',
  projectCode: '',
  attributionMonth: currentYm,
  pricingDetailId: '',
  approvedQty: '0',
  unitPrice: '0.00',
  coef: 100,
  bonus: '0.00',
  remark: '',
  reason: '',
})
const formErrors = ref<string[]>([])
const deleteModalLine = ref<InternalSettleGridLineRow | null>(null)
const deleteReason = ref('')
const deleteError = ref('')

const deleteModalOpen = computed(() => deleteModalLine.value !== null)
const detailDirty = useFormDirty(lineForm, detailModalOpen)
const deleteDirty = useFormDirty(deleteReason, deleteModalOpen)
useResetOnOpen(detailModalOpen, resetModalForm)
useResetOnOpen(deleteModalOpen, () => {
  deleteReason.value = ''
  deleteError.value = ''
})

const currentBaseName = computed(() => {
  const hit = portalContext.value?.bases.find((b) => b.id === activeBaseId.value)
  return hit?.baseName ?? ''
})

const headerColumns = computed(() => buildInternalSettleHeaderColumns())
const lineColumns = computed(() => buildInternalSettleLineColumns())

const filteredHeaders = computed(() =>
  filterInternalSettleHeaders(headers.value, {
    ...filter,
    baseId: activeBaseId.value,
  }),
)

const activeFilterCount = computed(() => {
  let count = 0
  if (filter.ym && filter.ym !== currentYm) count += 1
  if (filter.status !== 'all') count += 1
  if (filter.keyword.trim()) count += 1
  return count
})

const detailLines = computed<InternalSettleGridLineRow[]>(() => {
  if (!activeDetail.value) return []
  return mergeApprovedYieldRef(mapDetailLinesToGridRows(activeDetail.value), approvedRefs.value)
})

const previewLineAmount = computed(() =>
  calcInternalSettleLineAmount({
    approvedQty: lineForm.approvedQty,
    unitPrice: lineForm.unitPrice,
    coef: Number(lineForm.coef),
    bonus: lineForm.bonus,
  }),
)

const selectedMountedRefQty = computed(() => {
  if (!lineForm.pricingDetailId) return 0
  const hit = approvedRefs.value.find(
    (r) => r.pricingDetailId === lineForm.pricingDetailId && r.ym === lineForm.attributionMonth,
  )
  if (hit) return hit.approvedYieldQty
  const mounted = mountedDetails.value.find((m) => m.detailId === lineForm.pricingDetailId)
  return mounted ? Number(mounted.refDailyQty || 0) : 0
})

function clearFilters(): void {
  filter.ym = currentYm
  filter.status = 'all'
  filter.keyword = ''
}

async function reloadList(): Promise<void> {
  if (!activeBaseId.value) {
    headers.value = []
    return
  }
  loading.value = true
  errorMessage.value = ''
  try {
    const [listRows, refRows, opts] = await Promise.all([
      loadPortalInternalSettleHeaders({
        baseId: activeBaseId.value,
        ym: filter.ym,
        status: filter.status,
        kw: filter.keyword,
      }),
      loadApprovedYieldRefs({
        baseId: activeBaseId.value,
        ym: filter.ym || currentYm,
      }).catch(() => [] as ApprovedYieldRefRow[]),
      loadPortalInternalSettleOptions({
        baseId: activeBaseId.value,
        ym: filter.ym || currentYm,
      }).catch(() => ({ projects: [], bases: [], mountedDetails: [] })),
    ])
    const refByProject = new Map<string, number>()
    for (const ref of refRows) {
      refByProject.set(ref.projectId, (refByProject.get(ref.projectId) ?? 0) + ref.approvedYieldQty)
    }
    headers.value = listRows.map((row) => ({
      ...row,
      approvedYieldRefTotal: refByProject.get(row.projectId) ?? row.approvedYieldRefTotal,
    }))
    approvedRefs.value = refRows
    projects.value = opts.projects
    mountedDetails.value = opts.mountedDetails
  } catch (err) {
    headers.value = []
    errorMessage.value = err instanceof Error ? err.message : '加载内部结算月单失败'
  } finally {
    loading.value = false
  }
}

async function openCreateModal(): Promise<void> {
  if (!activeBaseId.value) {
    errorMessage.value = '请先选择基地'
    return
  }
  const initialProject = projects.value[0]?.code ?? ''
  const initialYm = filter.ym || currentYm
  activeDetail.value = null
  detailModalOpen.value = true
  if (initialProject) {
    await loadModalDetail(initialProject, initialYm)
  }
}

async function loadModalDetail(projectCode: string, ym: string, settlementId?: string): Promise<void> {
  if (!activeBaseId.value || (!settlementId && !projectCode)) return
  detailLoading.value = true
  try {
    const [detail, refs] = await Promise.all([
      loadPortalInternalSettleDetail({
        baseId: activeBaseId.value,
        settlementId,
        projectCode,
        ym,
      }),
      loadApprovedYieldRefs({
        baseId: activeBaseId.value,
        ym,
      }).catch(() => [] as ApprovedYieldRefRow[]),
    ])
    activeDetail.value = detail
    approvedRefs.value = refs
    mountedDetails.value = detail.mountedDetails ?? []
    detailDirty.refill(() => {
      lineForm.projectCode = detail.header.projectCode
      lineForm.attributionMonth = detail.header.attributionMonth
      if (!lineForm.pricingDetailId && mountedDetails.value[0]) {
        onSelectMountedDetail(mountedDetails.value[0].detailId)
      }
    })
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : '加载内部结算月单详情失败'
  } finally {
    detailLoading.value = false
  }
}

function onRowCellClick(payload: { row: InternalSettleGridHeaderRow }): void {
  detailModalOpen.value = true
  void loadModalDetail(
    payload.row.projectCode,
    payload.row.attributionMonth,
    payload.row.id ?? undefined,
  )
}

function onSelectMountedDetail(detailId: string): void {
  lineForm.pricingDetailId = detailId
  const hit = mountedDetails.value.find((m) => m.detailId === detailId)
  if (hit && !lineForm.lineId) {
    lineForm.unitPrice = hit.baseApPrice || '0.00'
  }
}

function startEditLine(row: InternalSettleGridLineRow): void {
  formErrors.value = []
  lineForm.lineId = row.id
  lineForm.projectCode = row.projectCode
  lineForm.attributionMonth = row.attributionMonth
  lineForm.pricingDetailId = row.pricingDetailId
  lineForm.approvedQty = String(row.approvedQty)
  lineForm.unitPrice = row.unitPrice
  lineForm.coef = row.coef
  lineForm.bonus = row.bonus
  lineForm.remark = row.remark
  lineForm.reason = ''
}

function resetModalForm(): void {
  formErrors.value = []
  Object.assign(lineForm, {
    lineId: '',
    projectCode: '',
    attributionMonth: currentYm,
    pricingDetailId: '',
    approvedQty: '0',
    unitPrice: '0.00',
    coef: 100,
    bonus: '0.00',
    remark: '',
    reason: '',
  })
}

function resetLineForm(): void {
  formErrors.value = []
  lineForm.lineId = ''
  lineForm.approvedQty = '0'
  lineForm.coef = 100
  lineForm.bonus = '0.00'
  lineForm.remark = ''
  lineForm.reason = ''
}

async function submitLine(): Promise<void> {
  if (submitting.value) return
  const errors = validateInternalSettleForm(
    {
      lineId: lineForm.lineId || undefined,
      baseId: activeBaseId.value,
      currentBaseId: activeBaseId.value,
      projectCode: lineForm.projectCode,
      attributionMonth: lineForm.attributionMonth,
      pricingDetailId: lineForm.pricingDetailId,
      approvedQty: lineForm.approvedQty,
      unitPrice: lineForm.unitPrice,
      coef: Number(lineForm.coef),
      bonus: lineForm.bonus,
      reason: lineForm.reason,
      externalInvoice: false,
      externalPayment: false,
    },
    currentYm,
  )
  formErrors.value = errors
  if (errors.length > 0) return

  submitting.value = true
  errorMessage.value = ''
  try {
    const saved = await savePortalInternalSettleLine({
      lineId: lineForm.lineId || undefined,
      baseId: activeBaseId.value,
      projectCode: lineForm.projectCode,
      attributionMonth: lineForm.attributionMonth,
      pricingDetailId: lineForm.pricingDetailId,
      approvedQty: lineForm.approvedQty,
      unitPrice: lineForm.unitPrice,
      coef: Number(lineForm.coef),
      bonus: lineForm.bonus,
      remark: lineForm.remark,
      reason: lineForm.reason,
      externalInvoice: false,
      externalPayment: false,
    })
    activeDetail.value = saved
    toast('已保存内部结算明细并计入内部基地成本（不进外部开票/付款池）')
    resetLineForm()
    await reloadList()
  } catch (err) {
    toast(err instanceof Error ? err.message : '保存内部结算明细失败', 'err')
  } finally {
    submitting.value = false
  }
}

function openDeleteModal(row: InternalSettleGridLineRow): void {
  deleteModalLine.value = row
}

async function confirmDeleteLine(): Promise<void> {
  if (!deleteModalLine.value || submitting.value) return
  if (!deleteReason.value.trim()) {
    deleteError.value = '请填写删除原因'
    return
  }
  submitting.value = true
  deleteError.value = ''
  try {
    const saved = await deletePortalInternalSettleLine({
      baseId: activeBaseId.value,
      lineId: deleteModalLine.value.id,
      reason: deleteReason.value.trim(),
    })
    activeDetail.value = saved
    deleteModalLine.value = null
    toast('已软删除内部结算明细并保留月单历史')
    await reloadList()
  } catch (err) {
    toast(err instanceof Error ? err.message : '删除内部结算明细失败', 'err')
  } finally {
    submitting.value = false
  }
}

function onGlobalRefresh(): void {
  void reloadList()
}

watch(
  () => [activeBaseId.value, filter.ym],
  () => {
    filter.baseId = activeBaseId.value
    if (activeBaseId.value) void reloadList()
  },
  { immediate: true },
)

onMounted(() => {
  topbarMounted.value = true
  window.addEventListener('base-portal:refresh', onGlobalRefresh)
})

onBeforeUnmount(() => {
  window.removeEventListener('base-portal:refresh', onGlobalRefresh)
})
</script>

<template>
  <div class="flex h-full min-h-0 w-full overflow-hidden">
    <Teleport
      v-if="topbarMounted"
      to="#bp-topbar-page-actions"
    >
      <button
        type="button"
        class="inline-flex h-8 items-center gap-1.5 rounded-md bg-accent px-3 text-[12.5px] font-medium text-white hover:opacity-90 disabled:opacity-50"
        :disabled="!activeBaseId"
        @click="openCreateModal"
      >
        <Plus class="h-3.5 w-3.5" />
        <span>新建/编辑内部结算单</span>
      </button>
    </Teleport>

    <BasePortalFilterRail
      title="内部结算筛选"
      :active-count="activeFilterCount"
      @clear="clearFilters"
    >
      <div class="border-b border-line p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          自然月
        </div>
        <OaDateField
          v-model="filter.ym"
          kind="month"
          class="h-9 w-full"
        />
      </div>

      <div class="border-b border-line p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          关键词
        </div>
        <input
          v-model="filter.keyword"
          type="text"
          placeholder="项目编码 / 项目名称"
          class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 text-[12px] text-ink outline-none focus:border-accent"
        >
      </div>

      <div class="p-2.5">
        <div class="mb-1.5 px-0.5 text-[11.5px] font-semibold text-ink-3">
          结算状态
        </div>
        <div class="flex flex-col gap-1">
          <button
            v-for="opt in ([
              { v: 'all', t: '全部' },
              { v: 'SETTLED', t: INTERNAL_SETTLE_STATUS_LABELS.SETTLED },
              { v: 'SETTLED_ZERO', t: INTERNAL_SETTLE_STATUS_LABELS.SETTLED_ZERO },
              { v: 'UNSETTLED', t: INTERNAL_SETTLE_STATUS_LABELS.UNSETTLED },
            ] as const)"
            :key="opt.v"
            type="button"
            class="flex w-full items-center justify-between rounded-md px-2 py-1 text-left text-[12px]"
            :class="
              filter.status === opt.v
                ? 'bg-accent-soft font-semibold text-accent'
                : 'text-ink-2 hover:bg-panel-2 hover:text-ink'
            "
            @click="filter.status = opt.v as ('all' | InternalSettleStatus)"
          >
            <span>{{ opt.t }}</span>
          </button>
        </div>
      </div>
    </BasePortalFilterRail>

    <section class="flex min-w-0 flex-1 flex-col gap-2.5 overflow-hidden p-3.5">
      <div class="flex items-center justify-between">
        <div>
          <h1 class="text-[15px] font-semibold text-ink">
            内部结算
            <span
              v-if="currentBaseName"
              class="ml-1.5 text-[12.5px] font-normal text-ink-3"
            >
              · {{ currentBaseName }}
            </span>
          </h1>
          <p class="text-[11.5px] text-ink-3">
            按「项目 × 基地 × 自然月」归入同一月单；参考量取当月经产量审批通过的基地完成量，严格区分核准量与个人超量值；保存即计入基地收入与内部基地成本，不进入外部开票与对外付款池。
          </p>
        </div>
        <div class="font-mono text-[12px] text-ink-3">
          共 {{ filteredHeaders.length }} 张月单
        </div>
      </div>

      <div
        v-if="errorMessage"
        class="rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
      >
        {{ errorMessage }}
      </div>

      <BasePortalGrid
        :columns="headerColumns"
        :rows="filteredHeaders"
        :row-key="(row) => `${row.projectId}-${row.baseId}-${row.attributionMonth}`"
        :loading="loading"
        show-footer
        empty-text="当前筛选条件下暂无内部结算月单"
        class="min-h-0 flex-1"
        @cell-click="onRowCellClick"
      />
    </section>

    <!-- 新建/编辑内部结算月单弹窗 -->
    <Drawer
      v-if="detailModalOpen"
      :open="detailModalOpen"
      :title="activeDetail ? `内部结算月单 · ${activeDetail.header.projectName}（${activeDetail.header.attributionMonth}）` : '新建/编辑内部结算单'"
      size="lg"
      :dirty="detailDirty.isDirty"
      :busy="submitting"
      @close="detailModalOpen = false"
    >
      <template #subtitle>
        保存即生效计入基地收入与项目内部基地成本，不进入外部开票池或对外付款池。
      </template>

      <OaModalCard
        tone="section"
        :title="lineForm.lineId ? '编辑结算明细（原因必填）' : '录入结算明细'"
        :desc="`审批通过参考量：${selectedMountedRefQty}（不含个人超量）`"
      >
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
          <OaFormField label="所属项目">
            <OaSelect
              :model-value="lineForm.projectCode"
              size="md"
              :options="[{ v: '', t: '请选择项目' }, ...(projects).map(p => ({ v: p.code, t: `${p.code} · ${p.name}` }))]"
              placeholder="请选择项目"
              @update:model-value="(v) => { lineForm.projectCode = v as never }"
            />
          </OaFormField>

          <OaFormField label="归属自然月">
            <OaDateField
              v-model="lineForm.attributionMonth"
              kind="month"
              class="h-9 w-full"
            />
          </OaFormField>

          <OaFormField label="执行计价明细">
            <OaSelect
              :model-value="lineForm.pricingDetailId"
              size="md"
              :options="[{ v: '', t: '请选择已挂载计价明细' }, ...(mountedDetails).map(m => ({ v: m.detailId, t: m.comboText }))]"
              placeholder="请选择已挂载计价明细"
              @update:model-value="(v) => { lineForm.pricingDetailId = v as never }"
            />
          </OaFormField>

          <OaFormField label="基地核准量（严禁用个人超量替代）">
            <input
              v-model="lineForm.approvedQty"
              type="number"
              step="any"
              min="0"
              class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 font-mono text-[12px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>

          <OaFormField label="执行结算单价(元)">
            <input
              v-model="lineForm.unitPrice"
              type="number"
              step="0.01"
              min="0"
              class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 font-mono text-[12px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>

          <div class="grid grid-cols-2 gap-2">
            <OaFormField label="系数(%)">
              <input
                v-model.number="lineForm.coef"
                type="number"
                min="0"
                max="100"
                step="1"
                class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 font-mono text-[12px] text-ink outline-none focus:border-accent"
              >
            </OaFormField>
            <OaFormField label="奖惩(元)">
              <input
                v-model="lineForm.bonus"
                type="number"
                step="0.01"
                class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 font-mono text-[12px] text-ink outline-none focus:border-accent"
              >
            </OaFormField>
          </div>
        </div>

        <div class="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
          <OaFormField label="备注">
            <input
              v-model="lineForm.remark"
              type="text"
              placeholder="选填"
              class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 text-[12px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>
          <OaFormField :label="lineForm.lineId ? '更正原因（必填）' : '录入说明（选填）'">
            <input
              v-model="lineForm.reason"
              type="text"
              :placeholder="lineForm.lineId ? '请填写更正原因' : '选填'"
              class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 text-[12px] text-ink outline-none focus:border-accent"
            >
          </OaFormField>
        </div>

        <div
          v-if="formErrors.length > 0"
          class="mt-3 rounded-md border border-down/30 bg-down-soft px-2.5 py-1.5 text-[12px] text-down"
        >
          {{ formErrors.join('；') }}
        </div>

        <div class="mt-3 font-mono text-[12px] text-ink-2">
          预计入账内部基地成本：<strong class="text-accent">{{ previewLineAmount }} 元</strong>
        </div>
      </OaModalCard>

      <div class="mt-3 space-y-1.5">
        <div class="text-[12.5px] font-semibold text-ink">
          本月单生效明细
        </div>
        <BasePortalGrid
          :columns="lineColumns"
          :rows="detailLines"
          :row-key="(row) => row.id"
          :loading="detailLoading"
          show-footer
          empty-text="本月单暂无有效明细，保存首条明细后自动建立月单"
        >
          <template #cell-comboText="{ row }">
            <div class="flex items-center justify-between gap-2">
              <span class="truncate">{{ row.comboText }}</span>
              <span class="flex shrink-0 items-center gap-1.5 text-[11px]">
                <button
                  type="button"
                  class="text-accent hover:underline"
                  @click.stop="startEditLine(row)"
                >
                  编辑
                </button>
                <button
                  type="button"
                  class="inline-flex items-center text-down hover:underline"
                  @click.stop="openDeleteModal(row)"
                >
                  <Trash2 class="h-3 w-3" />
                </button>
              </span>
            </div>
          </template>
        </BasePortalGrid>
      </div>

      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            v-if="lineForm.lineId"
            type="button"
            class="h-8 rounded-md border border-line-2 px-3 text-[12px] text-ink-2 hover:bg-panel-2"
            @click="resetLineForm"
          >
            取消编辑
          </button>
          <button
            type="button"
            class="h-8 rounded-md bg-accent px-3 text-[12px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            :disabled="submitting"
            @click="submitLine"
          >
            {{ submitting ? '保存中…' : (lineForm.lineId ? '保存更正' : '保存明细') }}
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 软删除原因确认弹窗 -->
    <Drawer
      v-if="deleteModalLine"
      :open="deleteModalOpen"
      title="软删除内部结算明细"
      size="sm"
      :dirty="deleteDirty.isDirty"
      :busy="submitting"
      @close="deleteModalLine = null"
    >
      <template #subtitle>
        删除末行将保留月单历史；请输入删除原因以写入留痕。
      </template>

      <OaFormField
        label="删除原因"
        required
        :error="deleteError"
        for-id="bp-delete-reason"
      >
        <input
          id="bp-delete-reason"
          v-model="deleteReason"
          type="text"
          placeholder="必填删除原因"
          class="h-9 w-full rounded-md border border-line-2 bg-bg px-2.5 text-[12px] text-ink outline-none focus:border-accent"
        >
      </OaFormField>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line-2 px-3 text-[12px] text-ink-2 hover:bg-panel-2"
            :disabled="submitting"
            @click="deleteModalLine = null"
          >
            取消
          </button>
          <button
            type="button"
            class="h-8 rounded-md bg-down px-3 text-[12px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            :disabled="submitting"
            @click="confirmDeleteLine"
          >
            确认软删除
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
