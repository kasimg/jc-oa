<script setup lang="ts">
// 批量确认收款 (reconcile ticket 05): 同一客户跨项目勾选多张待收应收单, 一次填写实际到账日,
// 校验选中合计等于本笔转账金额; 各单按自己的项目与金额独立归集, 转账总额不二次计入回款。
import { computed, reactive, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useDialogForm } from '@/composables/useDialogForm'
import { RECEIVABLES, arConfirmPayBatch } from '@/data/receivables'
import { refreshArs } from '@/data/invoices'
import { PROJECTS } from '@/data/projects'
import { receiptBatchIssue, receiptBatchTotal } from '@/biz/receivables'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'
import { AR_STATES } from '@/biz/state-texts.gen'

const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ done: [] }>()

const form = reactive({
  customer: '',
  receivedOn: '',
  transferAmount: '',
  picked: [] as string[],
})
const fErr = reactive({ customer: '', issue: '' })
const { isDirty } = useFormDirty(() => ({
  customer: form.customer,
  receivedOn: form.receivedOn,
  transferAmount: form.transferAmount,
  picked: [...form.picked].sort().join(','),
}), open)

/** 待收应收单 = 已录入未回款 (整理中尚未录入完成, 不进确认面) */
const pendingRows = computed(() => RECEIVABLES.filter((r) => r.state === AR_STATES.entered))

/** 客户候选 (取自当前待收应收单, 值=客户 id, 显示简称+id) */
const customerOptions = computed(() => {
  const seen = new Set<string>()
  const out = [{ v: '', t: '（请选择）' }]
  for (const r of pendingRows.value) {
    if (seen.has(r.customer)) continue
    seen.add(r.customer)
    out.push({ v: r.customer, t: r.customerShort ? `${r.customerShort}（${r.customer}）` : r.customer })
  }
  return out
})
const rowsOfCustomer = computed(() => pendingRows.value.filter((r) => r.customer === form.customer))
const pickedRows = computed(() => rowsOfCustomer.value.filter((r) => form.picked.includes(r.id)))
const pickedTotal = computed(() => receiptBatchTotal(pickedRows.value))

function projLabel(id: string): string {
  return PROJECTS.find((p) => p.id === id)?.name ?? id
}

function onCustomer(v: string): void {
  form.customer = v
  form.picked = []
}

const {
  err, saving, run: doSubmit, reset,
} = useDialogForm({
  validate: () => {
    fErr.customer = ''
    fErr.issue = ''
    if (!form.customer) {
      fErr.customer = '请选择客户'
      return '请选择客户'
    }
    const issue = receiptBatchIssue(pickedRows.value, form.receivedOn, form.transferAmount)
    if (issue) {
      fErr.issue = issue
      return issue
    }
    return ''
  },
  act: () => arConfirmPayBatch([...form.picked], form.receivedOn, String(form.transferAmount).trim()),
  after: (rows) => {
    const count = Array.isArray(rows) ? rows.length : 0
    open.value = false
    toast(`已确认批量收款 ${count} 笔`)
    emit('done')
  },
})

useResetOnOpen(open, () => {
  form.customer = ''
  form.receivedOn = ''
  form.transferAmount = ''
  form.picked = []
  fErr.customer = ''
  fErr.issue = ''
  reset()
})

// 弹窗打开即重拉应收候选台账 (数据层刷新定律二; 失败由域级 DataLoadBanner 显式警示)
watch(open, (o) => {
  if (o) void refreshArs()
}, { immediate: true })
</script>

<template>
  <Drawer
    :open="open"
    title="批量确认收款"
    module="finance"
    :dirty="isDirty"
    :busy="saving"
    @close="open = false"
  >
    <OaModalCard tone="accent">
      <div class="px-3.5 py-2 text-[12px] leading-[1.6] text-ink-2">
        同一客户一次转账付清多张待收应收单（可跨项目）：一次登记实际到账日，选中各单合计须与本笔转账金额一致；各单按自己的项目独立归集，转账总额不重复计入回款。
      </div>
    </OaModalCard>

    <OaModalCard
      title="收款信息"
      :error-count="fErr.customer ? 1 : 0"
    >
      <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
        <OaFormField
          label="客户"
          required
          :error="fErr.customer"
        >
          <OaSelect
            :model-value="form.customer"
            class="w-full"
            size="md"
            :options="customerOptions"
            placeholder="（请选择）"
            @update:model-value="onCustomer"
          />
        </OaFormField>
        <OaFormField
          label="实际到账日"
          required
        >
          <OaDateField
            v-model="form.receivedOn"
            class="h-9 w-full text-[13px]"
            aria-label="实际到账日"
          />
        </OaFormField>
        <OaFormField
          label="本笔转账金额（元）"
          required
          span="full"
          :error="fErr.issue"
        >
          <input
            v-model="form.transferAmount"
            type="number"
            min="0.01"
            step="0.01"
            class="inp h-9 w-full text-[13px]"
            aria-label="本笔转账金额"
          >
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      :title="`待收应收单（已选 ${pickedRows.length} 笔）`"
    >
      <template #header-extra>
        <span class="font-mono text-[12px] font-semibold text-ink">
          已选合计 ¥{{ pickedTotal }}
        </span>
      </template>
      <div
        v-if="!form.customer"
        class="rounded-[8px] border border-line bg-page/60 px-3 py-2 text-[12.5px] text-ink-3"
      >
        尚未选择客户。
      </div>
      <div
        v-else-if="!rowsOfCustomer.length"
        class="rounded-[8px] border border-line bg-page/60 px-3 py-2 text-[12.5px] text-ink-3"
      >
        该客户当前没有待收应收单。
      </div>
      <div
        v-else
        class="space-y-2"
      >
        <label
          v-for="r in rowsOfCustomer"
          :key="r.id"
          class="flex cursor-pointer items-center justify-between gap-3 rounded-[8px] border border-line bg-bg px-3 py-2.5 transition-colors hover:border-line-2 hover:bg-page/40"
        >
          <span class="flex items-center gap-2.5">
            <input
              v-model="form.picked"
              class="h-4 w-4 accent-accent"
              type="checkbox"
              :value="r.id"
            >
            <span>
              <span class="font-mono text-[12.5px] font-semibold text-ink">{{ r.id }}</span>
              <span class="ml-2 text-[12px] text-ink-3">{{ projLabel(r.proj) }} · 约定回款日 {{ r.due || '—' }}</span>
            </span>
          </span>
          <span class="font-mono text-[12.5px] font-semibold text-ink">{{ money(r.amount) }}</span>
        </label>
      </div>
    </OaModalCard>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving"
          @click="doSubmit"
        >
          <Check class="h-3.5 w-3.5" /> 确认批量收款
        </button>
      </div>
    </template>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-down">{{ err }}</span>
    </template>
  </Drawer>
</template>
