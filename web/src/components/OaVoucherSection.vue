<script setup lang="ts">
// 栅格内子标题行 (ADR 0023): 单张凭证栅格内 26px 浅色通栏分段条 (左 2.5px 湖蓝竖条 + 标题 + 可选说明)。
withDefaults(defineProps<{
  title: string
  desc?: string
}>(), {
  desc: '',
})
</script>

<template>
  <div class="oa-vsec">
    <div class="oa-vsec-title">
      <span
        class="oa-vsec-bar"
        aria-hidden="true"
      />
      <span>{{ title }}</span>
    </div>
    <span
      v-if="desc"
      class="oa-vsec-desc"
    >{{ desc }}</span>
    <slot />
  </div>
</template>
