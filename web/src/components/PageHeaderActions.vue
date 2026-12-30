<script setup lang="ts">
// 页头动作组单源: 签级槽 (#tab-actions) + 运行时双非空才出现的竖线 + 页面级槽 (默认槽)。
// 供 PageHeader 详情态 / 仅返回链态 / 常规态复用，消除三处重复模板。
defineProps<{
  hasTabActions: boolean
  extraClass?: string
}>()
</script>

<template>
  <div
    class="ph-acts flex flex-wrap items-center justify-end gap-2"
    :class="extraClass"
  >
    <div
      v-if="hasTabActions"
      class="ph-tab-acts flex items-center gap-2 empty:hidden"
    >
      <slot name="tab-actions" />
    </div>
    <span class="ph-sep hidden h-[22px] w-px bg-line-2" />
    <div class="ph-page-acts flex items-center gap-2 empty:hidden">
      <slot />
    </div>
  </div>
</template>
