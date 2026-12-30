<script setup lang="ts">
// 部门树多选薄壳 (审批「指定部门（含下级）」来源 / 发起范围指定部门 / 角色汇报部门范围共用):
// 渲染与折叠交 DeptTree 多选, 树默认吃 ORG_DEPT_TREE 单例 (调用方负责 ensureOrgBoot);
// 调用方可经 nodes 传筛选后的树 (如仅启用部门); 勾选只记勾选节点本身 id ——「含下级」语义由
// 服务端展开子树, 勾父不强制勾下级; 需要勾父连带勾子级的调用方传 cascade。
import { computed } from 'vue'
import DeptTree from '@/components/DeptTree.vue'
import { ORG_DEPT_TREE, type OrgDeptNode } from '@/data/org'

const props = defineProps<{ nodes?: OrgDeptNode[]; cascade?: boolean }>()
const model = defineModel<string[]>({ default: () => [] })
const tree = computed(() => props.nodes ?? ORG_DEPT_TREE)
</script>

<template>
  <div class="max-h-44 overflow-y-auto">
    <p
      v-if="!tree.length"
      class="px-3 py-2 text-[12px] text-ink-3"
    >
      部门树为空
    </p>
    <DeptTree
      v-else
      v-model:checked="model"
      :nodes="tree"
      :cascade="props.cascade"
      multiple
    />
  </div>
</template>