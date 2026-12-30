<script setup lang="ts">
// 经营看板可下钻金额格: 字段被服务端隐藏或缺失出 — (不可点); 否则千分位金额按钮触发下钻.
import { operatingMoney } from '@/biz/operating'

const props = withDefaults(defineProps<{
  value: string
  field: string
  hidden?: string[]
  label?: string
  testKey?: string
}>(), { hidden: () => [], label: '', testKey: '' })

const emit = defineEmits<{ drill: [] }>()

function onClick(): void {
  emit('drill')
}
</script>

<template>
  <button
    v-if="!hidden.includes(field) && value !== ''"
    type="button"
    class="tabular-nums text-accent hover:underline"
    :data-test="`amount-${testKey || field}`"
    :title="`下钻查看 ${label || field} 来源单据`"
    @click.stop="onClick"
  >
    {{ operatingMoney(props.value) }}
  </button>
  <span
    v-else
    class="text-ink-3"
    :data-test="`amount-${testKey || field}-empty`"
  >—</span>
</template>
