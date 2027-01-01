<script setup lang="ts">
// 一次性邀请链接落地页(优化稿): 链接不含口令, 供应商在这里自设密码 → 进入门户首填
// API 轨 (PORTAL_API_ON): invite-info 探测三态 (valid|used|expired) + activate 建号;
//   activate 不携带 profile —— 初始填报在资料页首填走 change-submit (契约 portal.md §5-B1)
// mock 轨: token 恒有效, 绑定最近一家「待供应商完善」的供应商
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Check, ShieldCheck, ShieldX } from 'lucide-vue-next'
import { SUPPLIERS } from '@/data/suppliers'
import { PORTAL_API_ON, activateInvite, fetchInviteInfo } from '../../data'
import { saveSession } from '../../session'

const route = useRoute()
const router = useRouter()
const token = String(route.params.token)

// mock: token 恒有效; 绑定最近一家「待供应商完善」的供应商
const target = computed(
  () =>
    [...SUPPLIERS]
      .reverse()
      .find((s) => s.status === '待供应商完善'),
)

// API 轨三态: loading(探测中) / valid / invalid; mock 轨恒 valid
const phase = ref<'loading' | 'valid' | 'invalid'>(PORTAL_API_ON ? 'loading' : 'valid')
const invalidWhy = ref('')
const supName = ref('')
const account = ref('')
// 账号已激活: 链接语义实为重置密码, valid 态文案跟随 (B0-①); mock 轨恒 false = 入驻邀请文案
const activated = ref(false)

onMounted(async () => {
  if (!PORTAL_API_ON) return
  try {
    const info = await fetchInviteInfo(token)
    supName.value = info.supplierName
    account.value = info.account
    activated.value = info.activated === true
    if (info.state === 'valid') {
      phase.value = 'valid'
    } else {
      phase.value = 'invalid'
      invalidWhy.value = info.state === 'used' ? '该链接已被使用 —— 每条邀请链接仅可激活一次' : '链接已过期或不存在'
    }
  } catch (e) {
    phase.value = 'invalid'
    invalidWhy.value = e instanceof Error ? e.message : String(e)
  }
})

const pwd = ref('')
const pwd2 = ref('')
const err = ref('')
const busy = ref(false)

