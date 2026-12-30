<script setup lang="ts">
/**
 * 中心子页共享签条 (页面模板统一 刀0) —— 中心壳 TabCenter 退役后的签行件:
 * 数据单源 = router/centers.ts 的 CENTER_TABS (中心键 → 子页 name/label 清单), 激活态吃当前路由
 * route.name, 点击 push 目标子页名 (照 TabCenter.go 写法)。
 * 只画签条 (视觉复用 Tabs 分段控件, 不带内容区/min-h 地板); 页头与内容由子页自绘 PageHeader。
 */
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Tabs from '@/components/Tabs.vue'
import { CENTER_TABS } from '@/router/centers'
import { useTabActionHost } from '@/components/pageHeaderBridge'

const props = defineProps<{
  /** 中心容器键 (CENTER_TABS 的登记键: projects/org/personnel/attendance/stats) */
  center: keyof typeof CENTER_TABS
}>()

const route = useRoute()
const router = useRouter()
const actionHost = ref<HTMLElement | null>(null)
// 中心子页最顶层签行优先级高于页内二级 PageTabs
useTabActionHost(actionHost, 2)

const tabs = computed(() => CENTER_TABS[props.center] ?? [])
const labels = computed(() => tabs.value.map((t) => t.label))
const activeName = computed(() => String(route.name ?? ''))
/** 当前路由命中的签下标 (未命中 = -1, 无签激活) */
const idx = computed(() => tabs.value.findIndex((t) => t.name === activeName.value))

function onIdx(i: number): void {
  const hit = tabs.value[i]
  if (hit && hit.name !== activeName.value) void router.push({ name: hit.name })
}
</script>

<template>
  <div class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
    <Tabs
      :model-value="idx"
      :tabs="labels"
      @update:model-value="onIdx"
    />
    <div
      ref="actionHost"
      data-test="tab-row-actions"
      class="tab-row-acts ml-auto flex flex-wrap items-center justify-end gap-2 empty:hidden"
    />
  </div>
</template>
