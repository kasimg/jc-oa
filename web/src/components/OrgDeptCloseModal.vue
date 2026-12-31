<script setup lang="ts">
// 部门停用弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 停用语义照后端: 整棵子树一起停用、逐节点留痕; 停用日期必填, 停用原因可空。
// 停用后部门从树中消失, 在「回收站」逐个还原 (原站无整树一键恢复)。
import { reactive, ref, watch } from 'vue'
import { Lock, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { closeDepartment, type OrgDeptNode } from '@/data/org'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 待停用部门; null = 弹窗未就绪 */
  department?: OrgDeptNode | null
}>()
const emit = defineEmits<{ closed: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ closeDate: todayText(), closeReason: '' })
const { isDirty } = useFormDirty(form, open)

watch(open, (isOpen) => {
  if (!isOpen) return
  form.closeDate = todayText()
  form.closeReason = ''
})

async function save(): Promise<void> {
  const dept = props.department
  if (!dept || busy.value) return
  busy.value = true
  if (await submitWithToast(
    () => closeDepartment(dept.id, form.closeDate, form.closeReason),
    '部门已停用',
  )) {
    emit('closed')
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
    title="停用部门"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <Banner tone="warn">
      即将停用「{{ department?.name || '—' }}」
      <template v-if="department?.childCount">
        ，其下 {{ department.childCount }} 个直属子部门会一并停用
      </template>
      。
    </Banner>
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField
          label="停用日期"
          required
        >
          <OaDateField
            v-model="form.closeDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="停用原因">
          <OaTextarea
            v-model="form.closeReason"
            maxlength="200"
            placeholder="可留空，最多 200 字；会随停用记录留痕"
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
          class="btn danger"
          :disabled="busy || !department"
          @click="save"
        >
          <Lock class="h-3.5 w-3.5" /> {{ busy ? '停用中…' : '确认停用' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
