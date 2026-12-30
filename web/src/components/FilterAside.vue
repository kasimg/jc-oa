<script lang="ts">
/** 筛选分组: 公共层不吃任何域筛选形状 (红线 A13), 调用方自己映射 */
export interface AsideGroup {
  key: string
  title: string
  options: string[]
  /** 选项行尾注记 (如「3 个项目」) */
  note?: (opt: string) => string
}
</script>

<script setup lang="ts">
import { computed, shallowRef } from 'vue'
import { ChevronsLeft, ChevronsRight, Search } from 'lucide-vue-next'
import NotifyBadge from '@/components/NotifyBadge.vue'

// 看板签左栏快速筛选: 组折叠 + 项搜索 + 整栏收窄; 组内不做不限/全选/清空 (全景 FilterAside 档无)
// 2026-11-16 三轮重画: 收起态窄条整条可点展开 (此前只剩 18px 字符 › 可点, 用户找不到入口),
// 箭头一律 lucide; 组件不加 scoped 样式, 观感全走 utility + 令牌 (本仓 scoped 禁 @apply)。
const props = defineProps<{ groups: AsideGroup[] }>()

const selected = defineModel<Record<string, string[]>>('selected', { default: () => ({}) })

const q = shallowRef('')
const rail = shallowRef(false)
const collapsedGroups = shallowRef<Set<string>>(new Set())

const kw = computed(() => q.value.trim().toLowerCase())

/** 命中组名 = 整组显示; 否则按选项词面过滤; 两组都没命中则整组隐藏 */
const shownGroups = computed(() => {
  const k = kw.value
  if (!k) return props.groups
  return props.groups.filter((g) => g.title.toLowerCase().includes(k) || g.options.some((o) => o.toLowerCase().includes(k)))
})

function optsOf(g: AsideGroup): string[] {
  const k = kw.value
  if (!k || g.title.toLowerCase().includes(k)) return g.options
  return g.options.filter((o) => o.toLowerCase().includes(k))
}

const pickedCount = computed(() => Object.values(selected.value).reduce((n, arr) => n + arr.length, 0))

function isOn(key: string, opt: string): boolean {
  return (selected.value[key] ?? []).includes(opt)
}

function toggleOpt(key: string, opt: string): void {
  const cur = selected.value[key] ?? []
  selected.value = {
    ...selected.value,
    [key]: cur.includes(opt) ? cur.filter((x) => x !== opt) : [...cur, opt],
  }
}

function toggleGroup(key: string): void {
  const next = new Set(collapsedGroups.value)
  if (next.has(key)) next.delete(key)
  else next.add(key)
  collapsedGroups.value = next
}

function clearAll(): void {
  selected.value = {}
}
</script>

<template>
  <!-- 收起态: 40px 窄条, 整条即按钮 (点任意处展开), 顶部图标钮给明确入口 -->
  <button
    v-if="rail"
    type="button"
    class="card flex w-10 cursor-pointer flex-col items-center gap-2.5 py-2.5 text-[11.5px] text-ink-2 transition-colors hover:bg-panel-2"
    aria-label="展开筛选栏"
    @click="rail = false"
  >
    <span class="grid h-7 w-7 place-items-center rounded-[7px] bg-accent-soft text-accent">
      <ChevronsRight class="h-[15px] w-[15px]" />
    </span>
    <span class="relative font-bold">筛<NotifyBadge
      v-if="pickedCount > 0"
      class="absolute -right-3 -top-2"
      :count="pickedCount"
    /></span>
  </button>
  <div
    v-else
    class="card px-3 py-3"
  >
    <div class="mb-2.5 flex items-center gap-1.5">
      <span class="relative flex-1">
        <Search class="absolute left-[9px] top-1/2 h-[15px] w-[15px] -translate-y-1/2 text-ink-3" />
        <input
          v-model="q"
          class="inp h-7 pl-9 text-[11.5px]"
          placeholder="筛选项…"
        >
      </span>
      <button
        v-if="pickedCount > 0"
        type="button"
        class="btn warn xs min-w-0"
        @click="clearAll"
      >
        清空
      </button>
    </div>
    <div
      v-for="g in shownGroups"
      :key="g.key"
      class="mb-3 last:mb-0"
    >
      <button
        type="button"
        class="mb-1.5 flex w-full cursor-pointer items-center gap-1.5 text-[11.5px] font-bold text-ink-3 hover:text-ink-2"
        @click="toggleGroup(g.key)"
      >
        {{ g.title }}
        <ChevronsLeft
          class="h-3 w-3 transition-transform"
          :class="{ 'rotate-[-90deg]': collapsedGroups.has(g.key) }"
        />
      </button>
      <div
        v-if="!collapsedGroups.has(g.key)"
        class="grid gap-0.5 text-[12.5px] text-ink-2"
      >
        <label
          v-for="o in optsOf(g)"
          :key="o"
          class="flex cursor-pointer items-center gap-1.5 rounded-[6px] px-1.5 py-[5px] transition-colors hover:bg-panel-2"
          :class="isOn(g.key, o) ? 'bg-accent-soft text-accent' : ''"
        >
          <input
            type="checkbox"
            class="h-4 w-4 shrink-0 accent-accent"
            :checked="isOn(g.key, o)"
            @change="toggleOpt(g.key, o)"
          >
          <span class="truncate">{{ o }}</span>
          <span
            v-if="g.note"
            class="ml-auto shrink-0 text-[11px] text-ink-3"
          >{{ g.note(o) }}</span>
        </label>
      </div>
    </div>
    <div
      v-if="!shownGroups.length"
      class="py-1 text-[11.5px] text-ink-3"
    >
      没有匹配项
    </div>
    <button
      type="button"
      class="mt-2 flex w-full cursor-pointer items-center justify-center gap-1 border-t border-line pt-2 text-[11px] text-ink-3 hover:text-ink-2"
      @click="rail = true"
    >
      <ChevronsLeft class="h-3 w-3" /> 收起
    </button>
  </div>
</template>
