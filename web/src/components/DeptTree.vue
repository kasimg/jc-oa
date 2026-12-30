<script lang="ts">
/** 树节点最小接口: 公共层不吃任何域树形状 (红线 A13), 调用方自己映射 */
export interface DeptTreeNode { id: string; name: string; children?: DeptTreeNode[] }
</script>

<script setup lang="ts">
import { computed, shallowRef } from 'vue'
import { ChevronDown } from 'lucide-vue-next'

// 全站唯一树卡: 只有选择与折叠, 不含搜索/增删 (那是树签工具行的事)
const props = defineProps<{
  nodes: DeptTreeNode[]
  /** 选中态/行尾附注文案 (如「32 人」) */
  badgeOf?: (n: DeptTreeNode) => string
  /** 多选: 每行渲染 checkbox, 点行本体 = 切勾选 (不 emit pick; selected/badgeOf 不参与渲染) */
  multiple?: boolean
  /** 多选禁选 (如上层「全选」接管): 勾选 no-op, 折叠照常 */
  disabled?: boolean
  /** 多选级联 (规章制度分配用): 勾节点连带勾整棵子树, 取消连带取消子树与祖先;
   *  默认 false = 只切本节点 (勾父不强制勾子级) */
  cascade?: boolean
}>()

const selected = defineModel<string>('selected', { default: '' })
/** 多选勾选集: 默认只记勾选节点本身 id (「含下级」由服务端展开), 勾父不强制勾子级;
 *  cascade 开启时勾选联动整棵子树 */
const checked = defineModel<string[]>('checked', { default: () => [] })

const emit = defineEmits<{ pick: [id: string] }>()

// 折叠登记: 键在集内 = 该节点收起; 缺省全展开 (深树点一下即收)
const collapsed = shallowRef<Set<string>>(new Set())

interface TreeRow { node: DeptTreeNode; depth: number }

/** 扁平化可见行: 折叠子树整支不参与渲染, 递归层级落成 depth 缩进 */
const rows = computed<TreeRow[]>(() => {
  const out: TreeRow[] = []
  const walk = (list: DeptTreeNode[], depth: number): void => {
    for (const node of list) {
      out.push({ node, depth })
      if (!collapsed.value.has(node.id)) walk(node.children ?? [], depth + 1)
    }
  }
  walk(props.nodes, 0)
  return out
})

/* 浅拷贝再换引用: 原地 mutate Set 不触发 shallowRef 更新 */
function toggle(id: string): void {
  const next = new Set(collapsed.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  collapsed.value = next
}

function pick(id: string): void {
  selected.value = id
  emit('pick', id)
}

interface TreeIndexEntry { node: DeptTreeNode; parentId: string }

function buildTreeIndex(nodes: DeptTreeNode[], parentId: string, out: Map<string, TreeIndexEntry>): void {
  for (const node of nodes) {
    out.set(node.id, { node, parentId })
    buildTreeIndex(node.children ?? [], node.id, out)
  }
}

/** 级联索引 (只含当前传入树, 不越界补勾树外祖先) */
const treeIndex = computed(() => {
  const out = new Map<string, TreeIndexEntry>()
  buildTreeIndex(props.nodes, '', out)
  return out
})

function subtreeIds(node: DeptTreeNode, out = new Set<string>()): Set<string> {
  out.add(node.id)
  for (const child of node.children ?? []) subtreeIds(child, out)
  return out
}

function toggleChecked(id: string): void {
  if (props.disabled) return
  const next = new Set(checked.value)
  const entry = props.cascade ? treeIndex.value.get(id) : undefined
  if (!entry) {
    if (next.has(id)) next.delete(id)
    else next.add(id)
    checked.value = [...next]
    return
  }
  if (next.has(id)) {
    for (const x of subtreeIds(entry.node)) next.delete(x)
    let parentId = entry.parentId
    while (parentId) {
      next.delete(parentId)
      parentId = treeIndex.value.get(parentId)?.parentId ?? ''
    }
  } else {
    for (const x of subtreeIds(entry.node)) next.add(x)
    let parentId = entry.parentId
    while (parentId) {
      const parent = treeIndex.value.get(parentId)
      if (!parent || !(parent.node.children ?? []).every((c) => next.has(c.id))) break
      next.add(parentId)
      parentId = parent.parentId
    }
  }
  checked.value = [...next]
}

/* 整行点击 (2026-11-16 三轮定案 14): 有子节点的行, 点行 = 选中 + 折叠/展开同时生效 (文件树式);
   箭头只剩视觉指示, 不再单独绑点击 —— 单点行已覆盖其语义, 双写会让一次点击翻两次 */
function onRowClick(id: string): void {
  if (props.multiple) toggleChecked(id)
  else pick(id)
  const node = rows.value.find((r) => r.node.id === id)?.node
  if ((node?.children?.length ?? 0) > 0) toggle(id)
}

/* 缩进单源: 全景 .dt-row 左侧基准 10px + 每层 18px */
function indent(depth: number): string {
  return `padding-left:${10 + depth * 18}px`
}
</script>

<template>
  <div class="card dept-tree px-2 py-2.5">
    <div
      v-for="row in rows"
      :key="row.node.id"
      class="dt-row flex cursor-pointer items-center gap-1.5 rounded-[7px] px-2.5 py-[7px] text-[12.5px] text-ink-2 hover:bg-panel-2"
      :class="!props.multiple && row.node.id === selected ? 'bg-accent-soft font-bold text-accent' : ''"
      :style="indent(row.depth)"
      @click="onRowClick(row.node.id)"
    >
      <!-- 折叠箭头 = 纯视觉指示 (lucide, 展开定案 12); 点行整行翻折 + 选中 (定案 14), 叶子行留同位空档 -->
      <ChevronDown
        v-if="(row.node.children?.length ?? 0) > 0"
        class="chev h-3.5 w-3.5 shrink-0 text-ink-3"
        :class="{ 'rotate-[-90deg]': collapsed.has(row.node.id) }"
        aria-hidden="true"
      />
      <span
        v-else
        class="w-3.5 shrink-0"
      />
      <!-- 多选 checkbox: 点它自己停冒泡, 翻本节点 (cascade=false 时勾父不强制勾子级) -->
      <input
        v-if="props.multiple"
        type="checkbox"
        class="h-4 w-4 shrink-0 accent-accent"
        :checked="checked.includes(row.node.id)"
        :disabled="props.disabled"
        @click.stop
        @change="toggleChecked(row.node.id)"
      >
      <span class="truncate">{{ row.node.name }}</span>
      <span
        v-if="!props.multiple && props.badgeOf && row.node.id === selected"
        class="badge ml-auto"
      >{{ props.badgeOf(row.node) }}</span>
    </div>
  </div>
</template>
