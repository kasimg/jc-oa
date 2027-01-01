<script setup lang="ts">
// 发票关联客户结算期 (ticket 04 T06): 先开票后补关联 / 同一发票合并本项目多期结算期。
// 关联只增加追溯关系 (记录各期全额含税关联金额), 不改变原开票月与回款月, 也不重复计入金额。
import { computed, ref, watch } from 'vue'
import { Link2, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useDialogForm } from '@/composables/useDialogForm'
import { readSettleCustomer, readSettleCustomerMonths } from '@/data/settleCustomer'
import { linkInvoiceSettlements, type Invoice } from '@/data/invoices'
import { money } from '@/utils/format'
import { toast } from '@/stores/toast'
import { reqSeq } from '@/utils/reqSeq'

interface PeriodOpt {
  id: string
  month: string
  startOn: string
  endOn: string
  amount: number
}

const props = defineProps<{ invoice: Invoice | null }>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ done: [inv: Invoice] }>()

const periods = ref<PeriodOpt[]>([])
const picked = ref<string[]>([])
const loading = ref(false)
const loadErr = ref('')
const seq = reqSeq()
const { isDirty } = useFormDirty(() => ({ picked: [...picked.value].sort().join(',') }), open)

const existingIds = computed(() => new Set((props.invoice?.links ?? []).map((l) => l.settleId)))
const available = computed(() => periods.value.filter((p) => !existingIds.value.has(p.id)))
const pickedTotal = computed(() => periods.value
  .filter((p) => picked.value.includes(p.id)).reduce((s, p) => s + p.amount, 0))

async function loadPeriods(): Promise<void> {
  const inv = props.invoice
  if (!inv) return
  const my = seq.next()
  loading.value = true
  loadErr.value = ''
  try {
    const months = await readSettleCustomerMonths(inv.proj)
    if (!seq.isLatest(my)) return
    const out: PeriodOpt[] = []
    for (const m of months.months) {
      if (!m.exists && !(m.periodCount && m.periodCount > 0)) continue
      const view = await readSettleCustomer(inv.proj, m.month)
      if (!seq.isLatest(my)) return
      for (const p of view.periods ?? []) {
        out.push({ id: p.id, month: p.attributionMonth || m.month, startOn: p.startOn, endOn: p.endOn, amount: p.amount })
      }
    }
    periods.value = out
  } catch (e) {
    if (seq.isLatest(my)) loadErr.value = e instanceof Error ? e.message : '读取客户结算期失败'
  } finally {
    if (seq.isLatest(my)) loading.value = false
  }
}

const {
  err: lErr, saving: lSaving, run: doLink, reset: lReset,
} = useDialogForm({
  validate: () => {
    if (!props.invoice) return '发票不存在或已删除'
    if (!picked.value.length) return '请选择要关联的客户结算期'
    return ''
  },
  act: () => {
    const inv = props.invoice
    if (!inv) throw new Error('发票不存在或已删除')
    return linkInvoiceSettlements(inv.id ?? inv.no, picked.value)
  },
  after: (inv) => {
    open.value = false
    toast(`发票 ${inv.no} 已关联 ${picked.value.length} 期客户结算`)
    emit('done', inv)
  },
})

watch([open, () => props.invoice], ([o]) => {
  if (!o || !props.invoice) return
  picked.value = []
  periods.value = []
  loadErr.value = ''
  lReset()
  void loadPeriods()
}, { immediate: true })
</script>

<template>
  <Drawer
    :open="open"
    :title="invoice ? `关联客户结算期 · ${invoice.no}` : '关联客户结算期'"
    module="finance"
    :dirty="isDirty"
    :busy="lSaving"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3">
        <div class="text-[12.5px] leading-[1.7] text-ink-3">
          选择本项目客户结算期（可多选合并到同一张发票）。关联只增加追溯关系，不改变原开票月与回款月，也不重复计入金额。
        </div>
        <OaFormField
          label="客户结算期"
          required
          :error="lErr"
        >
          <div
            v-if="loading"
            class="text-[12.5px] text-ink-3"
          >
            正在读取客户结算期…
          </div>
          <div
            v-else-if="loadErr"
            class="text-[12.5px] font-semibold text-down"
          >
            {{ loadErr }}
          </div>
          <div
            v-else-if="!available.length"
            class="rounded-[8px] border border-line bg-page/60 px-3 py-2 text-[12.5px] text-ink-3"
          >
            该项目暂无可关联的客户结算期，可先保存为「待关联结算」。
          </div>
          <div
            v-else
            class="space-y-2"
          >
            <label
              v-for="p in available"
              :key="p.id"
              class="flex cursor-pointer items-center justify-between gap-3 rounded-[8px] border border-line bg-bg px-3 py-2.5 transition-colors hover:border-line-2 hover:bg-page/40"
            >
              <span class="flex items-center gap-2.5">
                <input
                  v-model="picked"
                  class="h-4 w-4 accent-accent"
                  type="checkbox"
                  :value="p.id"
                >
                <span>
                  <span class="font-semibold text-ink">{{ p.month || '—' }} 月</span>
                  <span class="ml-2 text-[12px] text-ink-3">{{ p.startOn || '—' }} ~ {{ p.endOn || '—' }}</span>
                </span>
              </span>
              <span class="text-[12.5px] font-semibold text-ink">含税 {{ money(p.amount) }}</span>
            </label>
          </div>
        </OaFormField>
        <div
          v-if="picked.length"
          class="text-[12.5px] text-ink-2"
        >
          已选 {{ picked.length }} 期，关联金额合计（全额含税） {{ money(pickedTotal) }}
        </div>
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
          :disabled="lSaving || loading || !available.length"
          @click="doLink"
        >
          <Link2 class="h-3.5 w-3.5" /> 确认关联
        </button>
      </div>
    </template>
  </Drawer>
</template>
