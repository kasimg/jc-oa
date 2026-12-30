<script setup lang="ts">
// 结算申请批量操作条: 已选批次/申请张数/金额合计 + 状态驱动的提交/删除按钮; 不可用动作禁用并写明原因
import { computed } from 'vue'
import type { ApplyBatchRow } from '@/biz/settleBatch'
import { batchSelectionSummary } from '@/biz/settleBatchOps'
import { money } from '@/utils/format'

const props = defineProps<{
  batches: ApplyBatchRow[]
  saving: boolean
  submitBlock: string
  deleteBlock: string
}>()
defineEmits<{ submit: [], remove: [], clear: [] }>()
const summary = computed(() => batchSelectionSummary(props.batches))
</script>

<template>
  <div class="flex flex-none flex-wrap items-center gap-3 rounded-[9px] bg-info-soft px-4 py-2.5 text-[12.5px] text-ink-2">
    <span class="font-semibold text-ink">
      已选 {{ summary.batchCount }} 批 · {{ summary.applyCount }} 张申请 · 合计 ¥{{ money(summary.total) }}
    </span>
    <span class="flex-1" />
    <button
      class="btn primary sm"
      :disabled="saving || !!submitBlock"
      :title="submitBlock || undefined"
      @click="$emit('submit')"
    >
      批量提交
    </button>
    <button
      class="btn danger sm"
      :disabled="saving || !!deleteBlock"
      :title="deleteBlock || undefined"
      @click="$emit('remove')"
    >
      批量删除
    </button>
    <button
      class="text-[12.5px] font-semibold text-accent"
      :disabled="saving"
      @click="$emit('clear')"
    >
      取消选择
    </button>
    <div
      v-if="submitBlock || deleteBlock"
      class="w-full text-[11.5px] font-semibold text-down"
    >
      <span v-if="submitBlock">批量提交：{{ submitBlock }}</span>
      <span v-if="submitBlock && deleteBlock">　·　</span>
      <span v-if="deleteBlock">批量删除：{{ deleteBlock }}</span>
    </div>
  </div>
</template>
