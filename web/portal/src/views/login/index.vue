<script setup lang="ts">
// 门户登录 — 供应商账号 s00xx 由商务邀约生成; 走一次性邀请链接进来的先落在 /invite/:token 自设密码
// API 轨 (PORTAL_API_ON): POST /api/portal/login 真实 s00xx+BCrypt, 失败文案照后端 message 原样上屏
// (SUP-0008 错密码/账号不存在; 密码验对后的子状态分流 SUP-0021 已提交待商务确认 /
// SUP-0022 已停用, 2026-11-07 B6b; 待完善无单放行续填 2026-11-12, 曾用 SUP-0020 已退役);
// 首登强制改密 (mustChangePassword) 照主门户口径就地切出改密卡
// (旧密码复用登录框已输入值), 改密成功用新口令重登一次再进门户; mock 轨: 演示账号自动填入 (开关关时不发请求)。
// 登录回跳 (B6b, 与主站同单源 utils/redirect): 守卫 / 401 出口带来的 ?redirect= 是站内地址就回原页, 否则进 /portal
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { SUPPLIERS, type Supplier } from '@/data/suppliers'
import { REDIRECT_KEY, safeRedirect } from '@/utils/redirect'
import { PORTAL_API_ON, changePassword, portalLogin } from '../../data'
import { saveSession } from '../../session'

const router = useRouter()
const route = useRoute()
/** 登录成功落点: 合格回跳地址优先, 否则门户首页 (改密卡不换页, 两条成功路径共用) */
const landing = safeRedirect(route.query[REDIRECT_KEY]) || '/portal'
const user = ref('')
const password = ref('')
const err = ref('')
const busy = ref(false)

// API 轨: 首登强制改密卡 (POST /api/auth/password 只认已建会话, 故先登录再改; 样板照主站登录页抄形)
const pwdMode = ref(false)
const newPw = ref('')
const confirmPw = ref('')

const DEMO = [
  { user: 's0030', name: '[UI测试]邀约侦察供应商', note: '已完善 · 启用' },
  { user: 's0001', name: '成都云标数据服务有限公司', note: '有项目/结算' },
]
const DEMO_PWD = 'recon@2026'

/** s00xx 编号撞车时优先财务演示档案(S001–S004, 带项目/结算数据), 其余走 S-00xx 入驻档 */
function supplierFor(userNo: string): Supplier | undefined {
  const cands = SUPPLIERS.filter((s) => {
    const m = /^S-?(\d+)$/.exec(s.id)
    return m?.[1] && `s${m[1].padStart(4, '0')}` === userNo
  })
  return cands.find((s) => !s.id.includes('-')) ?? cands[0]
}

async function submit(): Promise<void> {
  if (busy.value) return
  const u = user.value.trim().toLowerCase()
  err.value = ''
  if (PORTAL_API_ON) {
    // 真实账号: 后端 BCrypt 校验 + 会话 Cookie, 失败文案照后端 message
    busy.value = true
    try {
      const d = await portalLogin(u, password.value)
      if (d.mustChangePassword) {
        // 后端 MustChangePasswordFilter 会 403 掉除 /api/auth/** 外的一切, 故此处只切卡不写会话不进页
        pwdMode.value = true
        newPw.value = ''
        confirmPw.value = ''
        return
      }
      saveSession({ user: d.user, name: d.name, sid: d.sid })
      router.push(landing)
    } catch (e) {
      err.value = e instanceof Error ? e.message : String(e)
    } finally {
      busy.value = false
    }
    return
  }
  const hit = /^s\d{4}$/.test(u) ? supplierFor(u) : undefined
  if (!hit || password.value !== DEMO_PWD) {
    err.value = '账号或密码不正确 —— 供应商账号由商务邀约生成，忘记密码找商务重置'
    return
  }
  saveSession({ user: u, name: hit.name, sid: hit.id })
  router.push(landing)
}

/** 改密成功后用新口令重登一次: 重建会话 + 写门户 session 再进门户 (主站 loginApi 重登同款; 旧密码=登录框已输入值) */
async function submitPassword(): Promise<void> {
  if (busy.value) return
  err.value = ''
  if (newPw.value !== confirmPw.value) {
    err.value = '两次输入的新密码不一致'
    return
  }
  busy.value = true
  try {
    await changePassword(password.value, newPw.value)
    const d = await portalLogin(user.value.trim().toLowerCase(), newPw.value)
    if (d.mustChangePassword) {
      err.value = '改密后仍被要求修改初始密码，请联系管理员'
      return
    }
    saveSession({ user: d.user, name: d.name, sid: d.sid })
    pwdMode.value = false
    password.value = ''
    router.push(landing)
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
  } finally {
    busy.value = false
  }
}

function backToLogin(): void {
  pwdMode.value = false
  password.value = ''
  err.value = ''
}

