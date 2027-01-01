<script setup lang="ts">
// 基地门户「月度计薪单」（07 号工单 / ADR 0031）：
// - 自然月核算，复用 hros_sal_*（zone=2, base_id）封账/反封账/电子工资条批/发薪批状态联动；
// - 基本工资初期手动填写，项目绩效按审批通过的完成量月报自动带入；
// - 公共网格开启底部合计行（tfoot），单元格纯底色无胶囊；
// - 当月考勤或计薪封账后硬冻结不可改删或补录；历史已封账月份只读保留。
import { computed, onMounted, ref, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import { activeBaseId } from '../../context'
import {
  fetchPortalPayroll,
  savePortalManualBaseSalary,
  sealPortalPayroll,
  unsealPortalPayroll,
} from './payrollApi'
import {
  assertMonthWritable,
  buildPayrollColumns,
  canEditManualBaseSalary,
  canSealPayroll,
  canUnsealPayroll,
  computePayrollSummary,
  filterPayrollRows,
  resolvePayrollSealStatus,
  validateManualBaseSalary,
  validateUnsealPayrollReason,
  type PayBatchStatus,
  type PayrollEmployeeRow,
  type SlipBatchStatus,
} from './payrollModel'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'

const now = new Date()
const selectedYm = ref(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`)
const loading = ref(false)
const busy = ref(false)
const errorText = ref('')

const rows = ref<PayrollEmployeeRow[]>([])
const attSealed = ref(false)
const payrollSealed = ref(false)
const historicalReadOnly = ref(false)
const sealVersion = ref(0)
const slipBatchStatus = ref<SlipBatchStatus>('none')
const payBatchStatus = ref<PayBatchStatus>('none')
const payBatchId = ref('')

const deptFilter = ref('all')
const statusFilter = ref<'all' | 'draft' | 'sealed' | 'paid'>('all')
const kwFilter = ref('')

const columns = computed(() => buildPayrollColumns())
const deptOptions = computed(() => {
  const set = new Set<string>()
  for (const r of rows.value) {
    if (r.deptName) set.add(r.deptName)
  }
  return Array.from(set)
})

const filteredRows = computed(() =>
  filterPayrollRows(rows.value, {
    dept: deptFilter.value,
    status: statusFilter.value,
    kw: kwFilter.value,
  }),
)

const summary = computed(() => computePayrollSummary(filteredRows.value))
const activeFilterCount = computed(() => {
  let c = 0
  if (deptFilter.value !== 'all') c++
  if (statusFilter.value !== 'all') c++
  if (kwFilter.value.trim()) c++
  return c
})

const freezeState = computed(() =>
  assertMonthWritable({ attSealed: attSealed.value, payrollSealed: payrollSealed.value }),
)

const currentMonthStatus = computed(() => {
  if (payBatchStatus.value === 'paid') return 'paid'
  if (payBatchStatus.value === 'created' || payBatchId.value) return 'pay_batch_created'
  if (slipBatchStatus.value === 'sent') return 'slip_sent'
  if (payrollSealed.value) return 'sealed'
  return 'draft'
})

const allowSeal = computed(() => canSealPayroll(currentMonthStatus.value, historicalReadOnly.value))
const allowUnseal = computed(() => canUnsealPayroll(currentMonthStatus.value, payBatchId.value))

// 手动修改基本工资弹窗
const salaryOpen = ref(false)
const salaryTarget = ref<PayrollEmployeeRow | null>(null)
const salaryAmount = ref(0)
const salaryReason = ref('')
const salaryForm = computed(() => ({ salaryAmount: salaryAmount.value, salaryReason: salaryReason.value }))
const salaryDirtyCtrl = useFormDirty(salaryForm, () => salaryOpen.value)

// 反封账原因弹窗
const unsealOpen = ref(false)
const unsealReason = ref('')
const unsealDirtyCtrl = useFormDirty(unsealReason, () => unsealOpen.value)

async function loadData(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) return
  loading.value = true
  errorText.value = ''
  try {
    const data = await fetchPortalPayroll(baseId, selectedYm.value)
    rows.value = data.rows
    attSealed.value = data.attSealed
    payrollSealed.value = data.payrollSealed
    historicalReadOnly.value = data.historicalReadOnly
    sealVersion.value = data.sealVersion
    slipBatchStatus.value = data.slipBatchStatus
    payBatchStatus.value = data.payBatchStatus
    payBatchId.value = data.payBatchId
  } catch (err) {
    errorText.value = err instanceof Error ? err.message : '加载月度计薪单失败'
    rows.value = []
  } finally {
    loading.value = false
  }
}

function resetFilters(): void {
  deptFilter.value = 'all'
  statusFilter.value = 'all'
  kwFilter.value = ''
}

function onCellClick(payload: { row: PayrollEmployeeRow; column: { key: string } }): void {
  const st = resolvePayrollSealStatus(payload.row)
  if (!canEditManualBaseSalary(st, payload.row.historicalReadOnly || historicalReadOnly.value)) {
    if (!freezeState.value.writable) {
      toast(freezeState.value.reason ?? '当月已封账冻结，不可修改', 'info')
    }
    return
  }
  salaryTarget.value = payload.row
  salaryAmount.value = payload.row.baseSalary
  salaryReason.value = ''
  salaryOpen.value = true
  salaryDirtyCtrl.capture()
}

async function submitBaseSalary(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId || !salaryTarget.value) return
  const err = validateManualBaseSalary(Number(salaryAmount.value))
  if (err) {
    toast(err, 'err')
    return
  }
  busy.value = true
  try {
    await savePortalManualBaseSalary({
      baseId,
      ym: selectedYm.value,
      userId: salaryTarget.value.userId,
      baseSalary: Number(salaryAmount.value),
      reason: salaryReason.value.trim() || undefined,
    })
    toast('基本工资已保存并重新汇总')
    salaryOpen.value = false
    await loadData()
  } catch (e) {
    toast(e instanceof Error ? e.message : '保存基本工资失败', 'err')
  } finally {
    busy.value = false
  }
}

async function handleSeal(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) return
  busy.value = true
  try {
    await sealPortalPayroll({ baseId, ym: selectedYm.value })
    toast(`${selectedYm.value} 月度计薪单已封账，已审批出勤与产量同步硬冻结`)
    await loadData()
  } catch (e) {
    toast(e instanceof Error ? e.message : '计薪封账失败', 'err')
  } finally {
    busy.value = false
  }
}

function openUnsealModal(): void {
  unsealReason.value = ''
  unsealOpen.value = true
  unsealDirtyCtrl.capture()
}

async function submitUnseal(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) return
  const err = validateUnsealPayrollReason(unsealReason.value)
  if (err) {
    toast(err, 'err')
    return
  }
  busy.value = true
  try {
    await unsealPortalPayroll({
      baseId,
      ym: selectedYm.value,
      reason: unsealReason.value.trim(),
    })
    toast(`${selectedYm.value} 已反封账，录入/审批/出勤改判已恢复可写`)
    unsealOpen.value = false
    await loadData()
  } catch (e) {
    toast(e instanceof Error ? e.message : '反封账失败', 'err')
  } finally {
    busy.value = false
  }
}

watch([activeBaseId, selectedYm], () => {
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
          v-if="allowSeal"
          type="button"
          class="inline-flex h-8 items-center rounded-md bg-accent px-3 text-[12px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
          :disabled="busy || rows.length === 0"
          @click="handleSeal"
        >
          计薪封账
        </button>
        <button
          v-if="allowUnseal"
          type="button"
          class="inline-flex h-8 items-center rounded-md border border-warn/40 bg-warn-soft px-3 text-[12px] font-medium text-warn hover:bg-warn/15 disabled:opacity-50"
          :disabled="busy"
          @click="openUnsealModal"
        >
          反封账解锁
        </button>
      </div>
    </Teleport>

    <BasePortalFilterRail
      title="计薪筛选"
      :active-count="activeFilterCount"
      @clear="resetFilters"
    >
      <div class="space-y-4 p-3 text-[12px]">
        <div class="space-y-1">
          <label class="text-[11px] font-medium text-ink-2">核算月份（自然月）</label>
          <OaDateField
            v-model="selectedYm"
            kind="month"
            class="h-9 w-full"
          />
        </div>

        <div class="space-y-1">
          <label class="text-[11px] font-medium text-ink-2">搜索姓名 / 工号</label>
          <input
            v-model="kwFilter"
            type="text"
            placeholder="输入姓名或工号"
            class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[12px] text-ink outline-none focus:border-accent"
          >
        </div>

        <div class="space-y-1">
          <label class="text-[11px] font-medium text-ink-2">所属部门</label>
          <OaSelect
            :model-value="deptFilter"
            size="md"
            :options="[{ v: 'all', t: '全部部门' }, ...(deptOptions).map(d => ({ v: d, t: d }))]"
            placeholder="全部部门"
            @update:model-value="(v) => { deptFilter = v as never }"
          />
        </div>

        <div class="space-y-1">
          <label class="text-[11px] font-medium text-ink-2">计薪状态</label>
          <OaSelect
            :model-value="statusFilter"
            size="md"
            :options="[{ v: 'all', t: '全部状态' }, { v: 'draft', t: '待封账' }, { v: 'sealed', t: '已封账 / 已发工资条' }, { v: 'paid', t: '已入发薪批 / 已发薪' }]"
            placeholder="全部状态"
            @update:model-value="(v) => { statusFilter = v as never }"
          />
        </div>

        <div class="space-y-1 border-t border-line pt-3 text-[11px] text-ink-3">
          <div>封账版本：<strong class="font-mono text-ink">v{{ sealVersion }}</strong></div>
          <div>
            工资条批：<strong class="text-ink">{{
              slipBatchStatus === 'sent' ? '已发送' : slipBatchStatus === 'draft' ? '草稿' : '未创建'
            }}</strong>
          </div>
          <div>
            发薪批：<strong class="text-ink">{{
              payBatchStatus === 'paid' ? '已发薪' : payBatchStatus === 'created' ? '已入批' : '未创建'
            }}</strong>
          </div>
        </div>
      </div>
    </BasePortalFilterRail>

    <section class="flex min-w-0 flex-1 flex-col overflow-hidden bg-bg">
      <div
        v-if="historicalReadOnly"
        class="shrink-0 border-b border-blue-200 bg-blue-50 px-4 py-2 text-[12px] text-blue-800"
      >
        当前为历史已封账月份快照，旧量结/考勤/薪酬数据只读保留，不被新口径覆盖或重算。
      </div>
      <div
        v-else-if="!freezeState.writable"
        class="shrink-0 border-b border-amber-200 bg-amber-50 px-4 py-2 text-[12px] text-amber-800"
      >
        {{ freezeState.reason }}
      </div>

      <div class="flex shrink-0 flex-wrap items-center justify-between gap-2 border-b border-line px-4 py-2.5 text-[12px]">
        <div class="flex items-center gap-4 text-ink-2">
          <span>人数：<strong class="font-mono text-ink">{{ summary.count }}</strong></span>
          <span>基本工资合计：<strong class="font-mono text-ink">¥{{ summary.totalBaseSalary.toFixed(2) }}</strong></span>
          <span>项目绩效合计：<strong class="font-mono text-ink">¥{{ summary.totalPerfAmount.toFixed(2) }}</strong></span>
          <span>实发合计：<strong class="font-mono text-accent">¥{{ summary.totalNetPay.toFixed(2) }}</strong></span>
        </div>
        <span class="text-ink-3">未封账月份点击任意行可手填调整基本工资</span>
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
          :show-footer="true"
          :row-key="(r) => r.userId"
          empty-text="当前月份暂无月度计薪数据"
          @cell-click="onCellClick"
        />
      </div>
    </section>

    <Drawer
      v-if="salaryOpen && salaryTarget"
      :open="salaryOpen"
      title="填写基本工资"
      size="sm"
      :dirty="salaryDirtyCtrl.isDirty"
      :busy="busy"
      @close="salaryOpen = false"
    >
      <div class="space-y-4">
        <OaModalCard
          tone="section"
          :title="`${salaryTarget.empName}（${salaryTarget.empNo}）`"
          desc="基本工资按基地自定义薪资项目初期手动填写；项目绩效按审批通过完成量月报自动带入。"
        >
          <div class="space-y-3">
            <OaFormField label="基本工资（元）">
              <input
                v-model.number="salaryAmount"
                type="number"
                min="0"
                step="0.01"
                class="h-9 w-full rounded-md border border-line bg-bg px-2.5 font-mono text-[13px] text-ink outline-none focus:border-accent"
              >
            </OaFormField>
            <OaFormField label="调整备注（可选）">
              <input
                v-model="salaryReason"
                type="text"
                placeholder="例如：初期建档核定"
                class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[13px] text-ink outline-none focus:border-accent"
              >
            </OaFormField>
          </div>
        </OaModalCard>
      </div>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line bg-bg px-3 text-[12px] text-ink-2 hover:bg-panel-2"
            :disabled="busy"
            @click="salaryOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            class="h-8 rounded-md bg-accent px-4 text-[12px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            :disabled="busy"
            @click="submitBaseSalary"
          >
            {{ busy ? '保存中…' : '保存基本工资' }}
          </button>
        </div>
      </template>
    </Drawer>

    <Drawer
      v-if="unsealOpen"
      :open="unsealOpen"
      :title="`${selectedYm} 反封账解锁`"
      size="sm"
      :dirty="unsealDirtyCtrl.isDirty"
      :busy="busy"
      @close="unsealOpen = false"
    >
      <div class="space-y-4">
        <OaModalCard
          tone="section"
          title="反封账原因"
          desc="仅未进入发薪批前可反封账；反封账后当月录入、产量审批、出勤改判恢复可写。已发薪请走次月补贴/扣款。"
        >
          <OaFormField label="原因（必填）">
            <textarea
              v-model="unsealReason"
              rows="3"
              placeholder="请填写本次反封账核对或纠错原因"
              class="h-9 w-full rounded-md border border-line bg-bg px-2.5 text-[13px] text-ink outline-none focus:border-accent"
            />
          </OaFormField>
        </OaModalCard>
      </div>

      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="h-8 rounded-md border border-line bg-bg px-3 text-[12px] text-ink-2 hover:bg-panel-2"
            :disabled="busy"
            @click="unsealOpen = false"
          >
            取消
          </button>
          <button
            type="button"
            class="h-8 rounded-md bg-warn px-4 text-[12px] font-medium text-on-accent hover:opacity-90 disabled:opacity-50"
            :disabled="busy"
            @click="submitUnseal"
          >
            {{ busy ? '处理中…' : '确认反封账' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
