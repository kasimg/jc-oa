<script setup lang="ts">
// 统一审批台（04 号工单 / ADR 0031）：
// - 左侧 FilterRail 放置同级同构双签切换（产量审批 / 任务审批）及日期区间、项目、状态、关键词筛选
// - 顶栏 #bp-topbar-page-actions 放置「批量通过 / 批量驳回」按钮（驳回走 Preset 1 居中弹窗必填原因）
// - 全程使用 BasePortalGrid（三级表头 + 横向滚动 + 首尾粘性冻结列 + 底部合计行 + 纯底色无胶囊）
// - 支持任务负责人数据域自动过滤，基地负责人 / 总部兼管兜底代审
// - 项目暂停或结束后，仍允许把已提交的在途待审记录审完（通过或驳回）
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { CheckCircle2, XCircle } from 'lucide-vue-next'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import { activeBaseId, portalContext } from '../../context'
import { useAuthStore } from '@/stores/auth'
import {
  batchReviewTaskApprovals,
  batchReviewYieldApprovals,
  loadTaskApprovals,
  loadYieldApprovals,
} from './approvalApi'
import {
  APPROVAL_STATUS_LABELS,
  APPROVAL_TABS,
  buildTaskMatrixColumns,
  buildTaskMatrixRows,
  buildYieldMatrixColumns,
  buildYieldMatrixRows,
  canReviewApprovalRecord,
  filterApprovalRecordsByRole,
  filterTaskApprovalRecords,
  filterYieldApprovalRecords,
  validateBatchReviewPayload,
  type ApprovalFilterState,
  type ApprovalTabKey,
  type TaskApprovalRecord,
  type YieldApprovalRecord,
} from './approvalModel'
import type { GridColumn } from '../../components/gridModel'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { toast } from '@/stores/toast'

const auth = useAuthStore()
const topbarMounted = ref(false)
const activeTab = ref<ApprovalTabKey>('yield')
const loading = ref(false)
const submitting = ref(false)
const errorMessage = ref('')

const yieldRecords = ref<YieldApprovalRecord[]>([])
const taskRecords = ref<TaskApprovalRecord[]>([])

const selectedIds = ref<string[]>([])
const rejectModalOpen = ref(false)
const rejectReason = ref('')
const rejectError = ref('')

const rejectDirty = useFormDirty(rejectReason, rejectModalOpen)
useResetOnOpen(rejectModalOpen, () => {
  rejectReason.value = ''
  rejectError.value = ''
})

const filter = reactive<ApprovalFilterState>({
  startDate: '',
  endDate: '',
  projectId: '',
  status: 'all',
  keyword: '',
})

const currentRole = computed(() => portalContext.value?.portalRole ?? 'employee')
const currentUserId = computed(() => {
  const acc = auth.account as Record<string, unknown> | null
  if (!acc) return ''
  return String(acc.empId ?? acc.id ?? acc.userId ?? '')
})
const currentBaseName = computed(() => {
  const hit = portalContext.value?.bases.find((b) => b.id === activeBaseId.value)
  return hit?.baseName ?? ''
})

const roleFilteredYield = computed(() =>
  filterApprovalRecordsByRole(yieldRecords.value, currentRole.value, currentUserId.value),
)
const roleFilteredTasks = computed(() =>
  filterApprovalRecordsByRole(taskRecords.value, currentRole.value, currentUserId.value),
)

const filteredYield = computed(() => filterYieldApprovalRecords(roleFilteredYield.value, filter))
const filteredTasks = computed(() => filterTaskApprovalRecords(roleFilteredTasks.value, filter))

const yieldMatrix = computed(() => buildYieldMatrixRows(filteredYield.value))
const yieldColumns = computed(() => buildYieldMatrixColumns(yieldMatrix.value.dates))

const taskMatrix = computed(() => buildTaskMatrixRows(filteredTasks.value))
const taskColumns = computed(() => buildTaskMatrixColumns(taskMatrix.value.tasks))

const projectOptions = computed(() => {
  const map = new Map<string, string>()
  const source = activeTab.value === 'yield' ? roleFilteredYield.value : roleFilteredTasks.value
  for (const row of source) {
    if (row.projectId && !map.has(row.projectId)) {
      map.set(
        row.projectId,
        row.projectCode ? `${row.projectCode} · ${row.projectName}` : row.projectName,
      )
    }
  }
  return Array.from(map.entries()).map(([id, label]) => ({ id, label }))
})

