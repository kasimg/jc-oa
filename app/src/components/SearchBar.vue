<script setup lang="ts">
const props = defineProps<{ modelValue: string; placeholder?: string }>();
const emit = defineEmits<{ "update:modelValue": [value: string] }>();

// wd-search 直接 emit 字符串（组件实测 payload，红线 B2）：按对象解包会把 keyword 写成 undefined，
// filtered 里 .trim() 当场崩——四个列表页共用本组件，改一处全修（2026-10-27 真机教训）。
function onInput(value: string): void {
  emit("update:modelValue", value);
}
</script>

<template>
  <view class="search">
    <wd-search
      :model-value="props.modelValue"
      :placeholder="props.placeholder ?? '搜索'"
      hide-cancel
      custom-class="search__inner"
      @update:model-value="onInput"
    />
  </view>
</template>

<style scoped>
.search {
  width: 100%;
}

.search :deep(.search__inner) {
  background-color: var(--oa-color-surface);
  border-radius: var(--oa-radius-pill);
}
</style>