async function submit(): Promise<void> {
  if (busy.value) return
  const t = target.value
  if (!PORTAL_API_ON && !t) {
    err.value = '没有待完善的供应商主档 —— 请找商务重新发起邀请'
    return
  }
  if (pwd.value.length < 6) {
    err.value = '密码至少 6 位'
    return
  }
  if (pwd.value !== pwd2.value) {
    err.value = '两次输入的密码不一致'
    return
  }
  err.value = ''
  busy.value = true
  try {
    if (PORTAL_API_ON) {
      const res = await activateInvite(token, pwd.value)
      // activate 响应只有 account(s00xx): sid 按同源定宽推导 s0005→S-0005 (契约 §5-B2)
      saveSession({ user: res.account, name: res.supplierName, sid: `S-${res.account.slice(1)}` })
    } else if (t) {
      const m = /^S-?(\d+)$/.exec(t.id)
      saveSession({ user: m?.[1] ? `s${m[1].padStart(4, '0')}` : 's0000', name: t.name, sid: t.id })
    }
    // 已激活账号 (重置密码语义) 资料已完善, 不带首填标记; 首次激活才进资料页首填
    router.push(activated.value ? '/portal' : '/portal/profile?first=1')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="relative grid min-h-screen place-items-center overflow-hidden bg-page px-5 py-8">
    <div class="portal-auth-blob portal-auth-blob-a pointer-events-none absolute -left-[180px] -top-[260px] h-[620px] w-[620px] rounded-full blur-[60px]" />
    <div class="portal-auth-blob portal-auth-blob-b pointer-events-none absolute -bottom-[240px] -right-[160px] h-[560px] w-[560px] rounded-full blur-[60px]" />
    <div class="relative z-[var(--z-sticky)] w-full max-w-[392px]">
      <div class="mb-[22px] grid justify-items-center text-center">
        <img
          src="/logo-lockup.png"
          alt="嘉创科技 GATRON DATA"
          class="max-w-[188px]"
        >
      </div>
      <div class="rounded-lg border border-line bg-bg px-6 pb-[22px] pt-[26px] shadow-md">
        <div class="flex items-center gap-2.5">
          <div
            class="grid h-9 w-9 shrink-0 place-items-center rounded-[10px]"
            :class="phase === 'invalid' ? 'bg-down-soft text-down' : 'bg-accent-soft text-accent'"
          >
            <ShieldX
              v-if="phase === 'invalid'"
              class="h-[19px] w-[19px]"
            />
            <ShieldCheck
              v-else
              class="h-[19px] w-[19px]"
            />
          </div>
          <div>
            <div class="text-[17px] font-bold text-ink">
              {{ phase === 'invalid' ? '邀请链接已失效' : activated ? '重置门户登录密码' : '你收到一封入驻邀请' }}
            </div>
            <div class="mt-0.5 text-[12.5px] text-ink-3">
              嘉创科技供应商门户 · 邀请码 <span class="num">{{ token }}</span>
            </div>
          </div>
        </div>
        <template v-if="phase === 'invalid'">
          <div class="mt-4 rounded-[10px] bg-down-soft px-4 py-3 text-[12.5px] leading-[1.8] text-ink-2">
            {{ invalidWhy }}。请联络我方商务重新发起邀请，拿到新链接后即可继续入驻。
          </div>
        </template>
        <template v-else-if="phase === 'loading'">
          <div class="mt-4 rounded-[10px] bg-accent-soft px-4 py-3 text-[12.5px] text-ink-2">
            正在校验邀请链接…
          </div>
        </template>
        <template v-else>
          <div class="mt-4 rounded-[10px] bg-accent-soft px-4 py-3 text-[12.5px] leading-[1.8] text-ink-2">
            <template v-if="activated">
              为 <b>{{ supName }}</b> 重置门户登录密码。该账号已激活，这条链接用于找回密码：
              设置新密码提交后即以该账号进入门户，原密码立即失效。
            </template>
            <template v-else>
              为 <b>{{ PORTAL_API_ON ? supName : target?.name }}</b> 开通供应商门户账号。下方登录账号已随邀请绑定；
              这里设置的密码<b>就是该账号今后的登录密码</b>，设置后即可开始填写入驻信息。
              链接 7 天内有效、仅可使用一次；提交后由商务确认，确认之前不进候选、不参与结算。
            </template>
          </div>
          <form
            class="mt-4"
            @submit.prevent="submit"
          >
            <div
              v-if="PORTAL_API_ON && account"
              class="flex flex-col gap-[6px]"
            >
              <label
                class="text-[12.5px] font-semibold text-ink-2"
                for="i-acct"
              >登录账号</label>
              <input
                id="i-acct"
                :value="account"
                type="text"
                readonly
                class="h-[42px] cursor-not-allowed rounded-[10px] border border-line bg-panel-2 px-3 text-[14px] text-ink-3"
              >
              <p class="text-[12px] text-ink-3">
                账号已绑定，不可修改；登录时输入它和你的登录密码。
              </p>
            </div>
            <div class="mt-3 flex flex-col gap-[6px]">
              <label
                class="text-[12.5px] font-semibold text-ink-2"
                for="i-pwd"
              >设置登录密码</label>
              <input
                id="i-pwd"
                v-model="pwd"
                type="password"
                class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[14px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
                placeholder="至少 6 位 · 即今后的登录密码"
                autocomplete="new-password"
                @input="err = ''"
              >
            </div>
            <div class="mt-3 flex flex-col gap-[6px]">
              <label
                class="text-[12.5px] font-semibold text-ink-2"
                for="i-pwd2"
              >确认登录密码</label>
              <input
                id="i-pwd2"
                v-model="pwd2"
                type="password"
                class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[14px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
                placeholder="再输入一次"
                autocomplete="new-password"
                @input="err = ''"
              >
            </div>
            <div
              class="mb-[6px] mt-2 min-h-[17px] text-[12.5px] text-down"
              :class="{ invisible: !err }"
            >
              {{ err || '占位' }}
            </div>
            <button
              type="submit"
              class="mt-1 h-[46px] w-full rounded-[10px] bg-accent text-[15px] font-semibold text-on-accent shadow-[0_8px_20px_-12px_var(--color-accent-soft-2)] transition-[filter] hover:brightness-[1.07] disabled:opacity-60"
              :disabled="busy"
            >
              <Check class="mr-1 inline h-4 w-4" />{{ busy ? '提交中…' : activated ? '设置新密码并登录' : '设置密码并开始填写' }}
            </button>
          </form>
        </template>
      </div>
      <div class="mt-[18px] text-center text-[11.5px] leading-[1.7] text-ink-3">
        <a
          href="/guide.html"
          target="_blank"
          rel="noopener"
          class="text-[12.5px] font-semibold text-accent hover:underline"
        >使用手册</a>
        <div class="mt-1">
          {{ PORTAL_API_ON ? (activated ? '密码即登录密码 · 重置后原密码立即失效 · 一次性 token 由服务端校验' : '密码即登录密码，忘了可找商务重置 · 一次性 token 由服务端校验 · 提交后由商务确认入驻资料') : '密码只保存在这次会话里（mock 先行）· 后端接入后一次性 token 由服务端校验' }}
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.portal-auth-blob-a {
  background: radial-gradient(circle, color-mix(in srgb, var(--color-accent) 16%, transparent) 0%, transparent 70%);
}
.portal-auth-blob-b {
  background: radial-gradient(circle, color-mix(in srgb, var(--color-accent-2) 13%, transparent) 0%, transparent 70%);
}
</style>
