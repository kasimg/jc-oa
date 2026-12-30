<script setup lang="ts" generic="T extends string">
/**
 * 页签行公用构件: 视觉单源 = components/Tabs.vue 分段签 (2026-10-26 三次拷问定的分段签
 * 于 2026-11-16 复审被 T3 分段控件取代 —— 更早 btn 药丸签和按钮长得一样, 已废)。本构件只补两件事:
 * key 化泛型签清单 (T 贯通各壳 TabKey, 选中回抛 key 而非下标) 与签行下内容区版式
 * (mt-5 照 Tabs 消费先例 + min-h 钉切签页面总高)。面板走默认槽 (v-if/v-else-if 链原样
 * 搬入); 弹窗/抽屉/确认框是页级浮层, 留在组件外。
 * bounded (列表控件统一刀 2026-11-09; 2026-12-29 列表密度改造后常规 .page-bounded 改为整页纵滚):
 * 根与内容区转 flex 列让收缩链穿透到 OaTable (分栏定高页 .page-split-bounded 仍靠此链内滚); 不传 = 原块级版式。
 * flush (薪酬菜单重组刀3 切片1, 页内二级签用): 内容区去掉 min-h-[560px] 下限 —— 两级签嵌套时
 * 外层已给页面总高地板, 内层再要一份就把「短签不塌陷」变成「矮屏顶出页面」(表尾分页条被挤出帽外)。
 * fill (页面模板统一 刀0): 内容自己撑高、不垫底部空白 —— 优先级最高, 与 flush 同形去地板;
 * 用于内容高度由自身决定、不需要钉总高防塌陷的页 (短签不垫 560px 空档)。
 */
import { computed, ref } from 'vue'
import Tabs from '@/components/Tabs.vue'
import { useTabActionHost } from '@/components/pageHeaderBridge'

const props = defineProps<{
  /** 签清单 (key 稳定标识, label 显示文案); readonly 容纳 as const 清单 */
  tabs: readonly { key: T; label: string }[]
  /** 当前签 key */
  active: T
  /** 列表页 (.page-bounded / .page-split-bounded) 传: 收缩链穿透内容区 */
  bounded?: boolean
  /** 页内二级签传: 内容区不设 min-h 地板 (总高地板归外层一级签) */
  flush?: boolean
  /** 内容自己撑高、不垫底部空白 (优先级最高; 不传 = 原 min-h-[560px] 版式) */
  fill?: boolean
  /** 各签角标 (下标对齐 tabs), 透传内部 Tabs; 无角标的签留 undefined */
  badges?: (number | undefined)[]
}>()

const emit = defineEmits<{ select: [key: T] }>()

const actionHost = ref<HTMLElement | null>(null)
// 页内二级签 (flush) 不抢页头动作宿主，保证按钮始终落在最顶层页签行
if (!props.flush) {
  useTabActionHost(actionHost, 1)
}

const labels = computed(() => props.tabs.map((t) => t.label))
const idx = computed({
  get: () => props.tabs.findIndex((t) => t.key === props.active),
  set: (i: number) => {
    const hit = props.tabs[i]
    if (hit) emit('select', hit.key)
  },
})

/** 内容区版式: fill (内容自撑高) 优先去地板; flush (页内二级签) 同形; 其余照原两档 */
const bodyClass = computed(() => {
  if (props.fill || props.flush) return 'mt-2.5 flex min-h-0 flex-col gap-2.5'
  return props.bounded ? 'mt-2.5 flex min-h-[560px] flex-col gap-2.5' : 'mt-2.5 min-h-[560px] space-y-3'
})
</script>

<template>
  <div :class="bounded || fill || flush ? 'flex min-h-0 flex-col' : ''">
    <div class="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
      <Tabs
        v-model="idx"
        :tabs="labels"
        :badges="badges"
      />
      <div
        v-if="!flush"
        ref="actionHost"
        data-test="tab-row-actions"
        class="tab-row-acts ml-auto flex flex-wrap items-center justify-end gap-2 empty:hidden"
      />
    </div>
    <!-- 内容区: mt-2.5 收紧三级/四级签两行间距; min-h 钉切签页面总高 —— 短签不塌陷, 滚动条不跳;
         bounded 时 min-h 兼作收缩下限 (视口过矮回落全局滚动, 不压扁); flush (页内二级签) 去掉地板, 总高归外层一级签 -->
    <div :class="bodyClass">
      <slot />
    </div>
  </div>
</template>
