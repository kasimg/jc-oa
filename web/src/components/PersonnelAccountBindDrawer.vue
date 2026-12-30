<script setup lang="ts">
// 员工登录账号绑定抽屉 (抄 coding-write-modal 模板; 2026-11-01 考勤缺陷 F8): 打开即拉候选账号
// (未被任何员工关联的内部启用账号), 选中唯一必填, 提交走 submitWithToast 收口。
import { computed, ref, shallowRef, watch } from 'vue'
import { Link, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { bindAccount, fetchAccountCandidates, type AccountOption } from '@/data/personnelDetail'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ employeeId: string }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false) // 原始值一律 shallowRef (红线总纲 H1; options 是整体替换数组保持 ref)
const options = ref<AccountOption[]>([])
const choice = shallowRef('')
const loadErr = shallowRef('')
const optionsSeq = reqSeq()
const { isDirty } = useFormDirty(() => ({ choice: choice.value }), open)

/** 下拉换装 OaSelect (2026-11-05 全仓统一刀): 原 disabled 空 option 只当占位 → 改 placeholder 不加空值槽
 *  (词面照原「请选择账号/没有可绑定的账号」); 值=id 词面=账号（昵称） */
const accountSelectOptions = computed(() =>
  options.value.map((o) => ({ v: o.id, t: `${o.username}（${o.nickname}）` })))

// 读失败就地提示 (读侧不走 toast, 照详情页 loadErr 口径)
async function loadOptions(): Promise<void> {
  const my = optionsSeq.next()
  loadErr.value = ''
  try {
    const list = await fetchAccountCandidates()
    if (!optionsSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新打开抽屉的候选
    options.value = list
  } catch (e) {
    if (!optionsSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    options.value = []
    loadErr.value = e instanceof Error && e.message ? e.message : '读取候选账号失败，请重试'
  }
}

watch(open, (v) => {
  if (!v) return
  choice.value = ''
  void loadOptions()
})

async function save(): Promise<void> {
  if (busy.value || !choice.value) return
  busy.value = true
  if (await submitWithToast(() => bindAccount(props.employeeId, choice.value), '登录账号已绑定')) {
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
    title="绑定登录账号"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">登录账号<span class="text-down">*</span></label>
        <OaSelect
          v-model="choice"
          class="w-full"
          size="md"
          :options="accountSelectOptions"
          :placeholder="options.length ? '请选择账号' : '没有可绑定的账号'"
        />
        <p
          v-if="loadErr"
          class="mt-1.5 text-[12px] text-down"
        >
          {{ loadErr }}
        </p>
      </div>
    </div>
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
          :disabled="busy || !choice"
          @click="save"
        >
          <Link class="h-3.5 w-3.5" /> {{ busy ? '绑定中…' : '绑定' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