const selectablePendingIds = computed(() => {
  if (activeTab.value === 'yield') {
    return filteredYield.value
      .filter((r) => canReviewApprovalRecord(r, currentRole.value, currentUserId.value))
      .map((r) => r.id)
  }
  return filteredTasks.value
    .filter((r) => canReviewApprovalRecord(r, currentRole.value, currentUserId.value))
    .map((r) => r.id)
})

const activeFilterCount = computed(() => {
  let count = 0
  if (filter.startDate) count += 1
  if (filter.endDate) count += 1
  if (filter.projectId) count += 1
  if (filter.status && filter.status !== 'all') count += 1
  if (filter.keyword?.trim()) count += 1
  return count
})

const selectedSet = computed(() => new Set(selectedIds.value))

const currentTabMeta = computed(() =>
  APPROVAL_TABS.find((t) => t.key === activeTab.value) ?? APPROVAL_TABS[0]!,
)

function clearFilters(): void {
  filter.startDate = ''
  filter.endDate = ''
  filter.projectId = ''
  filter.status = 'all'
  filter.keyword = ''
}

function switchTab(tab: ApprovalTabKey): void {
  if (activeTab.value === tab) return
  activeTab.value = tab
  selectedIds.value = []
  errorMessage.value = ''
}

function toggleSelectAllPending(): void {
  const allIds = selectablePendingIds.value
  if (allIds.length === 0) return
  if (selectedIds.value.length === allIds.length) {
    selectedIds.value = []
  } else {
    selectedIds.value = [...allIds]
  }
}

function toggleId(id: string): void {
  const next = new Set(selectedIds.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  selectedIds.value = Array.from(next)
}

function getYieldCell(row: { cells: Record<string, YieldApprovalRecord> }, date: string): YieldApprovalRecord | undefined {
  return row.cells[date]
}

function getTaskCell(row: { cells: Record<string, TaskApprovalRecord> }, taskId: string): TaskApprovalRecord | undefined {
  return row.cells[taskId]
}

function isRecordSelected(rec: { id: string } | undefined): boolean {
  return Boolean(rec && selectedSet.value.has(rec.id))
}

function canReviewCell(rec: { approvalStatus: string; ownerUserId: string } | undefined): boolean {
  if (!rec) return false
  return canReviewApprovalRecord(rec, currentRole.value, currentUserId.value)
}

function toggleRecord(rec: { id: string } | undefined): void {
  if (!rec) return
  toggleId(rec.id)
}

function onYieldCellClick(payload: {
  row: { cells: Record<string, YieldApprovalRecord> }
  column: GridColumn
}): void {
  if (!payload.column.key.startsWith('d-')) return
  const date = payload.column.key.slice(2)
  const cell = payload.row.cells[date]
  if (!cell) return
  if (canReviewApprovalRecord(cell, currentRole.value, currentUserId.value)) {
    toggleId(cell.id)
  }
}

function onTaskCellClick(payload: {
  row: { cells: Record<string, TaskApprovalRecord> }
  column: GridColumn
}): void {
  if (!payload.column.key.startsWith('t-')) return
  const taskId = payload.column.key.slice(2)
  const cell = payload.row.cells[taskId]
  if (!cell) return
  if (canReviewApprovalRecord(cell, currentRole.value, currentUserId.value)) {
    toggleId(cell.id)
  }
}

async function fetchCurrentTabData(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) {
    yieldRecords.value = []
    taskRecords.value = []
    return
  }
  loading.value = true
  errorMessage.value = ''
  try {
    if (activeTab.value === 'yield') {
      yieldRecords.value = await loadYieldApprovals(baseId, filter)
    } else {
      taskRecords.value = await loadTaskApprovals(baseId, filter)
    }
    const validPending = new Set(selectablePendingIds.value)
    selectedIds.value = selectedIds.value.filter((id) => validPending.has(id))
  } catch (err) {
    errorMessage.value = err instanceof Error ? err.message : '加载审批数据失败'
  } finally {
    loading.value = false
  }
}

