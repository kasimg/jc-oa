<script lang="ts">
import type { Component } from 'vue'
import type { PaneJump } from '@/composables/usePaneJump'

/**
 * 密排 KPI 带（F153 · 甲方 0924-01#7-b「那些矩形的区域是否可以一行展示多个数据」）
 * 两布局档: strip（缺省）= 一行多格、格间竖分隔线、独立条（plain 用于嵌在卡片内部只留分隔线）;
 * chip = 每格独立细框小卡 + 自动流排, 15px 紧凑密度（抽屉/明细墙用, 外距由消费方给）。
 * 图标强制: item 未传 icon 时兜底 Activity 图标章（已传图标的调用方零改动）。
 * 格内 主值 + 单位 + 并列副值（subs）同行, 长说明落 foot 次行。
 * 视觉语言沿用「facts 行」（border-l 分隔 + num 大值）与原四卡的小图标章。
 * 样式统一 刀1 补下钻语义: item 带 jump = 可点 (↗ 跳签+筛选), 悬浮扩展信息走 v-oa-tip;
 * 点击只 emit pick, 跳签/清筛选的落地由页面接 usePaneJump (组件不碰签态)。
 * 页面模板统一 刀0 补同签本地筛选: item 带 key 且 key === active 的格点亮 (bg-accent-soft),
 * 点击 emit localPick(key) (单选互斥、再点取消由页面按 active 折转); 与 jump 通道互不相干, 同格可都发。
 */
export interface KpiStripItem {
  label: string
  value: string | number
  /** 主值单位（元 / 张 / % …），与主值同行 */
  unit?: string
  /** 并列副值（数据，已格式化），跟在单位后以「·」连接 */
  subs?: string[]
  tone?: '' | 'up' | 'down' | 'warn' | 'info' | 'accent' | 'mute'
  icon?: Component
  /** 图标章底色类，如 'bg-warn-soft'（缺省 bg-info-soft） */
  iconSoft?: string
  /** 图标章字色类，如 'text-warn'（缺省 text-accent） */
  iconText?: string
  /** 下钻语义（目标签 + 筛选补丁）；有才可点、才出 ↗ */
  jump?: PaneJump
  /** 同签本地筛选键（带 key 的格点击 emit localPick, 与 jump 独立） */
  key?: string
  /** 悬浮扩展文案（纯文本，v-oa-tip 不吃 HTML）；缺省按 主值+单位+副值 拼 */
  tip?: string
}
</script>

<script setup lang="ts">
import { Activity } from 'lucide-vue-next'

const props = withDefaults(defineProps<{
  items: KpiStripItem[]
  plain?: boolean
  /** 布局档: strip = 一条带（缺省）; chip = 独立细框小卡流排（15px 紧凑密度, 抽屉/明细墙） */
  layout?: 'strip' | 'chip'
  /** 当前选中的本地筛选键（缺省 '' = 未选）; 命中 item.key 的格点亮 */
  active?: string
}>(), { plain: false, layout: 'strip', active: '' })

const emit = defineEmits<{ pick: [jump: PaneJump], localPick: [key: string] }>()

/** 点击: 有 key 走 localPick (再点已选 = 取消); 有 jump 照旧走 pick (两条通道并存, 页面自行取舍) */
function onPick(it: KpiStripItem): void {
  if (it.key !== undefined) emit('localPick', it.key === props.active ? '' : it.key)
  if (it.jump) emit('pick', it.jump)
}

const TONE_CLS: Record<string, string> = {
  '': 'text-ink',
  up: 'text-up',
  down: 'text-down',
  warn: 'text-warn',
  info: 'text-info',
  accent: 'text-accent',
  mute: 'text-ink-3',
}

function toneCls(tone?: string): string {
  return TONE_CLS[tone ?? ''] ?? TONE_CLS[''] ?? ''
}

