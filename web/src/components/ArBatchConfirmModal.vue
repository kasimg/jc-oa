<script setup lang="ts">
// 批量确认收款 (reconcile ticket 05): 同一客户跨项目勾选多张待收应收单, 一次填写实际到账日,
// 校验选中合计等于本笔转账金额; 各单按自己的项目与金额独立归集, 转账总额不二次计入回款。
import { computed, reactive, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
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
    if (!form.customer) return '请选择客户'
    const issue = receiptBatchIssue(pickedRows.value, form.receivedOn, form.transferAmount)
    if (issue) { toast(issue, 'err'); return issue }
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
    :dirty="isDirty"
    :busy="saving"
    @close="open = false"
  >
    <div class="mt-4 text-[12.5px] leading-[1.7] text-ink-3">
      同一客户一次转账付清多张待收应收单（可跨项目）：一次登记实际到账日，选中各单合计须与本笔转账金额一致；各单按自己的项目独立归集，转账总额不重复计入回款。
    </div>
    <div class="mt-4 grid grid-cols-2 gap-x-5 gap-y-4">
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          客户<span class="text-down">*</span>
        </div>
        <OaSelect
          :model-value="form.customer"
          class="mt-1.5 w-full"
          size="md"
          :options="customerOptions"
          placeholder="（请选择）"
          @update:model-value="onCustomer"
        />
      </div>
      <div>
        <div class="text-[12.5px] font-semibold text-ink-2">
          实际到账日<span class="text-down">*</span>
        </div>
        <OaDateField
          v-model="form.receivedOn"
          class="mt-1.5 h-9 w-full text-[13px]"
          aria-label="实际到账日"
        />
      </div>
    </div>

    <div class="mt-4">
      <div class="flex items-center justify-between gap-3">
        <div class="text-[12.5px] font-semibold text-ink-2">
          待收应收单（已选 {{ pickedRows.length }} 笔）
        </div>
        <div class="font-mono text-[12.5px] font-semibold text-ink">
          已选合计 ¥{{ pickedTotal }}
        </div>
      </div>
      <div
        v-if="!form.customer"
        class="mt-2 rounded-[8px] border border-line bg-canvas px-3 py-2 text-[12.5px] text-ink-3"
      >
        尚未选择客户。
      </div>
      <div
        v-else-if="!rowsOfCustomer.length"
        class="mt-2 rounded-[8px] border border-line bg-canvas px-3 py-2 text-[12.5px] text-ink-3"
      >
        该客户当前没有待收应收单。
      </div>
      <div
        v-else
        class="mt-2 space-y-2"
      >
        <label
          v-for="r in rowsOfCustomer"
          :key="r.id"
          class="flex cursor-pointer items-center justify-between gap-3 rounded-[9px] border border-line bg-panel px-3 py-2.5"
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
    </div>

    <div class="mt-4">
      <div class="text-[12.5px] font-semibold text-ink-2">
        本笔转账金额（元）<span class="text-down">*</span>
      </div>
      <input
        v-model="form.transferAmount"
        type="number"
        min="0.01"
        step="0.01"
        class="inp mt-1.5 h-9 w-full text-[13px]"
        aria-label="本笔转账金额"
      >
    </div>

    <div
      v-if="err"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ err }}
    </div>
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
  </Drawer>
</template>