async function handleBatchApprove(): Promise<void> {
  const errMsg = validateBatchReviewPayload(selectedIds.value, 'approve', '')
  if (errMsg) {
    toast(errMsg, 'err')
    return
  }
  const baseId = activeBaseId.value
  if (!baseId) return
  submitting.value = true
  errorMessage.value = ''
  try {
    const res =
      activeTab.value === 'yield'
        ? await batchReviewYieldApprovals(baseId, selectedIds.value, 'approve', '')
        : await batchReviewTaskApprovals(baseId, selectedIds.value, 'approve', '')
    toast(
      activeTab.value === 'yield'
        ? `已通过 ${res.processedIds.length} 条记录，直接生效入账 ${res.postedCount} 条`
        : `已通过 ${res.processedIds.length} 条任务领取申请`,
    )
    selectedIds.value = []
    await fetchCurrentTabData()
  } catch (err) {
    toast(err instanceof Error ? err.message : '批量通过失败', 'err')
  } finally {
    submitting.value = false
  }
}

function openRejectModal(): void {
  const errMsg = validateBatchReviewPayload(selectedIds.value, 'reject', 'placeholder')
  if (errMsg) {
    toast(errMsg, 'err')
    return
  }
  rejectModalOpen.value = true
}

function closeRejectModal(): void {
  if (submitting.value) return
  rejectModalOpen.value = false
}

async function confirmBatchReject(): Promise<void> {
  const errMsg = validateBatchReviewPayload(selectedIds.value, 'reject', rejectReason.value)
  if (errMsg) {
    rejectError.value = errMsg
    return
  }
  const baseId = activeBaseId.value
  if (!baseId) return
  submitting.value = true
  rejectError.value = ''
  errorMessage.value = ''
  try {
    const res =
      activeTab.value === 'yield'
        ? await batchReviewYieldApprovals(baseId, selectedIds.value, 'reject', rejectReason.value)
        : await batchReviewTaskApprovals(baseId, selectedIds.value, 'reject', rejectReason.value)
    toast(`已驳回 ${res.processedIds.length} 条待审批记录，驳回原因已回显至员工端`)
    rejectModalOpen.value = false
    selectedIds.value = []
    await fetchCurrentTabData()
  } catch (err) {
    toast(err instanceof Error ? err.message : '批量驳回失败', 'err')
  } finally {
    submitting.value = false
  }
}

watch(activeBaseId, () => {
  selectedIds.value = []
  void fetchCurrentTabData()
})

watch(activeTab, () => {
  void fetchCurrentTabData()
})

onMounted(() => {
  topbarMounted.value = true
  void fetchCurrentTabData()
})
</script>