/** 悬浮文案: 显式 tip 优先, 否则把已有格内数据拼成一行 (不造新数据) */
function tipOf(it: KpiStripItem): string {
  if (it.tip) return it.jump ? `${it.tip} ↗` : it.tip
  const head = `${it.label} ${it.value}${it.unit ?? ''}`
  const tail = (it.subs ?? []).join(' · ')
  return `${tail ? `${head} · ${tail}` : head}${it.jump ? ' ↗' : ''}`
}

/** 点亮态: 有 key 且与 active 命中 (active 缺省 '' 时无 key 格不点亮) */
function isLit(it: KpiStripItem): boolean {
  return it.key !== undefined && it.key === props.active
}

/** 有下钻或有本地筛选键 = 可点 (光标提示; 点击行为见 onPick) */
function clickable(it: KpiStripItem): boolean {
  return it.jump !== undefined || it.key !== undefined
}
</script>

<template>
  <div
    v-if="layout === 'chip'"
    class="kpi-chips grid grid-cols-[repeat(auto-fill,minmax(130px,1fr))] gap-2.5"
  >
    <div
      v-for="it in items"
      :key="it.label"
      v-oa-tip="tipOf(it)"
      class="kpi-chip rounded-[10px] border border-line px-2.5 py-2"
      :class="[clickable(it) ? 'cursor-pointer' : '', isLit(it) ? 'bg-accent-soft' : '']"
      @click="onPick(it)"
    >
      <div class="flex items-center gap-1.5 text-[11.5px] text-ink-3">
        <span
          class="inline-flex h-5 w-5 shrink-0 items-center justify-center rounded-[6px]"
          :class="[it.iconSoft ?? 'bg-info-soft', it.iconText ?? 'text-accent']"
        ><component
          :is="it.icon ?? Activity"
          class="h-3 w-3"
        /></span>
        <span>{{ it.label }}<span
          v-if="it.jump"
          class="ml-1 text-accent"
        >↗</span></span>
      </div>
      <div class="mt-1 flex flex-wrap items-baseline gap-x-1.5 gap-y-0.5">
        <span
          class="num text-[15px] font-bold leading-none"
          :class="toneCls(it.tone)"
        >{{ it.value }}</span>
        <span
          v-if="it.unit"
          class="text-[11.5px] text-ink-3"
        >{{ it.unit }}</span>
        <span
          v-for="s in it.subs ?? []"
          :key="s"
          class="text-[11.5px] font-semibold text-ink-2"
        >· {{ s }}</span>
      </div>
    </div>
  </div>
  <div
    v-else
    class="flex flex-wrap"
    :class="plain ? '' : 'mt-4 rounded-[10px] border border-line bg-panel px-1.5 py-1.5'"
  >
    <div
      v-for="(it, i) in items"
      :key="it.label"
      v-oa-tip="tipOf(it)"
      class="min-w-[172px] flex-1 px-4 py-[10px]"
      :class="[i > 0 ? 'border-l border-line' : '', clickable(it) ? 'cursor-pointer' : '', isLit(it) ? 'bg-accent-soft' : '']"
      @click="onPick(it)"
    >
      <div class="flex items-center gap-2 text-[12.5px] text-ink-3">
        <span
          class="inline-flex h-[22px] w-[22px] shrink-0 items-center justify-center rounded-[7px]"
          :class="[it.iconSoft ?? 'bg-info-soft', it.iconText ?? 'text-accent']"
        ><component
          :is="it.icon ?? Activity"
          class="h-[13px] w-[13px]"
        /></span>
        <span>{{ it.label }}<span
          v-if="it.jump"
          class="ml-1 text-accent"
        >↗</span></span>
      </div>
      <div class="mt-[7px] flex flex-wrap items-baseline gap-x-1.5 gap-y-0.5">
        <span
          class="num text-[21px] font-bold leading-none"
          :class="toneCls(it.tone)"
        >{{ it.value }}</span>
        <span
          v-if="it.unit"
          class="text-[12px] text-ink-3"
        >{{ it.unit }}</span>
        <span
          v-for="s in it.subs ?? []"
          :key="s"
          class="text-[12px] font-semibold text-ink-2"
        >· {{ s }}</span>
      </div>
    </div>
  </div>
</template>
