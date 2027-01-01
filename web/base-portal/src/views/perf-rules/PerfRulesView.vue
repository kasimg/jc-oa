<script setup lang="ts">
// 基地门户「绩效规则列表」（07 号工单 / ADR 0031）：
// - 挂在「基地 × 执行计价明细」维度，复用 BasePortalGrid 与 BasePortalFilterRail；
// - 支持推迟补入与批量维护，保存后未封账月份的绩效金额自动重算；
// - 历史已封账月份只读保留，不被新口径覆盖或重算。
import { computed, onMounted, ref, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import { activeBaseId } from '../../context'
import { fetchPortalPerfRules, savePortalPerfRulesBatch } from './perfRulesApi'
import {
  buildPerfRulesColumns,
  filterPerfRules,
  validatePerfRuleDraft,
  type PerfRuleCycleType,
  type PerfRuleDraft,
  type PerfRuleItem,
} from './perfRulesModel'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'

const loading = ref(false)
const saving = ref(false)
const errorText = ref('')
const rules = ref<PerfRuleItem[]>([])

const statusFilter = ref<'all' | 'configured' | 'deferred'>('all')
const cycleFilter = ref<'all' | PerfRuleCycleType>('all')
const kwFilter = ref('')

const now = new Date()
const recalcYm = ref(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`)

const columns = computed(() => buildPerfRulesColumns())
const filteredRows = computed(() =>
  filterPerfRules(rules.value, {
    status: statusFilter.value,
    cycleType: cycleFilter.value,
    kw: kwFilter.value,
  }),
)

const activeFilterCount = computed(() => {
  let c = 0
  if (statusFilter.value !== 'all') c++
  if (cycleFilter.value !== 'all') c++
  if (kwFilter.value.trim()) c++
  return c
})

const deferredCount = computed(() => rules.value.filter((r) => !r.configured).length)

const editOpen = ref(false)
const editMode = ref<'single' | 'batch'>('single')
const editRows = ref<
  Array<{
    pricingDetailId: string
    projectName: string
    pricingDetailLabel: string
    unit: string
    cycleType: PerfRuleCycleType
    floorQty: number
    basePerf: number
    overUnitPrice: number
  }>
>([])
const editDirtyCtrl = useFormDirty(editRows, () => editOpen.value)

async function loadData(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) return
  loading.value = true
  errorText.value = ''
  try {
    rules.value = await fetchPortalPerfRules(baseId)
  } catch (err) {
    errorText.value = err instanceof Error ? err.message : '加载绩效规则失败'
    rules.value = []
  } finally {
    loading.value = false
  }
}

function resetFilters(): void {
  statusFilter.value = 'all'
  cycleFilter.value = 'all'
  kwFilter.value = ''
}

function openSingleEdit(row: PerfRuleItem): void {
  editMode.value = 'single'
  editRows.value = [
    {
      pricingDetailId: row.pricingDetailId,
      projectName: row.projectName,
      pricingDetailLabel: row.pricingDetailLabel,
      unit: row.unit,
      cycleType: row.cycleType,
      floorQty: row.floorQty,
      basePerf: row.basePerf,
      overUnitPrice: row.overUnitPrice,
    },
  ]
  editOpen.value = true
  editDirtyCtrl.capture()
}

function openBatchEdit(onlyDeferred = false): void {
  const targets = onlyDeferred ? rules.value.filter((r) => !r.configured) : filteredRows.value
  if (targets.length === 0) {
    toast(onlyDeferred ? '当前没有待补入的绩效规则' : '当前筛选结果为空', 'info')
    return
  }
  editMode.value = 'batch'
  editRows.value = targets.map((row) => ({
    pricingDetailId: row.pricingDetailId,
    projectName: row.projectName,
    pricingDetailLabel: row.pricingDetailLabel,
    unit: row.unit,
    cycleType: row.cycleType,
    floorQty: row.floorQty,
    basePerf: row.basePerf,
    overUnitPrice: row.overUnitPrice,
  }))
  editOpen.value = true
  editDirtyCtrl.capture()
}

function onCellClick(payload: { row: PerfRuleItem }): void {
  openSingleEdit(payload.row)
}

async function submitEdit(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) {
    toast('请先选择基地', 'err')
    return
  }
  const drafts: PerfRuleDraft[] = []
  for (const r of editRows.value) {
    const draft: PerfRuleDraft = {
      pricingDetailId: r.pricingDetailId,
      cycleType: r.cycleType,
      floorQty: Number(r.floorQty),
      basePerf: Number(r.basePerf),
      overUnitPrice: Number(r.overUnitPrice),
    }
    const err = validatePerfRuleDraft(draft)
    if (err) {
      toast(`${r.pricingDetailLabel}：${err}`, 'err')
      return
    }
    drafts.push(draft)
  }

  saving.value = true
  try {
    const res = await savePortalPerfRulesBatch({
      baseId,
      ym: recalcYm.value,
      items: drafts,
    })
    toast(`已保存 ${res.savedCount} 条规则，未封账月份绩效已自动重算`)
    editOpen.value = false
    await loadData()
  } catch (err) {
    toast(err instanceof Error ? err.message : '保存绩效规则失败', 'err')
  } finally {
    saving.value = false
  }
}

watch(activeBaseId, () => {
  void loadData()
})

onMounted(() => {
  void loadData()
})
</script>

<template>
  <div class="flex h-full min-h-0 flex-1 overflow-hidden">
    <Teleport to="#bp-topbar-page-actions">
      <div class="flex items-center gap-2">
        <button
          v-if="deferredCount > 0"
          type="button"
          class="inline-flex h-8 items-center rounded-md border border-warn/40 bg-warn-soft px-3 text-[12px] font-medium text-warn hover:bg-warn/15"
          @click="openBatchEdit(true)"
        >
          补配推迟项（{{ deferredCount }}）
        </button>
        <button
          type="button"
          class="inline-flex h-8 items-center rounded-md bg-accent px-3 text-[12px] font-medium text-on-accent hover:opacity-90"
          @click="openBatchEdit(false)"
        >
          批量维护规则
        </button>
      </div>
    </Teleport>

    <BasePortalFilterRail
      title="规则筛选"
      :active-count="activeFilterCount"
      @clear="resetFilters"
    >
      <div class="space-y-4 p-3 text-[12px]">
        <div class="space-y-1">
          <label class="text-[11px] font-medium text-ink-2">搜索项目 / 计价明细</label>
          <input
            v-model="kwFilter"
            type="text"
            placeholder="编码、名称或单位"
            class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[12px] text-ink outline-none focus:border-accent"
          >
        </div>

        <div class="space-y-1">
          <label class="text-[11px] font-medium text-ink-2">配置状态</label>
          <OaSelect
            :model-value="statusFilter"
            size="md"
            :options="[{ v: 'all', t: '全部状态' }, { v: 'configured', t: '已配置' }, { v: 'deferred', t: '推迟补入' }]"
            placeholder="全部状态"
            @update:model-value="(v) => { statusFilter = v as never }"
          />
        </div>

        <div class="space-y-1">
          <label class="text-[11px] font-medium text-ink-2">核算周期</label>
          <OaSelect
            :model-value="cycleFilter"
            size="md"
            :options="[{ v: 'all', t: '全部周期' }, { v: 'MONTHLY', t: '按月' }, { v: 'DAILY', t: '按日' }]"
            placeholder="全部周期"
            @update:model-value="(v) => { cycleFilter = v as never }"
          />
        </div>

        <div class="space-y-1 border-t border-line pt-3">
          <label class="text-[11px] font-medium text-ink-2">保存后重算参考月</label>
          <OaDateField
            v-model="recalcYm"
            kind="month"
            class="h-9 w-full"
          />
          <p class="text-[11px] leading-relaxed text-ink-3">
            仅自动重算未封账月份；已封账历史月份快照保持只读不被覆盖。
          </p>
        </div>
      </div>
    </BasePortalFilterRail>

    <section class="flex min-w-0 flex-1 flex-col overflow-hidden bg-bg">
      <div class="flex shrink-0 items-center justify-between border-b border-line px-4 py-2.5 text-[12px]">
        <div class="flex items-center gap-3 text-ink-2">
          <span>规则维度：<strong class="text-ink">基地 × 执行计价明细</strong></span>
          <span>口径：零产量不计绩效；有产量 = 基础绩效 + 超保底 × 超额单价</span>
        </div>
        <span class="text-ink-3">共 {{ filteredRows.length }} 条</span>
      </div>

      <div
        v-if="errorText"
        class="m-4 rounded-md border border-red-200 bg-red-50 px-3 py-2 text-[12px] text-red-700"
      >
        {{ errorText }}
      </div>

      <div class="min-h-0 flex-1 overflow-auto p-3">
        <BasePortalGrid
          :columns="columns"
          :rows="filteredRows"
          :loading="loading"
          :row-key="(r) => r.pricingDetailId"
          empty-text="当前基地暂无执行计价明细绩效规则"
          @cell-click="onCellClick"
        />
      </div>
    </section>

    <Drawer
      v-if="editOpen"
      :open="editOpen"
      :title="editMode === 'batch' ? `批量维护绩效规则（${editRows.length} 条）` : '维护绩效规则'"
      :size="editMode === 'batch' ? 'lg' : 'md'"
      :dirty="editDirtyCtrl.isDirty"
      :busy="saving"
      @close="editOpen = false"
    >
      <div class="space-y-4">
        <OaModalCard
          tone="section"
          title="规则参数"
          desc="保存后将递增版本号，并自动重算未封账月份绩效金额；已封账历史月份保持只读。"
        >
          <div
            v-if="editMode === 'single' && editRows[0]"
            class="grid grid-cols-2 gap-3"
          >
            <OaFormField label="所属项目">
              <div class="py-1.5 text-[13px] font-medium text-ink">
                {{ editRows[0].projectName }}
              </div>
            </OaFormField>
            <OaFormField label="执行计价明细">
              <div class="py-1.5 text-[13px] font-medium text-ink">
                {{ editRows[0].pricingDetailLabel }}（{{ editRows[0].unit }}）
              </div>
            </OaFormField>
            <OaFormField label="核算周期">
              <OaSelect
                :model-value="editRows[0].cycleType"
                size="md"
                :options="[{ v: 'MONTHLY', t: '按月（MONTHLY）' }, { v: 'DAILY', t: '按日（DAILY）' }]"
                placeholder="按月（MONTHLY）"
                @update:model-value="(v) => { if (editRows[0]) editRows[0].cycleType = v as never }"
              />
            </OaFormField>
            <OaFormField label="保底产量 (t)">
              <input
                v-model.number="editRows[0].floorQty"
                type="number"
                min="0"
                step="0.01"
                class="h-9 w-full rounded-md border border-line bg-bg px-2.5 font-mono text-[13px] text-ink outline-none focus:border-accent"
              >
            </OaFormField>
            <OaFormField label="基础绩效 (元)">
              <input
                v-model.number="editRows[0].basePerf"
                type="number"
                min="0"
                step="0.01"
                class="h-9 w-full rounded-md border border-line bg-bg px-2.5 font-mono text-[13px] text-ink outline-none focus:border-accent"
              >
            </OaFormField>
            <OaFormField label="超额单价 (元)">
              <input
                v-model.number="editRows[0].overUnitPrice"
                type="number"
                min="0"
                step="0.01"
                class="h-9 w-full rounded-md border border-line bg-bg px-2.5 font-mono text-[13px] text-ink outline-none focus:border-accent"
              >
            </OaFormField>
          </div>

          <div
            v-else
            class="max-h-[420px] overflow-auto"
          >
            <table class="w-full border-collapse text-[12px]">
              <thead class="sticky top-0 bg-panel-2 text-ink-2">
                <tr>
                  <th class="border-b border-line px-2 py-1.5 text-left">
                    项目 / 计价明细
                  </th>
                  <th class="border-b border-line px-2 py-1.5 text-center">
                    周期
                  </th>
                  <th class="border-b border-line px-2 py-1.5 text-right">
                    保底量
                  </th>
                  <th class="border-b border-line px-2 py-1.5 text-right">
                    基础绩效
                  </th>
                  <th class="border-b border-line px-2 py-1.5 text-right">
                    超额单价
                  </th>
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="item in editRows"
                  :key="item.pricingDetailId"
                  class="border-b border-line/60"
                >
                  <td class="px-2 py-1.5">
                    <div class="font-medium text-ink">
                      {{ item.pricingDetailLabel }}
                    </div>
                    <div class="text-[11px] text-ink-3">
                      {{ item.projectName }}
                    </div>
                  </td>
                  <td class="px-2 py-1.5 text-center">
                    <OaSelect
                      :model-value="item.cycleType"
                      size="md"
                      :options="[{ v: 'MONTHLY', t: '按月' }, { v: 'DAILY', t: '按日' }]"
                      placeholder="按月"
                      @update:model-value="(v) => { item.cycleType = v as PerfRuleCycleType }"
                    />
                  </td>
                  <td class="px-2 py-1.5 text-right">
                    <input
                      v-model.number="item.floorQty"
                      type="number"
                      min="0"
                      step="0.01"
                      class="w-20 rounded border border-line bg-bg px-1.5 py-1 text-right font-mono text-[12px]"
                    >
                  </td>
                  <td class="px-2 py-1.5 text-right">
                    <input
                      v-model.number="item.basePerf"
                      type="number"
                      min="0"
                      step="0.01"
                      class="w-24 rounded border border-line bg-bg px-1.5 py-1 text-right font-mono text-[12px]"
                    >
                  </td>
                  <td class="px-2 py-1.5 text-right">
                    <input
                      v-model.number="item.overUnitPrice"
                      type="number"
                      min="0"
                      step="0.01"
                      class="w-24 rounded border border-line bg-bg px-1.5 py-1 text-right font-mono text-[12px]"
                    >
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </OaModalCard>
      </div>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line bg-bg px-3 text-[12px] text-ink-2 hover:bg-panel-2"
            :disabled="saving"
            @click="editOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            class="h-8 rounded-md bg-accent px-4 text-[12px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            :disabled="saving"
            @click="submitEdit"
          >
            {{ saving ? '保存中…' : '保存并重算未封账月份' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
