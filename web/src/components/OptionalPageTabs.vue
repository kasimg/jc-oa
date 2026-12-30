<script setup lang="ts" generic="K extends string">
// 条件 PageTabs 包装：接入第二条 48px 竖栏 / 左侧 182px 筛选栏时仅输出无重复页签的容器；
// 独立挂载或项目详情内嵌时回退为横向 PageTabs，保持 100% 严格类型与零多余 DOM 属性。
import PageTabs from '@/components/PageTabs.vue'

defineProps<{
  enabled: boolean
  wrapperClass?: string
  tabs: readonly { key: K; label: string }[]
  active: K
  bounded?: boolean
  flush?: boolean
  badges?: (number | undefined)[]
}>()

const emit = defineEmits<{ select: [key: K] }>()
</script>

<template>
  <PageTabs
    v-if="enabled"
    :tabs="tabs"
    :active="active"
    :bounded="bounded"
    :flush="flush"
    :badges="badges"
    @select="emit('select', $event)"
  >
    <slot />
  </PageTabs>
  <div
    v-else
    :class="wrapperClass"
  >
    <slot />
  </div>
</template>
