<script setup lang="ts">
// 基地门户「产量与绩效台账」（05 号工单 / ADR 0031）：
// - 与产量审批、完成量月报同构的三级表头矩阵（一级项目 / 二级计价 / 三级日期）
// - 支持左侧 FilterRail 按项目、时间区间、审批状态、关键词筛选
// - 单元格纯底色区分审批状态（无格内胶囊），底部合计行仅统计审批通过（approved）
// - 员工视角严格屏蔽他人绩效金额
import { computed, onMounted, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/auth'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import type { GridColumn } from '../../components/gridModel'
import { activeBaseId, portalContext } from '../../context'
import { fetchPerfLedger } from './reportApi'
import {
  buildYieldReportMatrixColumns,
  buildYieldReportMatrixRows,
  computeApprovalStatusBreakdown,
  filterYieldReportRecords,
  filterYieldReportRecordsByRole,
  formatMetricNum,
  stripOtherPerfAmounts,
  type ReportApprovalStatus,
  type YieldReportMatrixRow,
  type YieldReportRecord,
} from './reportModel'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'

const auth = useAuthStore()
const currentUserId = computed(() => String(auth.account?.id ?? ''))
const portalRole = computed(() => portalContext.value?.portalRole ?? 'employee')

const today = new Date()
const ym = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}`
const startDate = ref(`${ym}-01`)
const endDate = ref(`${ym}-${String(new Date(today.getFullYear(), today.getMonth() + 1, 0).getDate()).padStart(2, '0')}`)
const projectId = ref('')
const statusFilter = ref<ReportApprovalStatus | 'all'>('all')
const searchKw = ref('')

const rawRecords = ref<YieldReportRecord[]>([])
const loading = ref(false)
const loadError = ref('')

const scopedRecords = computed(() => {
  const byRole = filterYieldReportRecordsByRole(rawRecords.value, portalRole.value, currentUserId.value)
  if (portalRole.value === 'employee') {
    return stripOtherPerfAmounts(byRole, currentUserId.value)
  }
  return byRole
})

const projectOptions = computed(() => {
  const map = new Map<string, string>()
  for (const r of scopedRecords.value) {
    if (!map.has(r.projectId)) {
      map.set(r.projectId, r.projectCode ? `${r.projectCode} ${r.projectName}` : r.projectName)
    }
  }
  return Array.from(map.entries()).map(([id, label]) => ({ id, label }))
})

const filteredRecords = computed(() =>
  filterYieldReportRecords(scopedRecords.value, {
    startDate: startDate.value,
    endDate: endDate.value,
    projectId: projectId.value,
    status: statusFilter.value,
    keyword: searchKw.value,
  }),
)

const breakdown = computed(() => computeApprovalStatusBreakdown(filteredRecords.value))
const matrix = computed(() => buildYieldReportMatrixRows(filteredRecords.value))
const columns = computed<GridColumn<YieldReportMatrixRow>[]>(() =>
  buildYieldReportMatrixColumns(matrix.value.dateGroups, { showPerfAmount: true }),
)

const activeFilterCount = computed(() => {
  let c = 0
  if (projectId.value) c += 1
  if (statusFilter.value !== 'all') c += 1
  if (searchKw.value.trim()) c += 1
  return c
})

function clearFilters(): void {
  projectId.value = ''
  statusFilter.value = 'all'
  searchKw.value = ''
}

async function loadData(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) {
    rawRecords.value = []
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    rawRecords.value = await fetchPerfLedger({
      baseId,
      startDate: startDate.value,
      endDate: endDate.value,
      projectId: projectId.value || undefined,
      status: statusFilter.value === 'all' ? undefined : statusFilter.value,
      kw: searchKw.value || undefined,
    })
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '加载产量与绩效台账失败'
    rawRecords.value = []
  } finally {
    loading.value = false
  }
}

watch([activeBaseId, startDate, endDate], () => {
  void loadData()
})

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div class="flex h-full min-h-0 flex-1 overflow-hidden bg-panel">
    <BasePortalFilterRail
      title="台账筛选"
      :active-count="activeFilterCount"
      @clear="clearFilters"
    >
      <div class="space-y-4 p-3">
        <div>
          <label class="mb-1.5 block text-[11.5px] font-medium text-ink-2">搜索关键词</label>
          <input
            v-model="searchKw"
            type="text"
            placeholder="姓名 / 项目 / 计价 / 任务"
            class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[12.5px] text-ink outline-none focus:border-accent"
          >
        </div>

        <div>
          <label class="mb-1.5 block text-[11.5px] font-medium text-ink-2">所属项目</label>
          <OaSelect
            :model-value="projectId"
            size="md"
            :options="[{ v: '', t: '全部项目' }, ...(projectOptions).map(p => ({ v: p.id, t: p.label }))]"
            placeholder="全部项目"
            @update:model-value="(v) => { projectId = v as never }"
          />
        </div>

        <div>
          <label class="mb-1.5 block text-[11.5px] font-medium text-ink-2">审批状态</label>
          <OaSelect
            :model-value="statusFilter"
            size="md"
            :options="[{ v: 'all', t: '全部状态' }, { v: 'approved', t: '已通过（计入正式）' }, { v: 'pending', t: '待审批（不计入正式）' }, { v: 'rejected', t: '已驳回（不计入正式）' }]"
            placeholder="全部状态"
            @update:model-value="(v) => { statusFilter = v as ReportApprovalStatus | 'all' }"
          />
        </div>

        <div class="grid grid-cols-1 gap-2">
          <div>
            <label class="mb-1 block text-[11.5px] font-medium text-ink-2">开始日期</label>
            <OaDateField
              v-model="startDate"
              kind="date"
              class="h-9 w-full"
            />
          </div>
          <div>
            <label class="mb-1 block text-[11.5px] font-medium text-ink-2">结束日期</label>
            <OaDateField
              v-model="endDate"
              kind="date"
              class="h-9 w-full"
            />
          </div>
        </div>

        <div class="rounded-lg border border-line bg-panel-2/60 p-2.5 text-[11.5px] text-ink-2">
          <div class="mb-1.5 text-[11px] font-semibold">
            审批底色图例（无胶囊）
          </div>
          <div class="space-y-1.5">
            <div class="flex items-center gap-1.5">
              <span class="inline-block h-3 w-3 rounded-sm border border-line bg-up-soft" />
              <span>已通过（计入正式产量与绩效）</span>
            </div>
            <div class="flex items-center gap-1.5">
              <span class="inline-block h-3 w-3 rounded-sm border border-line bg-warn-soft" />
              <span>待审批（在途预估，单列）</span>
            </div>
            <div class="flex items-center gap-1.5">
              <span class="inline-block h-3 w-3 rounded-sm border border-line bg-down-soft" />
              <span>已驳回（不计入正式统计）</span>
            </div>
          </div>
        </div>
      </div>
    </BasePortalFilterRail>

    <section class="flex min-w-0 flex-1 flex-col overflow-hidden">
      <header class="flex shrink-0 flex-wrap items-center justify-between gap-3 border-b border-line bg-bg px-4 py-3">
        <div>
          <h1 class="text-[15px] font-semibold text-ink">
            产量与绩效台账
          </h1>
          <p class="mt-0.5 text-[12px] text-ink-3">
            同构三级表头矩阵（项目 / 计价 / 日期）· 仅审批通过记录计入正式产量与绩效金额
          </p>
        </div>
        <button
          type="button"
          class="h-8 rounded-md border border-line bg-bg px-3 text-[12.5px] text-ink-2 hover:bg-panel-2"
          :disabled="loading"
          @click="loadData"
        >
          {{ loading ? '刷新中…' : '刷新台账' }}
        </button>
      </header>

      <div class="flex shrink-0 flex-wrap items-center gap-5 border-b border-line bg-panel-2/40 px-4 py-2 text-[12px] text-ink-2">
        <span>
          已审正式产量：<strong class="font-mono text-up">{{ formatMetricNum(breakdown.approved.yieldQty) }}</strong>
        </span>
        <span>
          已审正式绩效：<strong class="font-mono text-accent">¥{{ formatMetricNum(breakdown.approved.perfAmount) }}</strong>
        </span>
        <span>
          已审工时：<strong class="font-mono text-ink">{{ formatMetricNum(breakdown.approved.hours) }}</strong> h
        </span>
        <span class="border-l border-line pl-4">
          待审单列：<strong class="font-mono text-warn">{{ breakdown.pending.count }}</strong> 条 / {{ formatMetricNum(breakdown.pending.yieldQty) }}
        </span>
        <span>
          驳回单列：<strong class="font-mono text-down">{{ breakdown.rejected.count }}</strong> 条
        </span>
      </div>

      <div class="min-h-0 flex-1 overflow-auto p-3">
        <div
          v-if="loadError"
          class="mb-3 rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
        >
          {{ loadError }}
        </div>

        <BasePortalGrid
          :columns="columns"
          :rows="matrix.rows"
          :row-key="(row) => row.rowKey"
          :show-footer="true"
          :loading="loading"
          empty-text="当前筛选条件下暂无产量与绩效台账记录"
        />
      </div>
    </section>
  </div>
</template>
