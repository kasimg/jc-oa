<script setup lang="ts">
// 项目执行计价明细调价记录抽屉 (ticket 03):
// 查询 GET /api/pricingHistory (按项目 + 可选 executionDetailId), 展示执行侧/基地参考价与调价前后值、时间、经办人与原因。
import { shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaTable, { type OaCol } from '@/components/OaTable.vue'
import {
  pricingHistoryPriceText, readProjectDetailPriceHistory, type PricingHistoryRow,
} from '@/data/pricingHistory'

const props = defineProps<{
  open: boolean
  projectCode: string
  detailId?: string
  detailLabel?: string
  zIndex?: string
}>()
const emit = defineEmits<{ close: [] }>()

const rows = shallowRef<PricingHistoryRow[]>([])
const loading = shallowRef(false)
const err = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)

const cols: OaCol<PricingHistoryRow>[] = [
  { key: 'bizDate', title: '业务日期', width: 'w-[100px]', text: (r) => r.bizDate || '—' },
  { key: 'entryKindText', title: '记录类型', width: 'w-[110px]', text: (r) => r.entryKindText || r.entryKind },
  {
    key: 'target',
    title: '对象',
    width: 'w-[140px]',
    text: (r) => r.baseName || r.supplierName || r.counterpartyName || '项目明细',
  },
  { key: 'execRefPrice', title: '参考价', width: 'w-[96px]', num: true, text: (r) => pricingHistoryPriceText(r, 'execRefPrice') },
  { key: 'priceBefore', title: '原价', width: 'w-[90px]', num: true, text: (r) => pricingHistoryPriceText(r, 'priceBefore') },
  { key: 'priceAfter', title: '新价', width: 'w-[90px]', num: true, text: (r) => pricingHistoryPriceText(r, 'priceAfter') },
  { key: 'effectiveAt', title: '时间', width: 'w-[148px]', text: (r) => r.effectiveAt || r.bizDate || '—' },
  { key: 'operatorName', title: '操作人', width: 'w-[90px]', text: (r) => r.operatorName || '—' },
  { key: 'changeReason', title: '原因', tdClass: 'max-w-[180px] truncate', tip: (r) => r.changeReason, text: (r) => r.changeReason || '—' },
]

watch(() => [props.open, props.projectCode, props.detailId], async ([o]) => {
  if (!o || !props.projectCode) return
  loading.value = true
  err.value = ''
  page.value = 1
  try {
    rows.value = await readProjectDetailPriceHistory(props.projectCode, props.detailId ?? '')
  } catch (e) {
    rows.value = []
    err.value = e instanceof Error ? e.message : String(e)
  } finally {
    loading.value = false
  }
}, { immediate: true })
</script>

<template>
  <Drawer
    v-if="open"
    :open="true"
    size="lg"
    title="调价记录"
    :z-index="zIndex"
    @close="emit('close')"
  >
    <template
      v-if="detailLabel"
      #subtitle
    >
      {{ projectCode }} · {{ detailLabel }}
    </template>

    <div
      v-if="err"
      class="mb-3 text-[12.5px] font-semibold text-down"
    >
      {{ err }}
    </div>

    <OaTable
      v-model:page="page"
      v-model:page-size="pageSize"
      :cap="false"
      :cols="cols"
      :rows="rows"
      :row-key="(r: PricingHistoryRow) => r.id"
      :empty-text="loading ? '加载中…' : '暂无调价记录'"
    />

    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          type="button"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
