<script setup lang="ts">
// 页头 — 全站唯一标题件 (手写页头由 tests/page-skeleton.test.ts 禁绝)。
// 2026-12-29 UI 优化: 常规页不再重复渲染与顶栏面包屑同名的 h1；
//   - 详情态 (detail / subtitle / #title-side / back 且未传 hideTitle) 保留完整 h1 标题区与原位动作；
//   - 常规页有顶层页签行 (CenterTabs / PageTabs) 时，动作钮经 Teleport 并入页签行最右侧同排；
//   - 常规页无页签时，有动作钮保留紧凑右对齐动作行，无动作钮 (main.css :has/:empty) 不占任何高度。
//   - hideTitle (如「填报总览」) 隐去 h1 但保留返回链与右侧动作。
// 动作宿主: 标题行右侧钉最右 = 页面级 (默认槽, 常驻); #tab-actions = 签级 (排页面级左侧, 双槽均有实体内容时竖线分隔)。
import { useSlots } from 'vue'
import { RouterLink } from 'vue-router'
import { ArrowLeft } from 'lucide-vue-next'
import PageHeaderActions from '@/components/PageHeaderActions.vue'
import { useTabActionTarget } from '@/components/pageHeaderBridge'

const props = defineProps<{
  title: string
  /** 返回链落地路径 (详情页, push 列表页); 缺省不渲染 */
  back?: string
  /** 返回链词面 (缺省「返回列表」; 供应商身份分流等特殊落点可点名) */
  backText?: string
  /** 标题下一行副文案 (详情页的 id/负责人行) */
  subtitle?: string
  /** 详情页形态: 返回图标钮与标题同行最左 */
  detail?: boolean
  /** 显式隐去 h1（保留返回链与动作区，用于「填报总览」等面包屑已含页名的页） */
  hideTitle?: boolean
}>()

const slots = useSlots()
const tabActionTarget = useTabActionTarget()

// 动态槽存在性不进 computed: slot 表变化不走响应触发，以下判定全部在渲染期现算
function hasSlot(name: string): boolean {
  return slots[name] !== undefined
}

function isShowTitle(): boolean {
  return Boolean(props.detail)
    || Boolean(props.subtitle)
    || hasSlot('title-side')
    || (Boolean(props.back) && !props.hideTitle)
}

function hasAnyActionSlot(): boolean {
  return hasSlot('tab-actions') || hasSlot('default')
}

function currentTeleportTarget(): HTMLElement | null {
  return !isShowTitle() && !props.back ? tabActionTarget.value : null
}
</script>

<template>
  <!-- 详情态: 保留完整实体标题区（实体名 / 返回钮 / 状态徽标 / 副标题 / 原位动作） -->
  <div
    v-if="isShowTitle()"
    :class="detail ? 'flex items-center justify-between gap-4' : 'flex items-end justify-between gap-4'"
  >
    <div class="min-w-0">
      <RouterLink
        v-if="back && !detail"
        :to="back"
        class="mb-1 inline-flex items-center gap-1 text-[12px] text-ink-3 transition-colors hover:text-accent"
      >
        <ArrowLeft class="h-3 w-3" />{{ backText ?? '返回列表' }}
      </RouterLink>
      <div class="flex flex-wrap items-center gap-2.5">
        <RouterLink
          v-if="detail && back"
          v-oa-tip="backText ?? '返回列表'"
          :to="back"
          :aria-label="backText ?? '返回列表'"
          class="btn sm oa-act shrink-0"
        >
          <ArrowLeft class="h-[15px] w-[15px]" />
        </RouterLink>
        <h1 class="page-title mt-0 text-[21px] font-bold tracking-[-.02em] text-ink">
          {{ title }}
        </h1>
        <slot name="title-side" />
      </div>
      <div
        v-if="subtitle"
        class="mt-1 text-[12.5px] text-ink-3"
      >
        {{ subtitle }}
      </div>
    </div>
    <PageHeaderActions
      :has-tab-actions="hasSlot('tab-actions')"
      extra-class="shrink-0"
    >
      <template
        v-if="hasSlot('tab-actions')"
        #tab-actions
      >
        <slot name="tab-actions" />
      </template>
      <slot />
    </PageHeaderActions>
  </div>

  <!-- 隐去标题但保留返回链（如「填报总览」） -->
  <div
    v-else-if="back"
    class="flex items-center justify-between gap-4"
  >
    <RouterLink
      :to="back"
      class="inline-flex items-center gap-1 text-[12.5px] text-ink-3 transition-colors hover:text-accent"
    >
      <ArrowLeft class="h-3.5 w-3.5" />{{ backText ?? '返回列表' }}
    </RouterLink>
    <PageHeaderActions
      v-if="hasAnyActionSlot()"
      :has-tab-actions="hasSlot('tab-actions')"
      extra-class="shrink-0"
    >
      <template
        v-if="hasSlot('tab-actions')"
        #tab-actions
      >
        <slot name="tab-actions" />
      </template>
      <slot />
    </PageHeaderActions>
  </div>

  <!-- 常规无标题页: 有页签宿主时 Teleport 到页签行最右侧；无页签时原地渲染紧凑右对齐动作行 (空则 CSS 隐藏零高度) -->
  <Teleport
    v-else-if="hasAnyActionSlot()"
    :to="currentTeleportTarget() ?? 'body'"
    :disabled="!currentTeleportTarget()"
  >
    <PageHeaderActions
      :has-tab-actions="hasSlot('tab-actions')"
      :extra-class="currentTeleportTarget() ? 'shrink-0' : ''"
    >
      <template
        v-if="hasSlot('tab-actions')"
        #tab-actions
      >
        <slot name="tab-actions" />
      </template>
      <slot />
    </PageHeaderActions>
  </Teleport>
</template>
