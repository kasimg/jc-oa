<script setup lang="ts">
// 客户结算单价旁的调价提示 (ticket 10): 曾调价标记点击打开调价历史面板, 不逐行弹窗;
// 展示原报价/当前承接单价/实际客户结算单价与各次调整前后价、经办人、时间、原因; 缺失旧价显「未知」.
import { computed, onBeforeUnmount, onMounted, shallowRef, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { SETTLE_CUSTOMER_APPROVAL_Z } from '@/biz/settleCustomer'
import type { SettleCustomerLine } from '@/data/settleCustomer'
import type { PricingHistoryRow } from '@/data/pricingHistory'

const props = defineProps<{
  line: SettleCustomerLine
  changes: PricingHistoryRow[]
  settlePrice: string
}>()
const emit = defineEmits<{ openChange: [open: boolean] }>()
const open = shallowRef(false)
function onKeydown(e: KeyboardEvent): void {
  if (!open.value || e.key !== 'Escape') return
  if (document.querySelector('[role="alertdialog"]')) return
  e.stopPropagation()
  open.value = false
}
watch(open, (v) => emit('openChange', v))
onMounted(() => { window.addEventListener('keydown', onKeydown) })
onBeforeUnmount(() => {
  if (open.value) emit('openChange', false)
  window.removeEventListener('keydown', onKeydown)
})
// 只读历史面板无表单模型, 接统一判脏协议 (恒为未改, 点遮罩直接关)
const { isDirty } = useFormDirty(() => ({}), open)
const ordered = computed(() => {
  const allNumeric = props.changes.every((r) =>
    String(r.id).trim() !== '' && Number.isFinite(Number(r.id)))
  return [...props.changes].sort((a, b) => {
    if (allNumeric) return Number(a.id) - Number(b.id)
    const at = a.effectiveAt || a.bizDate || ''
    const bt = b.effectiveAt || b.bizDate || ''
    return at.localeCompare(bt) || String(a.id).localeCompare(String(b.id))
  })
})
/** 缺失的旧价不以现价补写: priceBefore 空一律「未知」 */
function beforeText(row: PricingHistoryRow): string {
  return row.priceBefore || '未知'
}
function afterText(row: PricingHistoryRow): string {
  return row.priceAfter || (row.missing.includes('ar_price') ? '未知' : '—')
}
const originalText = computed(() => (ordered.value[0] ? beforeText(ordered.value[0]) : '—'))
const currentText = computed(() => {
  const last = ordered.value[ordered.value.length - 1]
  return last ? afterText(last) : '—'
})
const settleText = computed(() => {
  const raw = props.settlePrice.trim()
  return raw === '' ? '未填' : raw
})
const records = computed(() => ordered.value.map((row, i) => ({
  key: row.id || String(i),
  seq: i + 1,
  before: beforeText(row),
  after: afterText(row),
  operator: row.operatorName || '—',
  at: row.effectiveAt || row.bizDate || '—',
  reason: row.changeReason || '—',
})))
</script>

<template>
  <template v-if="changes.length">
    <button
      type="button"
      class="badge warn shrink-0 cursor-pointer whitespace-nowrap border-0"
      aria-label="查看调价历史"
      @click="open = true"
    >
      曾调价
    </button>
    <Drawer
      v-model:open="open"
      size="sm"
      title="调价历史"
      :z-index="SETTLE_CUSTOMER_APPROVAL_Z"
      :dirty="isDirty"
    >
      <template #subtitle>
        {{ line.customerStageName || '—' }} · {{ line.type }} · {{ line.unit }}
      </template>
      <div class="space-y-3">
        <OaModalCard
          tone="accent"
          body-class="grid grid-cols-3 gap-2 px-3.5 py-2.5 text-[12.5px] text-ink-2"
        >
          <div>原报价：<b class="text-ink">{{ originalText }}</b></div>
          <div>当前承接单价：<b class="text-ink">{{ currentText }}</b></div>
          <div>实际客户结算单价：<b class="text-ink">{{ settleText }}</b></div>
        </OaModalCard>

        <OaModalCard :title="`调价记录（${records.length} 次）`">
          <ul class="space-y-2">
            <li
              v-for="r in records"
              :key="r.key"
              class="rounded-[8px] border border-line-2 bg-bg px-3 py-2 text-[12.5px] text-ink-2"
            >
              <div class="font-semibold text-ink">
                第 {{ r.seq }} 次调整：原价：{{ r.before }} → 新价：{{ r.after }}
              </div>
              <div class="mt-1">
                经办人：{{ r.operator }} · 时间：{{ r.at }} · 原因：{{ r.reason }}
              </div>
            </li>
          </ul>
        </OaModalCard>
      </div>
    </Drawer>
  </template>
</template>
