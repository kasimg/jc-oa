<script setup lang="ts">
// 规章制度下载分配抽屉 (2026-12-15 行级分配; 2026-12-22 权限改造):
// 部门（含下级）/ 角色 / 员工三维已配置维度 AND; 三维全空 = 仅上传人/admin 可见/可下载。
// 部门树默认按上传人部门及下级裁剪（批量 = 各上传人部门子树并集; 上传人无部门则树空不可分配）;
// admin 会话与总部人事部不受裁剪, 看完整组织树。
// 选部门收窄角色/员工候选并自动剔除交集外已选; 选角色再收窄员工候选并剔除超范围已选。
// 非 admin 角色候选始终按所选部门 (含下级) 内绑定在册员工直接持有的角色收窄; admin 在部门全选时
// 列全部启用角色, 选定部分部门后同按所选部门收窄; 角色只列启用角色, 停用角色丢弃。
// 默认值: 单行已分配 (三维任一非空) 回填原值; 未分配或批量 = 可见部门全选 (批量角色/员工空 + 覆盖提示)。
// 部门勾选级联 (2026-12-23): 勾部门自动勾其全部子部门, 取消连带取消子树与祖先; 已分配回显把已存部门展开到可见子树。
// 前端不判权限, 按钮闸纯映射 kbfile.upload (父层 canEdit)。
import { computed, reactive, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import KbFileAssignFields from '@/components/KbFileAssignFields.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  KBFILES, KBFILE_ASSIGN_ROLES, accountDeptId, assignKbFile, assignKbFiles,
  isHqHrDept, kbVisibleDeptNodes, loadKbfileAssignOptions, type KbFileRow,
} from '@/data/kbfiles'
import { deptTreeIds, ensureOrgBoot, expandDeptIds, type OrgDeptNode } from '@/data/org'
import { ensurePersonBoot } from '@/data/personSource'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ assignIds: string[]; batch?: boolean }>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
const form = reactive({ deptIds: [] as string[], roleIds: [] as string[], userIds: [] as string[] })
const { isDirty, refill } = useFormDirty(form, open)
const auth = useAuthStore()

const isBatch = computed(() => props.batch === true || props.assignIds.length > 1)

/** 目标行 (父层传的 id 可能已删/不可见, 过滤掉) */
const targets = computed(() => props.assignIds
  .map((id) => KBFILES.find((r) => r.id === id))
  .filter((r): r is KbFileRow => r !== undefined))

/** 可见部门树根 = 上传人部门 (单行=其部门; 批量=各上传人并集; 任一上传人无部门 → 树空不可分配);
 *  admin 会话 / 总部人事部不裁剪, 看完整组织树 */
const visibleDeptNodes = computed<OrgDeptNode[]>(() => kbVisibleDeptNodes(
  targets.value.map((r) => r.createdByDeptId),
  {
    admin: auth.isAdminSession(),
    hqHr: isHqHrDept(accountDeptId(auth.account?.id)),
  },
))

/** 可见部门全部节点 id (前序; 默认全选可见节点) */
const visibleDeptIds = computed(() => deptTreeIds(visibleDeptNodes.value))
const assignable = computed(() => targets.value.length > 0 && visibleDeptNodes.value.length > 0)

/** 初始值: 单行已分配回填原值 (部门展开到可见子树默认勾选, 停用角色丢弃); 未分配或批量 = 可见部门全选 */
function applyInitial(): void {
  const rows = targets.value
  if (!rows.length) return
  form.deptIds = []
  form.roleIds = []
  form.userIds = []
  const single = !isBatch.value && rows.length === 1
  if (single) {
    const r = rows[0]
    const assigned = !!r && (r.assign.deptIds.length > 0 || r.assign.roleIds.length > 0
      || r.assign.userIds.length > 0)
    if (r && assigned) {
      const enabled = new Set(KBFILE_ASSIGN_ROLES.map((x) => x.id))
      const expanded = expandDeptIds(r.assign.deptIds, visibleDeptNodes.value)
      form.deptIds = [...new Set([...r.assign.deptIds, ...expanded])]
      form.roleIds = r.assign.roleIds.filter((id) => enabled.has(id))
      form.userIds = [...r.assign.userIds]
      return
    }
  }
  form.deptIds = [...visibleDeptIds.value]
}

let openToken = 0
// 打开即重置 + 先拉树/人员/角色候选再回填 (W1; 二次打开不残留)
useResetOnOpen(open, () => {
  const token = ++openToken
  form.deptIds = []
  form.roleIds = []
  form.userIds = []
  void Promise.all([
    ensureOrgBoot(),
    ensurePersonBoot(),
    loadKbfileAssignOptions().catch(() => {}),
  ]).then(() => {
    if (!open.value || token !== openToken) return
    refill(applyInitial)
  })
})

const subtitle = computed(() => {
  const semantics = '已选部门（含下级）、角色、员工须同时满足才可预览/下载；全部不选时仅上传人与管理员可见/可下载'
  return isBatch.value
    ? `将统一覆盖所选 ${props.assignIds.length} 份资料的分配；${semantics}`
    : semantics
})

async function save(): Promise<void> {
  if (busy.value || !assignable.value) return
  const ids = targets.value.map((r) => r.id)
  const ok = await submitWithToast(
    () => (isBatch.value
      ? assignKbFiles({ ids, deptIds: form.deptIds, userIds: form.userIds, roleIds: form.roleIds })
      : assignKbFile({ id: ids[0] ?? '', deptIds: form.deptIds, userIds: form.userIds, roleIds: form.roleIds })),
    isBatch.value ? `已更新 ${ids.length} 份下载分配` : '下载分配已更新',
  )
  if (ok) {
    emit('done')
    open.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="admin"
    :title="isBatch ? '批量下载分配' : '下载分配'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      {{ subtitle }}
    </template>

    <OaModalCard>
      <KbFileAssignFields
        v-model:dept-ids="form.deptIds"
        v-model:role-ids="form.roleIds"
        v-model:user-ids="form.userIds"
        :nodes="visibleDeptNodes"
        empty-text="上传人未挂部门，暂无可选部门"
      />
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-[14px] w-[14px]" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy || !assignable"
          @click="save"
        >
          <Save class="h-[14px] w-[14px]" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>