<script setup lang="ts">
// 存量同月多笔记录选择器 (ticket 06): 不默认选中任何一笔, 经办人主动选择原记录逐笔更正;
// 已选后提供「切换记录」(是否放弃未保存内容由父层判脏确认).
import { computed } from 'vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import { entryModeLabel } from '@/biz/settleCustomer'
import type { SettleCustomerPeriod } from '@/data/settleCustomer'
import { money } from '@/utils/format'

const props = defineProps<{ periods: SettleCustomerPeriod[]; editingId: string }>()
const emit = defineEmits<{ select: [id: string]; back: [] }>()
const selected = computed(() => props.periods.find((p) => p.id === props.editingId) ?? null)
</script>

<template>
  <SettleModalCard
    tone="plain"
    body-class="space-y-2 px-3.5 py-2.5 text-[12.5px]"
  >
    <div class="flex flex-wrap items-center gap-2 text-ink-2">
      <span class="font-semibold text-ink">存量同月多笔</span>
      <span class="text-warn">存量同月多笔仅支持逐笔更正，不能再新增</span>
      <button
        v-if="editingId"
        type="button"
        class="btn xs ml-auto"
        @click="emit('back')"
      >
        切换记录
      </button>
    </div>
    <div
      v-if="!editingId"
      class="flex flex-wrap gap-2"
    >
      <button
        v-for="p in periods"
        :key="p.id"
        type="button"
        class="btn xs"
        @click="emit('select', p.id)"
      >
        #{{ p.id }} · {{ p.startOn || '日期待核实' }} ~ {{ p.endOn || '日期待核实' }} · {{ money(p.amount) }}
        · 创建人 {{ p.createdByName || '—' }} · 创建时间 {{ p.createdAt || '—' }}
        <span
          v-if="p.remark"
          class="ml-1"
        >· 结算说明 {{ p.remark }}</span>
        <span
          v-if="p.mode === 'gross'"
          class="badge ml-1"
        >{{ entryModeLabel(p.mode) }}</span>
        <span
          v-if="p.needsVerify"
          class="badge warn ml-1"
        >待核实</span>
        <span
          v-if="p.legacy"
          class="badge ml-1"
        >存量</span>
      </button>
    </div>
    <div
      v-else
      class="text-ink-2"
    >
      正在更正记录 #{{ editingId }} · 创建 {{ selected?.createdAt || '—' }}
    </div>
  </SettleModalCard>
</template>
