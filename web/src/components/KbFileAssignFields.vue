<script setup lang="ts">
// 规章制度分配三维字段 (部门含下级 / 角色 / 员工): 分配抽屉、上传/编辑表单与年假方案适用范围弹窗共用。
// 部门树级联走 DeptTree cascade; 选部门自动剔除范围外角色/员工, 选角色再收窄员工候选。
// 非 admin / 总部人事部角色候选始终按所选部门 (含下级) 内绑定在册员工直接持有的角色收窄;
// admin / 总部人事部在部门全选时列全部启用角色, 选定部分部门后同按所选部门收窄; 角色只列启用角色, 停用角色丢弃。
import { computed } from 'vue'
import DeptTree from '@/components/DeptTree.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import { personIdOptions } from '@/biz/people'
import {
  KBFILE_ASSIGN_ROLES, KBFILE_USER_ROLES, accountDeptId, isHqHrDept,
} from '@/data/kbfiles'
import { deptTreeIds, expandDeptIds, type OrgDeptNode } from '@/data/org'
import { PERSON_ACCOUNTS } from '@/data/personSource'
import { useAuthStore } from '@/stores/auth'

const props = defineProps<{
  /** 可见部门树 (调用方按上传人/当前登录人部门裁剪或特权全量) */
  nodes: OrgDeptNode[]
  /** 无可见部门时的占位文案 */
  emptyText: string
}>()
const deptIds = defineModel<string[]>('deptIds', { default: () => [] })
const roleIds = defineModel<string[]>('roleIds', { default: () => [] })
const userIds = defineModel<string[]>('userIds', { default: () => [] })
const auth = useAuthStore()
/** 部门全选时可列全部启用角色的会话: admin 或总部人事部 */
const allRolesWhenFullDept = computed(() => auth.isAdminSession()
  || isHqHrDept(accountDeptId(auth.account?.id)))

/** 可见部门全部节点 id (候选上限 / 部门全不勾兜底) */
const visibleDeptIds = computed(() => deptTreeIds(props.nodes))

/** 候选作用域: 已选部门含下级; 未选部门 → 仍限可见部门子树 */
const scopedDeptIds = computed(() => (deptIds.value.length
  ? expandDeptIds(deptIds.value)
  : new Set(visibleDeptIds.value)))

/** 可见部门是否全选 (全选 = 不限具体部门: admin 角色候选不按部门收窄, 列全部启用角色) */
const allVisibleDeptsSelected = computed(() => {
  const visible = visibleDeptIds.value
  if (!visible.length) return false
  const scope = expandDeptIds(deptIds.value)
  return visible.every((id) => scope.has(id))
})

/** 部门作用域内员工 (仅按部门过滤, 不受已选角色影响; 供角色候选收窄) */
const deptScopedUserIds = computed(() => {
  const out = new Set<string>()
  for (const r of PERSON_ACCOUNTS) {
    if (scopedDeptIds.value.has(r.departmentId)) out.add(r.userId)
  }
  return out
})

const userRoleMap = computed(() => {
  const m = new Map<string, string[]>()
  for (const row of KBFILE_USER_ROLES) m.set(row.userId, row.roleIds)
  return m
})

/** 角色候选作用域 = 所选部门子树内员工直接挂载的启用角色 */
const allowedRoleIds = computed(() => {
  const out = new Set<string>()
  for (const uid of deptScopedUserIds.value) {
    for (const rid of userRoleMap.value.get(uid) ?? []) out.add(rid)
  }
  return out
})

/** 员工候选作用域 = 所选部门子树内 ∩ 直接持有任一已选角色的员工 (未选角色则不限角色) */
const allowedUserIds = computed(() => {
  const selectedRoles = new Set(roleIds.value)
  const out = new Set<string>()
  for (const uid of deptScopedUserIds.value) {
    if (!selectedRoles.size) {
      out.add(uid)
      continue
    }
    const held = userRoleMap.value.get(uid) ?? []
    if (held.some((rid) => selectedRoles.has(rid))) out.add(uid)
  }
  return out
})

/** 角色是否在候选范围内: 非 admin/总部人事部始终按所选部门成员持有角色收窄;
 *  admin/总部人事部部门全选时全部启用角色, 选定部分部门后同按所选部门收窄 */
function roleInScope(id: string): boolean {
  if (allRolesWhenFullDept.value) return allVisibleDeptsSelected.value || allowedRoleIds.value.has(id)
  return allowedRoleIds.value.has(id)
}

/** 角色多选候选 (启用角色 ∩ 作用域; 已选范围外保留显示) */
const roleOptions = computed(() => {
  const enabled = KBFILE_ASSIGN_ROLES.filter((r) => roleInScope(r.id))
  const known = new Set(enabled.map((r) => r.id))
  const kept = roleIds.value.filter((id) => !known.has(id)).map((id) => {
    const hit = KBFILE_ASSIGN_ROLES.find((r) => r.id === id)
    return { v: id, t: hit ? `${hit.name}（当前范围外）` : `角色 #${id}` }
  })
  return [...enabled.map((r) => ({ v: r.id, t: r.name })), ...kept]
})

/** 员工多选候选 = 部门∩角色作用域内成员 + 已选回显兜底 (personIdOptions keep 语义) */
const userOptions = computed(() => personIdOptions(userIds.value)
  .filter((o) => allowedUserIds.value.has(o.v) || userIds.value.includes(o.v)))

/** 部门勾选变更 (DeptTree 已按子树级联): 自动剔除不在所选部门内的角色/员工 */
function setDeptIds(next: string[]): void {
  deptIds.value = next
  roleIds.value = roleIds.value.filter((id) => roleInScope(id))
  userIds.value = userIds.value.filter((id) => allowedUserIds.value.has(id))
}

/** 角色勾选变更: 自动剔除不在所选角色 (直接角色) 内及部门范围外的员工 */
function setRoleIds(next: string[]): void {
  roleIds.value = next
  userIds.value = userIds.value.filter((id) => allowedUserIds.value.has(id))
}

function setUserIds(next: string[]): void {
  userIds.value = next
}
</script>

<template>
  <div class="mt-4">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">按部门（含下级）</label>
    <div
      v-if="!props.nodes.length"
      class="rounded-[8px] border border-line px-3 py-2 text-[12px] leading-[1.6] text-ink-3"
    >
      {{ props.emptyText }}
    </div>
    <div
      v-else
      class="max-h-44 overflow-y-auto"
    >
      <DeptTree
        :nodes="props.nodes"
        :checked="deptIds"
        multiple
        cascade
        @update:checked="setDeptIds"
      />
    </div>
  </div>
  <div class="mt-4">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">按角色</label>
    <MultiSelect
      :model-value="roleIds"
      class="w-full"
      :options="roleOptions"
      placeholder="打字搜索角色，可多选"
      empty-text="当前部门范围内没有可选角色"
      @update:model-value="setRoleIds"
    />
  </div>
  <div class="mt-4">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">按员工</label>
    <MultiSelect
      :model-value="userIds"
      class="w-full"
      :options="userOptions"
      placeholder="打字搜索员工，可多选"
      empty-text="当前部门范围内没有可选员工"
      @update:model-value="setUserIds"
    />
  </div>
</template>