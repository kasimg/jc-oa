<script setup lang="ts">
// 数值/金额列表头筛选面板: 常用快捷条件 + 最小/最大区间输入（支持严格不等号）
defineProps<{
  min: string
  max: string
  minExcl?: boolean
  maxExcl?: boolean
}>()

const emit = defineEmits<{
  'update:min': [v: string]
  'update:max': [v: string]
  'update:minExcl': [v: boolean]
  'update:maxExcl': [v: boolean]
  submit: []
}>()

function setRange(minVal: string, maxVal: string, minExclVal = false, maxExclVal = false): void {
  emit('update:min', minVal)
  emit('update:max', maxVal)
  emit('update:minExcl', minExclVal)
  emit('update:maxExcl', maxExclVal)
}

function onMinInput(v: string): void {
  emit('update:minExcl', false)
  emit('update:min', v)
}

function onMaxInput(v: string): void {
  emit('update:maxExcl', false)
  emit('update:max', v)
}
</script>

<template>
  <div class="space-y-2.5">
    <div class="flex flex-wrap gap-1.5">
      <button
        type="button"
        class="rounded-[6px] border border-line bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2 hover:border-accent/40 hover:text-accent"
        @click="setRange('0', '', true, false)"
      >
        大于 0
      </button>
      <button
        type="button"
        class="rounded-[6px] border border-line bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2 hover:border-accent/40 hover:text-accent"
        @click="setRange('0', '0', false, false)"
      >
        等于 0
      </button>
      <button
        type="button"
        class="rounded-[6px] border border-line bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2 hover:border-accent/40 hover:text-accent"
        @click="setRange('', '0', false, true)"
      >
        小于 0
      </button>
    </div>
    <div class="grid grid-cols-2 gap-2 text-[12px]">
      <label class="block">
        <span class="mb-1 block text-ink-3">{{ minExcl ? '大于（不含）' : '最小值' }}</span>
        <input
          type="number"
          step="any"
          class="inp h-8 text-[12.5px]"
          placeholder="不限"
          :value="min"
          @input="onMinInput(($event.target as HTMLInputElement).value)"
          @keydown.enter.prevent="emit('submit')"
        >
      </label>
      <label class="block">
        <span class="mb-1 block text-ink-3">{{ maxExcl ? '小于（不含）' : '最大值' }}</span>
        <input
          type="number"
          step="any"
          class="inp h-8 text-[12.5px]"
          placeholder="不限"
          :value="max"
          @input="onMaxInput(($event.target as HTMLInputElement).value)"
          @keydown.enter.prevent="emit('submit')"
        >
      </label>
    </div>
  </div>
</template>
