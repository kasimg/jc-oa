<script setup lang="ts">
// 手动分配弹窗 (2026-10-22 手工流转「分配」方向正规化复活; 抄 coding-write-modal 钦定模板):
// 使用人手填 (与导入「当前持有人」同轨, 不接选人组件) + 领用日期 (默认今天可改, 落业务日期) +
// 备注。资产行自持 (父层只传 asset + 开关), 守卫「闲置且不在借」由父层按钮显隐 + 服务端同闸兜底。
// 公共设备勾选 (2026-11-02): 勾上使用人落「公共」哨兵并锁输入 —— 空调这类不落到人的设备, 与真人同一条领用路。
import { reactive, ref, shallowRef, watch } from 'vue'
import { UserPlus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  issueAsset,
  type AssetItem,
  type AssetIssueInput,
} from '@/data/assets';
import { ASSET_HOLDERS } from '@/biz/state-texts.gen';
import { todayText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const props = defineProps<{ asset: AssetItem | null }>()

const busy = ref(false)
const isPublic = shallowRef(false)
const form = reactive<AssetIssueInput>({ assetCode: '', who: '', issueOn: todayText(), note: '' })
const { isDirty } = useFormDirty(() => ({ ...form, isPublic: isPublic.value }), open)

// 打开时按目标行重置 (日期回今天; 上次的输入不跨资产残留)
watch(open, (o) => {
  if (o) {
    isPublic.value = false
    Object.assign(form, { assetCode: props.asset?.id ?? '', who: '', issueOn: todayText(), note: '' })
  }
})

// 勾公共 → 使用人恒为哨兵; 取消勾选 → 清空让人手填 (不保留哨兵残值)
watch(isPublic, (p) => { form.who = p ? ASSET_HOLDERS.public : '' })

async function save(): Promise<void> {
  if (busy.value || !props.asset) return
  busy.value = true
  if (await submitWithToast(() => issueAsset({ ...form }), `已分配「${props.asset.name || props.asset.id}」`)) {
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
    title="手动分配资产"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField label="资产">
          <div class="text-[13px] text-ink-2">
            <span class="font-mono">{{ asset?.id }}</span>「{{ asset?.name }}」
          </div>
        </OaFormField>
        <OaFormField
          label="使用人"
          required
        >
          <input
            v-model="form.who"
            class="inp h-9 w-full text-[13px]"
            :disabled="isPublic"
            :placeholder="isPublic ? '公共设备不落到人' : '使用人姓名（手填）'"
            data-test="asset-issue-who"
            @keyup.enter="save"
          >
          <label class="mt-2 flex cursor-pointer items-center gap-2 text-[13px] text-ink">
            <input
              v-model="isPublic"
              type="checkbox"
              class="h-4 w-4 accent-accent"
              data-test="asset-issue-public"
            >
            公共设备（空调等，不落到人；持有人记为「{{ ASSET_HOLDERS.public }}」）
          </label>
        </OaFormField>
        <OaFormField label="领用日期">
          <OaDateField
            v-model="form.issueOn"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="备注">
          <OaTextarea
            v-model="form.note"
            placeholder="选填 —— 例如配发用途"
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
          <UserPlus class="h-3.5 w-3.5" /> {{ busy ? '分配中…' : '确认分配' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
