<script setup lang="ts">
// 系统账号 新建/编辑抽屉 — 对照 docs/dom/sysadmin-roles.md 与 ref-sysadmin-new/edit-account.png
// 校验: 姓名必填/登录账号必填/角色必选/初始密码至少 6 位 (四条照 SRC SysAdmin.vue:250-259, 单源在 data 层);
// 格式规则: 登录账号字母开头3~32位/小写字母数字._-/全局唯一; 手机号11位。新建角色下拉排除 supplier (SRC :777)
// 供应商账号: 登录账号与角色锁定(由联系人手机号自动生成), 可改联系信息与状态; 每次变更写字段级留痕
// 写动作一律走 data/sysadmin (两轨共用), 留痕与数组回灌不在组件里裸 mutate
import { computed, reactive, ref, watch } from 'vue'
import { submitWithToast } from '@/stores/toast'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { createAccount, SYS_ROLES, updateAccount, type SysAccount } from '@/data/sysadmin'

const props = defineProps<{ open: boolean; account: SysAccount | null }>()
const emit = defineEmits<{ close: []; saved: [a: SysAccount] }>()

const form = reactive({
  user: '',
  name: '',
  role: '',
  phone: '',
  email: '',
  password: '',
  enabled: true,
})
const saving = ref(false)
const { isDirty } = useFormDirty(form, () => props.open)

/** 角色下拉只出启用角色; 新建再排除 supplier (供应商账号角色随联系人自动生成, 不可手选; SRC :777);
 * 空值槽 = 请选择 (OaSelect 通用单选下拉, 值=角色码/标签=角色名) */
const roleOptions = computed(() => [
  { v: '', t: '请选择' },
  ...SYS_ROLES.filter((x) => x.enabled && (props.account ? true : x.code !== 'supplier'))
    .map((x) => ({ v: x.code, t: x.name })),
])

// 状态下拉换装 OaSelect (2026-11-05 全仓统一刀): 布尔档 String 入 / 'true' 判等出桥接, 词面照原 option
const enabledSelectOpts = [
  { v: 'true', t: '启用' },
  { v: 'false', t: '停用' },
]
function onEnabled(v: string): void { form.enabled = v === 'true' }

watch(() => [props.open, props.account] as const, () => {
  if (!props.open) return
  const a = props.account
  Object.assign(form, {
    user: a?.user ?? '',
    name: a?.name ?? '',
    role: a?.role ?? '',
    phone: a?.phone ?? '',
    email: a?.email ?? '',
    password: '',
    enabled: a?.enabled ?? true,
  })
})

async function save(): Promise<void> {
  if (saving.value) return
  saving.value = true
  const patch = {
    name: form.name,
    role: form.role,
    phone: form.phone,
    email: form.email,
    enabled: form.enabled,
  }
  // 后端 envelope.message 与 mock 轨同文案 (契约 §2 校验表), 数组不动; 成败回显由门面收口
  let hit: SysAccount | undefined
  const acctId = props.account?.id ?? ''
  const ok = await submitWithToast(async () => {
    hit = acctId
      ? await updateAccount(acctId, patch)
      : await createAccount({
        user: form.user,
        name: form.name,
        role: form.role,
        phone: form.phone,
        email: form.email,
        password: form.password,
      })
  }, acctId ? '账号已保存' : '账号已新建')
  if (ok && hit) emit('saved', hit)
  saving.value = false
}
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2a): 宽 640 / z-50 缺省 / 面板级滚动 = 壳原生 (overflow-y-auto 挂面板, header 随滚) -->
  <Drawer
    :open="open"
    :title="account ? '编辑账号' : '新建内部账号'"
    size="sm"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template
      v-if="account"
      #subtitle
    >
      {{ account.user }} · {{ account.type === 'supplier' ? '供应商 · 自动生成' : '内部账号' }}
    </template>

    <div class="space-y-4">
      <div class="grid grid-cols-2 gap-x-5 gap-y-4">
        <div>
          <label class="lbl">登录账号 <span class="text-down">*</span></label>
          <input
            v-model="form.user"
            class="inp mt-1.5 h-9 w-full rounded-[9px] px-3 text-[13px] disabled:bg-panel-2 disabled:text-ink-3"
            :disabled="!!account"
            placeholder="字母开头，3~32 位"
          >
        </div>
        <div>
          <label class="lbl">姓名 <span class="text-down">*</span></label>
          <input
            v-model="form.name"
            class="inp mt-1.5 h-9 w-full rounded-[9px] px-3 text-[13px]"
          >
        </div>
        <div>
          <label class="lbl">角色 <span class="text-down">*</span></label>
          <OaSelect
            v-model="form.role"
            class="mt-1.5 w-full"
            size="md"
            :disabled="account?.type === 'supplier'"
            :options="roleOptions"
            placeholder="请选择"
          />
        </div>
        <div>
          <label class="lbl">手机号</label>
          <input
            v-model="form.phone"
            class="inp mt-1.5 h-9 w-full rounded-[9px] px-3 text-[13px]"
            placeholder="11 位手机号"
          >
        </div>
        <div>
          <label class="lbl">邮箱</label>
          <input
            v-model="form.email"
            class="inp mt-1.5 h-9 w-full rounded-[9px] px-3 text-[13px]"
            placeholder="name@company.com"
          >
        </div>
        <div v-if="!account">
          <label class="lbl">初始密码 <span class="text-down">*</span></label>
          <input
            v-model="form.password"
            type="password"
            class="inp mt-1.5 h-9 w-full rounded-[9px] px-3 text-[13px]"
            placeholder="至少 6 位"
          >
        </div>
        <div v-else>
          <label class="lbl">状态</label>
          <OaSelect
            class="w-full"
            size="md"
            :options="enabledSelectOpts"
            :model-value="String(form.enabled)"
            @update:model-value="onEnabled"
          />
        </div>
      </div>

      <div v-if="account && account.logs.length">
        <div class="border-b border-line pb-2 text-[12.5px] text-ink-3">
          变更留痕
        </div>
        <!-- 超长子列表局部内滚 (抽屉内滚刀): 留痕随编辑次数增长, 不限高会把表单推出一屏 -->
        <div class="max-h-[260px] overflow-y-auto">
          <div
            v-for="(lg, n) in account.logs"
            :key="n"
            class="border-b border-line px-1 py-2.5 text-[12.5px] leading-[1.7] last:border-b-0"
          >
            <span class="num mr-2 inline-block text-ink-3">{{ lg.at }}</span>
            <span class="mr-2 font-semibold">{{ lg.who }}</span>
            <span class="mr-1 text-ink-2">{{ lg.field }}:</span>
            <span>{{ lg.from }} → {{ lg.to }}</span>
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end">
        <div class="flex items-center gap-2">
          <button
            class="btn"
            @click="emit('close')"
          >
            <X class="h-[15px] w-[15px]" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="saving"
            @click="save"
          >
            <Check class="h-[15px] w-[15px]" /> 保存
          </button>
        </div>
      </div>
    </template>
  </Drawer>
</template>

<style scoped>
.lbl {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--color-ink-2);
}
</style>
