<script setup lang="ts">
// 行政资产登记/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照后端 AdminAssetSaveRequest 实有键 (编号/名称/类别/备注); 状态与领用人不经本口 ——
// 登记落库默认「闲置、无领用人」, 领用/归还/报废只走列表行三动作口 (同招聘候选人类「建档/编辑不碰状态」口径)。
// 撞号 ADM-1002 与报废终态拒改 ADM-1006 以后端原句为准, 前端只做必填薄预检。
import { reactive, ref } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import {
  ASSET_CATEGORY_OPTIONS, findAdminAsset, saveAdminAsset, type AdminAssetForm,
} from '@/data/adminasset'
import { numOrNull } from '@/utils/format'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useFormDirty } from '@/composables/useFormDirty'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 id ('' = 新增); 弹窗按 id 回查当前页行 */
  editId: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const EMPTY: AdminAssetForm = { id: '', assetNo: '', assetName: '', category: 1, remark: '' }
const form = reactive<AdminAssetForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

// 类别下拉 (2026-11-05 全仓统一刀换装 OaSelect): 数字 code 桥接 = String 入 / Number 出, 词面照 data 层码表
const categoryOpts = ASSET_CATEGORY_OPTIONS.map((c) => ({ v: String(c.code), t: c.label }))
function onCategory(v: string): void { form.category = numOrNull(v) }

// 打开即重置 (2026-11-13 薪酬修毛病刀复核): 原先「watch(open) 只管新增 + watch(editId) 只管换行」,
// 编辑同一行 → 改一半 → 取消 → 再点编辑同一行时 editId 没变、open 从 false 变 true 又被 !editId 挡住,
// 上次的半截改动原样残留。改成一个 factory: 先抹回初值, 再按 editId 回填 (新增态 editId 为空 = 只停步在初值)。
// AdminAssetForm 全是标量字段, 无需深拷。
useResetOnOpen(open, () => {
  Object.assign(form, EMPTY)
  const row = props.editId ? findAdminAsset(props.editId) : null
  if (!row) return
  Object.assign(form, {
    id: row.id,
    assetNo: row.assetNo,
    assetName: row.assetName,
    category: row.category || 1,
    remark: row.remark,
  })
})

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '资产已保存' : '资产已登记'
  if (await submitWithToast(() => saveAdminAsset({ ...form }), okMsg)) {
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
    module="admin"
    :title="form.id ? '编辑资产' : '登记资产'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="资产编号"
          required
        >
          <input
            v-model="form.assetNo"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如 ZC-2026-0001"
          >
        </OaFormField>
        <OaFormField
          label="资产名称"
          required
        >
          <input
            v-model="form.assetName"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如 ThinkPad 笔记本"
          >
        </OaFormField>
        <OaFormField label="类别">
          <OaSelect
            :model-value="String(form.category ?? '')"
            class="w-full"
            size="md"
            :options="categoryOpts"
            @update:model-value="onCategory"
          />
        </OaFormField>
        <OaFormField label="备注">
          <OaTextarea
            v-model="form.remark"
            maxlength="200"
            placeholder="可留空"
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
