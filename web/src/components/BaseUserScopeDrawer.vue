<script setup lang="ts">
// 账号基地访问范围配置抽屉（V451 ticket 01）：
// 总部兼管可在同一账号下授权 DEFAULT（仅所属基地）/ SPECIFIED（指定基地）/ ALL（全部已启用基地），
// 独立于人事组织数据范围；打开即拉最新配置（D4②）。
import { computed, reactive, ref } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  BASE_SCOPE_OPTIONS,
  fetchUserBaseScope,
  saveUserBaseScope,
  type BaseScopeMode,
  type OperatingBaseOption,
} from '@/data/baseOperating'
import type { SysAccount } from '@/data/sysadmin'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ account: SysAccount | null }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const loading = ref(false)
const loadErr = ref('')
const scopeMode = ref<BaseScopeMode>('DEFAULT')
const ownBaseLabel = ref('')
const allBases = ref<OperatingBaseOption[]>([])
const selectedBases = reactive<Record<string, true>>({})

const scopeOpts = BASE_SCOPE_OPTIONS.map((o) => ({ v: o.v, t: o.t }))
const scopeModel = computed<string>({
  get: () => scopeMode.value,
  set: (v) => {
    scopeMode.value = v === 'SPECIFIED' || v === 'ALL' ? v : 'DEFAULT'
  },
})

const { isDirty, refill } = useFormDirty(
  () => ({ scopeMode: scopeMode.value, selectedBases: { ...selectedBases } }),
  open,
)

useResetOnOpen(open, () => {
  const acc = props.account
  scopeMode.value = 'DEFAULT'
  ownBaseLabel.value = ''
  allBases.value = []
  for (const k of Object.keys(selectedBases)) delete selectedBases[k]
  loadErr.value = ''
  if (!acc) return
  loading.value = true
  fetchUserBaseScope(acc.id).then((view) => {
    refill(() => {
      scopeMode.value = view.scopeMode
      ownBaseLabel.value = view.ownBaseName ? `${view.ownBaseName}（默认所属）` : '无（总部或未绑定已启用基地）'
      allBases.value = view.allBases
      for (const id of view.baseIds) selectedBases[id] = true
    })
  }).catch((err: unknown) => {
    loadErr.value = err instanceof Error ? err.message : String(err)
  }).finally(() => {
    loading.value = false
  })
})

const selectedCount = computed(() => Object.keys(selectedBases).length)

function toggleBase(id: string): void {
  if (selectedBases[id]) delete selectedBases[id]
  else selectedBases[id] = true
}

async function save(): Promise<void> {
  const acc = props.account
  if (busy.value || !acc || loading.value) return
  busy.value = true
  const baseIds = scopeMode.value === 'SPECIFIED'
    ? Object.keys(selectedBases).map(Number).filter((n) => Number.isFinite(n))
    : []
  if (await submitWithToast(
    () => saveUserBaseScope({ userId: acc.id, scopeMode: scopeMode.value, baseIds }),
    '已更新基地访问范围',
  )) {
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
    :title="account ? `基地范围 · ${account.name}` : '基地范围'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      <span v-if="account">{{ account.user }} · 人事组织范围不自动扩大基地访问权限</span>
    </template>

    <OaModalCard>
      <div class="space-y-3.5">
        <p
          v-if="loadErr"
          class="rounded-md bg-down-soft px-3 py-2 text-[12px] font-semibold text-down"
          role="alert"
        >
          读取基地范围失败：{{ loadErr }}
        </p>
        <p
          v-else-if="loading"
          class="px-1 py-1 text-[12.5px] text-ink-3"
        >
          读取基地范围中…
        </p>

        <div
          v-if="!loading && !loadErr"
          class="rounded-[9px] border border-line bg-page/55 px-3 py-2 text-[12px] text-ink-2"
        >
          员工所属基地：{{ ownBaseLabel || '无' }}
        </div>

        <OaFormField
          label="访问范围"
          required
        >
          <OaChoiceField
            v-model="scopeModel"
            type="radio"
            layout="col"
            :disabled="loading"
            :options="scopeOpts"
          />
        </OaFormField>

        <OaFormField
          v-if="scopeMode === 'SPECIFIED'"
          label="指定可访问基地"
          required
          :hint="`已选 ${selectedCount} 个基地`"
        >
          <p
            v-if="!allBases.length"
            class="px-1 py-4 text-center text-[12.5px] text-ink-3"
          >
            暂无已启用基地经营核算的基地
          </p>
          <div
            v-else
            class="space-y-1.5 rounded-[9px] border border-line p-2.5"
          >
            <label
              v-for="b in allBases"
              :key="b.id"
              class="flex cursor-pointer items-center gap-2 rounded-md px-2 py-1.5 text-[13px] hover:bg-page/60"
            >
              <input
                type="checkbox"
                class="h-4 w-4 accent-accent"
                :checked="Boolean(selectedBases[b.id])"
                @change="toggleBase(b.id)"
              >
              <span class="font-medium text-ink">{{ b.baseName }}</span>
              <span class="font-mono text-[12px] text-ink-3">{{ b.code }}</span>
            </label>
          </div>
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
          :disabled="busy || loading || (scopeMode === 'SPECIFIED' && selectedCount === 0)"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '确认' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
