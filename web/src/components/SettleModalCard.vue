<script setup lang="ts">
// 结算域宽弹窗共享语义卡片容器 (2026-12-30):
// 三种语义变体:
// - table: 主表白卡 (12px 圆角细灰框白底，打印去圆角与裁切)
// - accent: 经营/执行对照卡 (10px 圆角青蓝浅边渐变头 + 展开纯白体)
// - plain: 附属信息/折叠卡 (10px 圆角细灰框白底，不裁切悬浮浮卡)
// 内置可选折叠头/内容区交互 (collapsible 时支持点击与 Enter/Space 切换)。
import { computed } from 'vue'
import { ChevronDown, ChevronUp } from 'lucide-vue-next'

const expanded = defineModel<boolean>('expanded', { default: false })

const props = withDefaults(defineProps<{
  tone?: 'table' | 'accent' | 'plain'
  collapsible?: boolean
  expandLabel?: string
  collapseLabel?: string
  hideToggleLabel?: boolean
  headerClass?: string
  bodyClass?: string
  /** 有错或需提示时强制展示内容体 (忽略折叠收起态) */
  forceBody?: boolean
}>(), {
  tone: 'plain',
  collapsible: false,
  expandLabel: '展开',
  collapseLabel: '收起',
  hideToggleLabel: false,
  headerClass: '',
  bodyClass: '',
  forceBody: false,
})

const rootCls = computed(() => {
  if (props.tone === 'table') {
    return 'overflow-hidden rounded-[12px] border border-line-2 bg-bg print:overflow-visible print:rounded-none print:border-ink/30'
  }
  if (props.tone === 'accent') {
    return 'overflow-hidden rounded-[10px] border border-accent/25 bg-gradient-to-r from-accent/[0.055] to-up/[0.03]'
  }
  return 'rounded-[10px] border border-line-2 bg-bg print:border-ink/25'
})

const bodyDividerCls = computed(() => {
  if (props.tone === 'accent') return 'border-t border-accent/15 bg-bg'
  if (props.tone === 'plain') return 'rounded-b-[10px] border-t border-line bg-bg'
  return 'border-t border-line'
})

function toggle(): void {
  if (!props.collapsible) return
  expanded.value = !expanded.value
}
</script>

<template>
  <div :class="rootCls">
    <template v-if="$slots.header">
      <div
        v-if="collapsible"
        class="flex cursor-pointer select-none items-center gap-x-3 px-3.5 py-2 text-[12px]"
        :class="[tone === 'plain' ? 'rounded-[10px] bg-page/55' : '', headerClass]"
        role="button"
        tabindex="0"
        :aria-expanded="expanded"
        @click="toggle()"
        @keydown.enter.prevent="toggle()"
        @keydown.space.prevent="toggle()"
      >
        <slot
          name="header"
          :expanded="expanded"
          :toggle="toggle"
        />
        <span
          v-if="!hideToggleLabel"
          class="ml-auto inline-flex shrink-0 items-center gap-0.5 font-semibold print:hidden"
          :class="tone === 'accent' ? 'text-accent' : 'text-ink-2'"
        >
          {{ expanded ? collapseLabel : expandLabel }}
          <ChevronUp
            v-if="expanded"
            class="h-3.5 w-3.5"
          />
          <ChevronDown
            v-else
            class="h-3.5 w-3.5"
          />
        </span>
      </div>
      <div
        v-else
        class="flex items-center gap-x-3 px-3.5 py-2 text-[12px]"
        :class="headerClass"
      >
        <slot
          name="header"
          :expanded="expanded"
          :toggle="toggle"
        />
      </div>
    </template>

    <div
      v-if="$slots.default && (!$slots.header || !collapsible || expanded || forceBody)"
      :class="[$slots.header ? bodyDividerCls : '', bodyClass]"
    >
      <slot
        :expanded="expanded"
        :toggle="toggle"
      />
    </div>
  </div>
</template>
