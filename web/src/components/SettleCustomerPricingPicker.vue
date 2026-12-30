<script setup lang="ts">
// 客户结算「添加计价项」触发器与候选面板 (ticket 09): 默认仅展示启用项, 更正时可主动勾选显示已停用项
// 补录历史工作; 已出现在当前记录的计价项不重复列出 (同项增加一行走「同项加一行」)。
import { computed, ref } from 'vue'
import type { SettleCustomerPricingOption } from '@/data/settleCustomer'

const props = defineProps<{
  options: SettleCustomerPricingOption[]
  used: string[]
  canRevealDisabled: boolean
}>()
const emit = defineEmits<{
  pick: [option: SettleCustomerPricingOption]
}>()

const open = ref(false)
const showDisabled = ref(false)
const usedSet = computed(() => new Set(props.used))
const visibleOptions = computed(() => props.options.filter((o) => {
  if (usedSet.value.has(keyOf(o))) return false
  if (o.disabled && !(props.canRevealDisabled && showDisabled.value)) return false
  return true
}))

function keyOf(o: SettleCustomerPricingOption): string {
  return o.customerPricingId.trim() || o.pricingKey
}

function optionText(o: SettleCustomerPricingOption): string {
  const head = [o.customerStageName || o.customerStageId || '未归类', o.type, o.unit, o.queue, o.pricingRemark]
    .filter((v) => v.trim() !== '').join(' · ')
  return o.disabled ? `${head}（已停用）` : head
}

function pick(o: SettleCustomerPricingOption): void {
  emit('pick', o)
  open.value = false
}
</script>

<template>
  <div class="flex flex-wrap items-center gap-2">
    <button
      type="button"
      class="btn xs"
      @click="open = !open"
    >
      添加计价项
    </button>
  </div>
  <div
    v-if="open"
    class="rounded border border-line bg-panel-2 p-2"
    aria-label="计价项候选"
  >
    <div class="flex flex-wrap items-center justify-between gap-2 px-1 pb-2">
      <span class="text-[12.5px] font-semibold text-ink">选择计价项</span>
      <div class="flex items-center gap-3">
        <label
          v-if="canRevealDisabled"
          class="flex items-center gap-1 text-[12.5px] text-ink-2"
        >
          <input
            v-model="showDisabled"
            type="checkbox"
            class="h-4 w-4 accent-accent"
            aria-label="显示已停用项"
          > 显示已停用项
        </label>
        <button
          type="button"
          class="btn xs"
          @click="open = false"
        >
          收起
        </button>
      </div>
    </div>
    <div
      v-if="visibleOptions.length"
      class="flex flex-wrap gap-2"
    >
      <button
        v-for="o in visibleOptions"
        :key="keyOf(o)"
        type="button"
        class="btn xs"
        @click="pick(o)"
      >
        {{ optionText(o) }}
      </button>
    </div>
    <div
      v-else
      class="px-1 py-1 text-[12.5px] text-ink-3"
    >
      暂无可添加的计价项
    </div>
  </div>
</template>
