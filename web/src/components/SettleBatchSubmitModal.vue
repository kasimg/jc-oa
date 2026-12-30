<script setup lang="ts">
// 批量提交草稿确认框: 列批次数/申请张数/金额合计与逐批明细, 确认后才入链
import { computed } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { batchSelectionSummary } from '@/biz/settleBatchOps'
import { batchLabel, type ApplyBatchRow } from '@/biz/settleBatch'
import { projName } from '@/data/settles'
import { money } from '@/utils/format'

const props = defineProps<{
  batches: ApplyBatchRow[] | null
  busy: boolean
}>()
defineEmits<{ close: [], ok: [] }>()
const summary = computed(() => batchSelectionSummary(props.batches ?? []))
</script>

<template>
  <ConfirmBox
    v-if="batches"
    title="批量提交草稿"
    ok-text="确认提交"
    cancel-text="取消"
    ok-variant="primary"
    :busy="busy"
    @close="$emit('close')"
    @ok="$emit('ok')"
  >
    <div class="mt-1 text-[12.5px] text-ink-3">
      提交后进入审批链并锁定明细：
      <b class="text-ink">{{ summary.batchCount }}</b> 个批次、<b class="text-ink">{{ summary.applyCount }}</b> 张申请。
    </div>
    <div class="mt-4 rounded-[10px] bg-info-soft px-4 py-2.5 text-[13px] leading-[1.8] text-ink-2">
      <div
        v-for="b in batches"
        :key="b.key"
        class="flex items-start justify-between gap-3"
      >
        <span>{{ batchLabel(b.key) }} · {{ projName(b.rows[0]?.proj ?? '') }} · {{ b.sups.join('、') }}<template v-if="b.months.length"> · {{ b.months.join('、') }}</template></span>
        <span class="num shrink-0 text-ink">{{ money(b.total) }} 元</span>
      </div>
      <div class="mt-1 flex justify-between border-t border-line pt-1 font-semibold text-ink">
        <span>合计</span>
        <span class="num">{{ money(summary.total) }} 元</span>
      </div>
    </div>
  </ConfirmBox>
</template>
