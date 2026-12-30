<script setup lang="ts">
// 看板三组 checkbox 筛选面板（F10，/board /boardfin 共用）：每组 组名+不限态+全选/清空+搜索框+内滚列表
// 「改完点刷新才查」语义由父级管：本组件只改草稿值（v-model），不触发查询
// UI7 副注：选项行尾随 g.note(o) 注记（客户=项目数量:n / PM=按状态分类 7 态），EllipsisText 省略+悬浮
import { ref } from 'vue'
import EllipsisText from '@/components/EllipsisText.vue'
import type { BoardSel, FilterGroup } from '@/data/boards'

defineProps<{ groups: FilterGroup[] }>()

/** 三组草稿筛选值 (v-model): 本组件只改草稿值, 「改完点刷新才查」由父级管 */
const model = defineModel<BoardSel>({ required: true })

const searches = ref<Record<string, string>>({})

function sel(key: keyof BoardSel & string): string[] {
  return model.value[key]
}
function setSel(key: keyof BoardSel & string, next: string[]): void {
  model.value = { ...model.value, [key]: next }
}
function toggle(key: keyof BoardSel & string, opt: string): void {
  const cur = sel(key)
  setSel(key, cur.includes(opt) ? cur.filter((x) => x !== opt) : [...cur, opt])
}
function filtered(g: FilterGroup): string[] {
  const q = (searches.value[g.key] ?? '').trim().toLowerCase()
  return q ? g.options.filter((o) => o.toLowerCase().includes(q)) : g.options
}
function stateWord(g: FilterGroup): string {
  const n = sel(g.key).length
  if (n === 0) return '不限'
  if (n >= g.options.length) return '全部'
  return `已选 ${n}`
}
</script>

<template>
  <div class="grid grid-cols-1 gap-3 md:grid-cols-3">
    <div
      v-for="g in groups"
      :key="g.key"
      class="rounded-[10px] bg-panel-2 px-3 py-2.5"
    >
      <div class="flex items-center gap-2">
        <span class="text-[13px] font-bold">{{ g.label }}</span>
        <span class="text-[12px] text-ink-3">{{ stateWord(g) }}</span>
        <span class="flex-1" />
        <button
          class="text-[12px] text-accent hover:underline"
          @click="setSel(g.key, [...g.options])"
        >
          全选
        </button>
        <button
          class="text-[12px] text-accent hover:underline"
          @click="setSel(g.key, [])"
        >
          清空
        </button>
      </div>
      <input
        v-model="searches[g.key]"
        type="text"
        class="inp mt-2 bg-bg"
        :placeholder="g.searchPh"
      >
      <div class="mt-1.5 max-h-[108px] overflow-y-auto">
        <label
          v-for="o in filtered(g)"
          :key="o"
          class="flex cursor-pointer items-center gap-2 rounded-sm px-0.5 py-[3px] text-[13px] text-ink-2 hover:bg-bg"
        >
          <input
            type="checkbox"
            class="h-4 w-4 accent-accent"
            :checked="sel(g.key).includes(o)"
            @change="toggle(g.key, o)"
          >
          <span class="truncate">{{ o }}</span>
          <EllipsisText
            v-if="g.note"
            class="min-w-0 max-w-[60%] shrink text-[11.5px] text-ink-3"
            :text="g.note(o)"
          />
        </label>
        <div
          v-if="!filtered(g).length"
          class="px-0.5 py-1 text-[12px] text-ink-3"
        >
          没有匹配项
        </div>
      </div>
    </div>
  </div>
</template>
