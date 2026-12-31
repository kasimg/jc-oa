<script setup lang="ts">
// 岗位对应角色弹窗 (刀2 联动 2026-11-01) — 当前行岗位 → 角色唯一映射维护。
// 写闸 act:org.position.role (仅管理员+总经办, 按钮显隐同词); 角色下拉吃 sysadmin 角色表
// (仅未停用非预置可选是后端红线, 前端不拦预置 — 后端原句上屏); 写后重拉列表回显。
import { computed, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { savePositionRole, type OrgPositionRow } from '@/data/org'
import { ensureSysadmin, SYS_ROLES } from '@/data/sysadmin'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 目标岗位行 (当前列表行); null = 未选 */
  row?: OrgPositionRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
const roleKey = shallowRef('')
const { isDirty } = useFormDirty(() => ({ roleKey: roleKey.value }), open)

/** 非停用角色可选 (预置/停用后端红线 SYS-0119/0120 兜底, 前端只过滤明显不合法项) */
const currentLabel = computed(() => props.row?.postRoleName || '未设置')

// 设为角色换装 OaSelect (2026-11-05 全仓统一刀): 空 option 非 disabled = 空值槽, 词面
// 「清空映射（不联动）」照原; roleKey 空 = 保存 null 清空映射, 判据不动
const roleSelectOpts = computed(() => [
  { v: '', t: '清空映射（不联动）' },
  ...SYS_ROLES.map((r) => ({ v: r.code, t: r.name })),
])

watch([open, () => props.row?.id], ([isOpen]) => {
  if (isOpen) {
    roleKey.value = ''
    void ensureSysadmin()
  }
})

async function save(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  const summary = roleKey.value
    ? `岗位「${row.name}」对应角色已保存`
    : `岗位「${row.name}」对应角色已清空`
  if (await submitWithToast(() => savePositionRole(row.id, roleKey.value || null), summary)) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    title="岗位对应角色"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-4">
        <OaFormField label="岗位">
          <input
            class="inp h-9 w-full text-[13px]"
            :value="row ? `${row.name}（${row.jobTitleNumber || '无编号'}）` : '—'"
            disabled
          >
        </OaFormField>
        <OaFormField label="当前对应角色">
          <input
            class="inp h-9 w-full text-[13px]"
            :value="currentLabel"
            disabled
          >
        </OaFormField>
        <OaFormField label="设为角色">
          <OaSelect
            v-model="roleKey"
            class="w-full"
            size="md"
            :options="roleSelectOpts"
          />
        </OaFormField>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
