<script setup lang="ts">
// 需求默认受理人维护抽屉: 只列启用内部管理员 (sys_user.id 字符串), 保存落
// sys_config demand.default_handler_id (只收启用管理员, 服务端 SYS-0068 二次校验)
import { computed, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { SYS_ACCOUNTS } from '@/data/sysadmin'
import { DEMAND_DEFAULT_HANDLER, saveDemandDefaultHandler } from '@/data/system'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const picked = ref(DEMAND_DEFAULT_HANDLER.userId)
const err = ref('')
const { isDirty } = useFormDirty(() => ({ picked: picked.value }), () => props.open)

const adminOptions = computed(() => {
  const opts = SYS_ACCOUNTS
    .filter((a) => a.enabled && a.role === 'admin' && a.type === 'internal')
    .map((a) => ({ value: String(a.id), label: `${a.name}（${a.user}）` }))
  const cur = DEMAND_DEFAULT_HANDLER.userId
  if (cur && !opts.some((o) => o.value === cur)) {
    opts.unshift({ value: cur, label: `当前配置（ID ${cur}）` })
  }
  return opts
})

watch(() => props.open, (o) => {
  if (o) {
    picked.value = DEMAND_DEFAULT_HANDLER.userId
    err.value = ''
  }
})

async function save(): Promise<void> {
  err.value = ''
  if (!picked.value.trim()) {
    err.value = '请选择默认受理人'
    return
  }
  try {
    await saveDemandDefaultHandler(picked.value)
    toast('需求默认受理人已保存')
    emit('saved')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="system"
    title="维护需求默认受理人"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <OaModalCard>
      <OaFormField
        label="默认受理人"
        required
        span="full"
        :error="err === '请选择默认受理人' ? err : ''"
        hint="员工经外部 Agent 提交需求且未指定受理人时，由该管理员接收需求并沿用现有流程处理或改派。"
      >
        <select
          v-model="picked"
          class="inp h-9 w-full text-[13px]"
        >
          <option
            value=""
            disabled
          >
            请选择启用的管理员
          </option>
          <option
            v-for="o in adminOptions"
            :key="o.value"
            :value="o.value"
          >
            {{ o.label }}
          </option>
        </select>
      </OaFormField>
    </OaModalCard>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="text-[12px] font-semibold text-down">{{ err }}</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
