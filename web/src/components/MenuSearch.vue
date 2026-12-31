<script setup lang="ts">
// 全局功能搜索 (⌘K 命令面板) — 2026-11-12 刀: 顶栏胶囊唤起居中浮层, 搜「菜单/功能入口」跳转。
// 数据源吃调用方已按会话权限过滤后的 MenuGroup[] (壳子负责过滤, 见 MainLayout)。
// 本组件不做任何权限判断 —— 搜索里看不见无权菜单是过滤在上游的必然结果, 不是第二真相。
// 不含 HIDDEN_PAGES (客户合同/银行流水): 有意藏起来的入口, 搜索不该把它们翻出来。
// 匹配 = 标题子串 + 组名命中整组, 大小写不敏感; 无拼音、无实体搜索 (以后要加是纯增量)。
import { computed, nextTick, onBeforeUnmount, onMounted, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Search, X } from 'lucide-vue-next'
import type { Component } from 'vue'
import type { MenuGroup } from '@/menus'

const props = defineProps<{ groups: MenuGroup[] }>()

const router = useRouter()

const open = shallowRef(false)
const query = shallowRef('')
/** 当前键盘选中项的路由 path (空串 = 无选中); 用 path 而非下标, 过滤后行位置会变 */
const activePath = shallowRef('')

/** 结果行: 组归属 + 菜单项; 与侧栏分组同序 (展平后按组铺) */
interface Row {
  group: string
  path: string
  title: string
  icon: Component
}

/** 空查询 = 全部可见菜单; 有关键字时标题或组名命中即留 (组名命中整组保留) */
const rows = computed<Row[]>(() => {
  const q = query.value.trim().toLowerCase()
  return props.groups.flatMap((g) => {
    const groupHit = g.title.toLowerCase().includes(q)
    const items = [...g.items, ...(g.children ?? []).flatMap((c) => c.items)]
      .filter((i) => !q || groupHit || i.title.toLowerCase().includes(q))
      .map((i) => ({ group: g.title, path: i.path, title: i.title, icon: i.icon }))
    return items
  })
})

/** 按组渲染 (组名小标题 + 组内行); 只在有行时才出组标题 */
const groupsView = computed(() => {
  const out: { title: string; rows: Row[] }[] = []
  for (const r of rows.value) {
    const last = out[out.length - 1]
    if (last && last.title === r.group) last.rows.push(r)
    else out.push({ title: r.group, rows: [r] })
  }
  return out
})

/** 过滤变化后选中项落到第一行: 键盘不预先选中时首击 ↑↓ 要能立刻生效 */
function resetActive(): void {
  activePath.value = rows.value[0]?.path ?? ''
}

function show(): void {
  open.value = true
  query.value = ''
  resetActive()
}

function hide(): void {
  open.value = false
}

function move(step: number): void {
  if (!rows.value.length) return
  const at = rows.value.findIndex((r) => r.path === activePath.value)
  const next = at < 0 ? 0 : (at + step + rows.value.length) % rows.value.length
  activePath.value = rows.value[next]?.path ?? ''
}

/** 跳转即收面板 (浮层留着会盖住目标页); 同页跳转也收 */
function go(row: Row | undefined): void {
  if (!row) return
  hide()
  void router.push(row.path)
}

function onQueryInput(e: Event): void {
  query.value = (e.target as HTMLInputElement).value
  resetActive()
}

/** 键盘: 面板开着才接管; 输入法组合中的 Enter 不算 (确认候选词) */
function onKeydown(e: KeyboardEvent): void {
  const comboK = e.key.toLowerCase() === 'k' && (e.metaKey || e.ctrlKey)
  if (!open.value) {
    if (comboK) {
      e.preventDefault()
      show()
    }
    return
  }
  if (comboK) {
    e.preventDefault()
    hide()
  } else if (e.key === 'Escape') {
    e.preventDefault()
    hide()
  } else if (e.key === 'ArrowDown') {
    e.preventDefault()
    move(1)
  } else if (e.key === 'ArrowUp') {
    e.preventDefault()
    move(-1)
  } else if (e.key === 'Enter' && !e.isComposing) {
    e.preventDefault()
    go(rows.value.find((r) => r.path === activePath.value))
  }
}

/** 悬浮层输入框 (唤起后自动聚焦, 直接打字) */
const inputEl = shallowRef<HTMLInputElement | null>(null)

// 面板是 v-if 挂载的, DOM 出现后一拍才拿得到 ref
watch(open, async (isOpen) => {
  if (!isOpen) return
  await nextTick()
  inputEl.value?.focus()
})

onMounted(() => {
  document.addEventListener('keydown', onKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('keydown', onKeydown)
})
</script>

<template>
  <!-- 顶栏胶囊: 不占输入焦点, 点击或 ⌘K/Ctrl+K 唤起面板; 窄屏只留图标 -->
  <button
    class="hidden h-9 items-center gap-2 rounded-[10px] border border-line bg-bg px-3 text-[13px] text-ink-3 transition-colors hover:text-ink md:flex"
    data-test="search-trigger"
    aria-label="搜索功能"
    @click="show"
  >
    <Search class="h-4 w-4" />
    <span>搜索</span>
    <kbd class="ml-1 rounded-[5px] border border-line bg-panel px-[5px] py-[1px] text-[11px] font-semibold">⌘K</kbd>
  </button>

  <!-- 命令面板: 遮罩不挂点击 (F1 站规), 关闭只走 Esc / × -->
  <div
    v-if="open"
    class="fixed inset-0 z-[var(--z-toast)] flex items-start justify-center bg-ink/35 pt-[12vh]"
    role="dialog"
    aria-modal="true"
    aria-label="搜索功能"
    data-test="search-panel"
  >
    <div
      class="w-[560px] max-w-[92vw] overflow-hidden rounded-[14px] border border-line bg-panel shadow-overlay"
      data-test="search-box"
    >
      <div class="flex items-center gap-2 border-b border-line px-4 py-3">
        <Search class="h-4 w-4 shrink-0 text-ink-3" />
        <input
          ref="inputEl"
          :value="query"
          class="min-w-0 flex-1 bg-transparent text-[13.5px] text-ink outline-none placeholder:text-ink-3"
          placeholder="搜索功能"
          aria-label="搜索功能"
          data-test="search-input"
          @input="onQueryInput"
        >
        <button
          class="icon-btn"
          aria-label="关闭搜索"
          data-test="search-close"
          @click="hide"
        >
          <X class="h-4 w-4" />
        </button>
      </div>

      <div class="max-h-[min(60vh,460px)] overflow-y-auto py-1">
        <template
          v-for="g in groupsView"
          :key="g.title"
        >
          <div
            class="px-4 pb-1 pt-2 text-[11.5px] font-semibold text-ink-3"
            data-test="search-group"
          >
            {{ g.title }}
          </div>
          <button
            v-for="r in g.rows"
            :key="r.path"
            class="flex w-full items-center gap-2 px-4 py-[7px] text-left text-[13px]"
            :class="r.path === activePath ? 'bg-panel-2 text-ink' : 'text-ink-2'"
            :data-active="r.path === activePath ? '1' : '0'"
            data-test="search-row"
            @click="go(r)"
            @mousemove="activePath = r.path"
          >
            <component
              :is="r.icon"
              class="h-4 w-4 shrink-0"
            />
            <span class="truncate">{{ r.title }}</span>
          </button>
        </template>
        <div
          v-if="!rows.length"
          class="px-4 py-6 text-center text-[13px] text-ink-3"
          data-test="search-empty"
        >
          没有匹配的功能
        </div>
      </div>
    </div>
  </div>
</template>