<template>
  <div class="flex h-full min-h-0 flex-1 overflow-hidden">
    <!-- 顶栏页面动作槽：批量通过 / 批量驳回 -->
    <Teleport
      v-if="topbarMounted"
      to="#bp-topbar-page-actions"
    >
      <button
        type="button"
        class="inline-flex h-8 items-center gap-1.5 rounded-md border border-line bg-white px-2.5 text-[12px] font-medium text-ink-2 hover:bg-panel-2 disabled:opacity-45"
        :disabled="selectablePendingIds.length === 0 || submitting"
        @click="toggleSelectAllPending"
      >
        {{ selectedIds.length === selectablePendingIds.length && selectablePendingIds.length > 0 ? '取消全选' : `全选待审（${selectablePendingIds.length}）` }}
      </button>
      <button
        type="button"
        class="inline-flex h-8 items-center gap-1.5 rounded-md bg-accent px-3 text-[12px] font-medium text-white hover:opacity-95 disabled:opacity-45"
        :disabled="selectedIds.length === 0 || submitting"
        @click="handleBatchApprove"
      >
        <CheckCircle2 class="h-3.5 w-3.5" />
        <span>批量通过<template v-if="selectedIds.length > 0">（{{ selectedIds.length }}）</template></span>
      </button>
      <button
        type="button"
        class="inline-flex h-8 items-center gap-1.5 rounded-md border border-red-300 bg-white px-3 text-[12px] font-medium text-red-700 hover:bg-red-50 disabled:opacity-45"
        :disabled="selectedIds.length === 0 || submitting"
        @click="openRejectModal"
      >
        <XCircle class="h-3.5 w-3.5" />
        <span>批量驳回<template v-if="selectedIds.length > 0">（{{ selectedIds.length }}）</template></span>
      </button>
    </Teleport>

    <!-- 左侧 FilterRail：同级同构双签切换 + 日期区间 / 项目 / 状态 / 关键词 -->
    <BasePortalFilterRail
      title="审批筛选"
      :active-count="activeFilterCount"
      @clear="clearFilters"
    >
      <div class="space-y-4 p-3">
        <!-- 同级双签 -->
        <div>
          <div class="mb-1.5 text-[11px] font-semibold uppercase tracking-wide text-ink-3">
            审批类型
          </div>
          <div class="space-y-1">
            <button
              v-for="tab in APPROVAL_TABS"
              :key="tab.key"
              type="button"
              class="flex w-full flex-col rounded-md px-2.5 py-2 text-left transition-colors"
              :class="activeTab === tab.key ? 'bg-accent-soft text-accent font-semibold' : 'text-ink-2 hover:bg-panel-2'"
              @click="switchTab(tab.key)"
            >
              <span class="text-[12.5px]">{{ tab.label }}</span>
              <span class="text-[10.5px] font-normal text-ink-3">{{ tab.hint }}</span>
            </button>
          </div>
        </div>

        <!-- 日期区间 -->
        <div class="space-y-2 border-t border-line pt-3">
          <div class="text-[11px] font-semibold text-ink-3">
            日期区间
          </div>
          <OaDateField
            v-model="filter.startDate"
            kind="date"
            class="h-9 w-full"
            aria-label="开始日期"
          />
          <OaDateField
            v-model="filter.endDate"
            kind="date"
            class="h-9 w-full"
            aria-label="结束日期"
          />
        </div>

        <!-- 所属项目 -->
        <div class="space-y-1.5 border-t border-line pt-3">
          <label
            class="block text-[11px] font-semibold text-ink-3"
            for="ap-project"
          >所属项目</label>
          <OaSelect
            :model-value="filter.projectId"
            size="md"
            :options="[{ v: '', t: '全部项目' }, ...(projectOptions).map(opt => ({ v: opt.id, t: opt.label }))]"
            placeholder="全部项目"
            @update:model-value="(v) => { filter.projectId = v as never }"
          />
        </div>

        <!-- 审批状态 -->
        <div class="space-y-1.5 border-t border-line pt-3">
          <label
            class="block text-[11px] font-semibold text-ink-3"
            for="ap-status"
          >审批状态</label>
          <OaSelect
            :model-value="filter.status"
            size="md"
            :options="[{ v: 'all', t: '全部状态' }, { v: 'pending', t: APPROVAL_STATUS_LABELS.pending }, { v: 'approved', t: APPROVAL_STATUS_LABELS.approved }, { v: 'rejected', t: APPROVAL_STATUS_LABELS.rejected }]"
            placeholder="全部状态"
            @update:model-value="(v) => { filter.status = v as never }"
          />
        </div>

        <!-- 关键词 -->
        <div class="space-y-1.5 border-t border-line pt-3">
          <label
            class="block text-[11px] font-semibold text-ink-3"
            for="ap-kw"
          >关键词</label>
          <input
            id="ap-kw"
            v-model="filter.keyword"
            type="text"
            placeholder="姓名 / 项目 / 任务"
            class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[12px] text-ink outline-none focus:border-accent"
          >
        </div>

        <!-- 纯底色图例说明 -->
        <div class="space-y-1.5 border-t border-line pt-3 text-[11px] text-ink-3">
          <div class="font-semibold">
            底色说明
          </div>
          <div class="flex items-center gap-2">
            <span class="inline-block h-3 w-5 rounded border border-amber-200 bp-cell-warn" />待审批（点击勾选）
          </div>
          <div class="flex items-center gap-2">
            <span class="inline-block h-3 w-5 rounded border border-emerald-200 bp-cell-ok" />已通过（直接生效）
          </div>
          <div class="flex items-center gap-2">
            <span class="inline-block h-3 w-5 rounded border border-red-200 bp-cell-danger" />已驳回（待重提）
          </div>
        </div>
      </div>
    </BasePortalFilterRail>

    <!-- 主内容区 -->
    <main class="flex min-w-0 flex-1 flex-col overflow-hidden bg-panel p-4">
      <div class="mb-3 flex shrink-0 items-baseline justify-between gap-3">
        <div>
          <h1 class="text-[16px] font-semibold text-ink">
            {{ currentTabMeta.label }}
          </h1>
          <p class="text-[12px] text-ink-3">
            {{ currentBaseName ? `${currentBaseName} · ` : '' }}{{ currentTabMeta.hint }} · 点击待审单元格勾选后批量通过或驳回；项目暂停或结束后仍可审完在途待审记录
          </p>
        </div>
        <div class="text-[12px] text-ink-3">
          待审 <span class="font-mono font-semibold text-amber-700">{{ selectablePendingIds.length }}</span> 项
          <template v-if="selectedIds.length > 0">
            · 已选 <span class="font-mono font-semibold text-accent">{{ selectedIds.length }}</span> 项
          </template>
        </div>
      </div>

      <div
        v-if="errorMessage"
        class="mb-3 shrink-0 rounded-md border border-red-200 bg-red-50 px-3 py-2 text-[12px] text-red-700"
      >
        {{ errorMessage }}
      </div>

      <!-- 统一公共网格（纯底色无胶囊） -->
      <div class="min-h-0 flex-1 overflow-auto rounded-lg border border-line bg-white">
        <BasePortalGrid
          v-if="activeTab === 'yield'"
          :columns="yieldColumns"
          :rows="yieldMatrix.rows"
          :row-key="(row) => row.rowKey"
          :loading="loading"
          show-footer
          empty-text="当前筛选条件下暂无产量审批记录"
          @cell-click="onYieldCellClick"
        >
          <template
            v-for="date in yieldMatrix.dates"
            :key="date"
            #[`cell-d-${date}`]="{ row, value }"
          >
            <div
              class="flex cursor-pointer items-center justify-center gap-1 select-none"
              :class="isRecordSelected(getYieldCell(row, date)) ? 'ring-1 ring-accent font-semibold' : ''"
            >
              <input
                v-if="canReviewCell(getYieldCell(row, date))"
                type="checkbox"
                class="h-3 w-3 accent-[#0B6FA8]"
                :checked="isRecordSelected(getYieldCell(row, date))"
                @click.stop="toggleRecord(getYieldCell(row, date))"
              >
              <span>{{ value || '—' }}</span>
            </div>
          </template>
        </BasePortalGrid>

        <BasePortalGrid
          v-else
          :columns="taskColumns"
          :rows="taskMatrix.rows"
          :row-key="(row) => row.rowKey"
          :loading="loading"
          show-footer
          empty-text="当前筛选条件下暂无任务领取审批记录"
          @cell-click="onTaskCellClick"
        >
          <template
            v-for="task in taskMatrix.tasks"
            :key="task.taskId"
            #[`cell-t-${task.taskId}`]="{ row, value }"
          >
            <div
              class="flex cursor-pointer items-center justify-center gap-1 select-none"
              :class="isRecordSelected(getTaskCell(row, task.taskId)) ? 'ring-1 ring-accent font-semibold' : ''"
            >
              <input
                v-if="canReviewCell(getTaskCell(row, task.taskId))"
                type="checkbox"
                class="h-3 w-3 accent-[#0B6FA8]"
                :checked="isRecordSelected(getTaskCell(row, task.taskId))"
                @click.stop="toggleRecord(getTaskCell(row, task.taskId))"
              >
              <span>{{ value || '—' }}</span>
            </div>
          </template>
        </BasePortalGrid>
      </div>
    </main>

    <!-- 批量驳回原因弹窗 -->
    <Drawer
      v-if="rejectModalOpen"
      :open="rejectModalOpen"
      title="批量驳回原因"
      size="sm"
      :dirty="rejectDirty.isDirty"
      :busy="submitting"
      @close="closeRejectModal"
    >
      <template #subtitle>
        批量驳回（已选 {{ selectedIds.length }} 项）
      </template>

      <OaFormField
        label="驳回原因"
        required
        :error="rejectError"
        for-id="bp-reject-reason"
      >
        <textarea
          id="bp-reject-reason"
          v-model="rejectReason"
          rows="3"
          placeholder="请填写驳回原因（将回显至员工统一录入弹窗供修改重提）"
          class="w-full rounded-md border border-line bg-bg px-2.5 py-2 text-[12.5px] text-ink outline-none focus:border-accent"
        />
      </OaFormField>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line bg-bg px-3 text-[12px] text-ink-2 hover:bg-panel-2"
            :disabled="submitting"
            @click="closeRejectModal"
          >
            取消
          </button>
          <button
            type="button"
            class="h-8 rounded-md bg-down px-3 text-[12px] font-medium text-on-accent hover:opacity-90 disabled:opacity-45"
            :disabled="submitting"
            @click="confirmBatchReject"
          >
            {{ submitting ? '提交中…' : '确认驳回' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