function fillDemo(acc: string): void {
  user.value = acc
  password.value = DEMO_PWD
  err.value = ''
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
        <div class="mt-[18px] text-[19px] font-semibold tracking-[-.02em] text-ink">
          供应商门户
        </div>
        <div class="mt-[5px] text-[13px] text-ink-3">
          嘉创科技合作伙伴自助平台
        </div>
      </div>

      <!-- 首登强制改密卡 (仅 API 轨会出现: 后端 must_change_password=true; 形照主站登录页) -->
      <form
        v-if="pwdMode"
        class="rounded-lg border border-line bg-bg px-6 pb-[22px] pt-[26px] shadow-md"
        @submit.prevent="submitPassword"
      >
        <div class="mb-[14px] rounded-[9px] bg-panel-2 px-3 py-2.5 text-[12.5px] leading-[1.7] text-ink-2">
          账号 <b class="text-ink">{{ user }}</b> 仍是初始密码，须先改为本人密码才能进入门户。
          密码规则：至少 8 位，且同时包含字母与数字。
        </div>
        <div class="mb-[14px] flex flex-col gap-[6px]">
          <label
            class="text-[12.5px] font-semibold text-ink-2"
            for="p-new"
          >新密码</label>
          <input
            id="p-new"
            v-model="newPw"
            type="password"
            class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[14px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
            placeholder="请输入新密码"
            autocomplete="new-password"
          >
        </div>
        <div class="mb-1 flex flex-col gap-[6px]">
          <label
            class="text-[12.5px] font-semibold text-ink-2"
            for="p-confirm"
          >确认新密码</label>
          <input
            id="p-confirm"
            v-model="confirmPw"
            type="password"
            class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[14px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
            placeholder="请再次输入新密码"
            autocomplete="new-password"
          >
        </div>
        <div
          class="mb-[10px] ml-0.5 min-h-[17px] pt-1 text-[12.5px] text-down"
          :class="{ invisible: !err }"
        >
          {{ err || '占位' }}
        </div>
        <button
          type="submit"
          class="h-[46px] w-full rounded-[10px] bg-accent text-[15px] font-semibold text-on-accent shadow-[0_8px_20px_-12px_var(--color-accent-soft-2)] transition-[filter] hover:brightness-[1.07]"
        >
          修改并进入
        </button>
        <button
          type="button"
          class="mt-3 w-full text-[12.5px] text-ink-3 hover:text-ink-2"
          @click="backToLogin"
        >
          返回登录
        </button>
      </form>

      <form
        v-else
        class="rounded-lg border border-line bg-bg px-6 pb-[22px] pt-[26px] shadow-md"
        @submit.prevent="submit"
      >
        <div class="mb-[14px] flex flex-col gap-[6px]">
          <label
            class="text-[12.5px] font-semibold text-ink-2"
            for="p-user"
          >账号</label>
          <input
            id="p-user"
            v-model="user"
            class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[14px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
            placeholder="s00xx · 商务邀约生成"
            autocomplete="username"
          >
        </div>
        <div class="mb-1 flex flex-col gap-[6px]">
          <label
            class="text-[12.5px] font-semibold text-ink-2"
            for="p-pwd"
          >密码</label>
          <input
            id="p-pwd"
            v-model="password"
            type="password"
            class="h-[42px] rounded-[10px] border border-line bg-panel-2 px-3 text-[14px] outline-none transition-colors placeholder:text-ink-3 focus:border-accent focus:bg-bg focus:ring-[3px] focus:ring-accent-soft"
            placeholder="请输入密码"
            autocomplete="current-password"
          >
        </div>
        <div
          class="mb-[10px] ml-0.5 min-h-[17px] pt-1 text-[12.5px] text-down"
          :class="{ invisible: !err }"
        >
          {{ err || '占位' }}
        </div>
        <button
          type="submit"
          class="h-[46px] w-full rounded-[10px] bg-accent text-[15px] font-semibold text-on-accent shadow-[0_8px_20px_-12px_var(--color-accent-soft-2)] transition-[filter] hover:brightness-[1.07] disabled:opacity-60"
          :disabled="busy"
        >
          {{ busy ? '登录中…' : '登录' }}
        </button>

        <details
          v-if="!PORTAL_API_ON"
          class="mt-4 border-t border-line pt-[14px]"
        >
          <summary class="flex cursor-pointer list-none items-center gap-[6px] text-[12.5px] text-ink-2 select-none">
            演示账号 · 点一行自动填入
            <svg
              class="ml-auto h-3.5 w-3.5 text-ink-3 transition-transform"
              viewBox="0 0 16 16"
              fill="none"
              stroke="currentColor"
              stroke-width="1.5"
            >
              <path d="M3 6l5 5 5-5" />
            </svg>
          </summary>
          <!-- 演示账号表留裸表 (列表控件统一刀3批6 点名): 点行自动填账号密码的表单助手, 非数据台账 ——
               迁 OaTable 会带出表头与分页条噪音, 换壳必变行为 -->
          <table class="mt-[10px] w-full border-collapse text-[12.5px]">
            <tbody>
              <tr
                v-for="acc in DEMO"
                :key="acc.user"
                class="cursor-pointer border-b border-line last:border-0 hover:bg-panel-2"
                @click="fillDemo(acc.user)"
              >
                <td class="px-2 py-[6px] font-semibold text-ink">
                  {{ acc.user }}
                </td>
                <td class="max-w-[180px] truncate px-2 py-[6px] text-ink-2">
                  {{ acc.name }}
                </td>
                <td class="px-2 py-[6px] text-right text-ink-3">
                  {{ acc.note }}
                </td>
              </tr>
            </tbody>
          </table>
        </details>
      </form>

      <div class="mt-[18px] text-center text-[11.5px] leading-[1.7] text-ink-3">
        <a
          href="/guide.html"
          target="_blank"
          rel="noopener"
          class="text-[12.5px] font-semibold text-accent hover:underline"
        >使用手册</a>
        <div class="mt-1">
          收到邀请链接的，直接打开链接自设密码即可，无需在这里登录
        </div>
        <div>© 2026 镇江嘉创网络科技有限公司</div>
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
