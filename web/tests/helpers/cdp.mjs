/**
 * 零依赖 CDP 夹具 —— 驱动本机已有的 headless 浏览器, 不引 playwright。
 *
 * 为什么单独一层 (分析 S8: SRC 93 个 .mjs 各自复制登录/超时/截图样板):
 * 起浏览器、导航、等就绪、截图、控制台采集只在这里实现一次, 走查脚本只管「走哪些页、判什么」。
 *
 * 三条经验照搬 SRC/tests/blackbox-browser.mjs:
 *   · 等真实信号而不是拍脑袋 sleep —— 「/api 在途请求清零 + 正文渲染够长」才是就绪。
 *     它的头注记着一段误诊史: 等太快会表现为按钮卡住/整页空白, 看着像服务端故障, 其实是测试自己太快。
 *   · 截图是证据不是断言 —— 拿不到图只记一行, 绝不因此判红。
 *   · 浏览器可执行文件按缓存目录里实际存在的那份解析 —— playwright 的版本号与目录常对不上。
 *
 * 另两条是本仓 headless 实测 (见 docs/history/optim-TASKS.md OPT-11/09 的落地记录):
 *   · 一个实例只开一个 target: 第二个 target 截图恒是全白 PNG (页面其实渲染了)。换页面走同一 target 的 Page.navigate。
 *   · Runtime.evaluate 的返回值在 result.result.value 两层里, 取错层会「副作用都执行了但打印全是 undefined」。
 */
import { spawn } from 'node:child_process'
import { existsSync, mkdirSync, mkdtempSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const wait = (ms) => new Promise((r) => setTimeout(r, ms))

// playwright 缓存里 headless shell 与完整版并存, 平台子目录名随 OS/arch 变 (mac-arm64 / linux64), 不写死
const BIN_TAILS = [
  'chrome-headless-shell-mac-arm64/chrome-headless-shell',
  'chrome-headless-shell-linux64/chrome-headless-shell',
  'chrome-mac-arm64/Chromium.app/Contents/MacOS/Chromium',
  'chrome-mac/Chromium.app/Contents/MacOS/Chromium',
  'chrome-linux64/chrome',
]

/** 找一份能起的浏览器: CHROME_PATH > playwright 缓存 (新版本号优先) > 本机 Edge / Chrome */
export function findBrowser() {
  if (process.env.CHROME_PATH && existsSync(process.env.CHROME_PATH)) return process.env.CHROME_PATH
  const home = process.env.HOME || ''
  const caches = [join(home, 'Library', 'Caches', 'ms-playwright'), join(home, '.cache', 'ms-playwright')]
  for (const c of caches) {
    if (!existsSync(c)) continue
    const dirs = (p) => readdirSync(c).filter((d) => d.startsWith(p)).sort().reverse()
    for (const v of [...dirs('chromium_headless_shell-'), ...dirs('chromium-')]) {
      for (const t of BIN_TAILS) {
        const p = join(c, v, t)
        if (existsSync(p)) return p
      }
    }
  }
  return [
    '/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge',
    '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  ].find((p) => existsSync(p)) || null
}

/** 起一个 headless 实例并连上它的 CDP (自带独立临时 profile, 不碰用户真实浏览器) */
export async function openBrowser({ width = 1280, height = 800 } = {}) {
  const exe = findBrowser()
  if (!exe) throw new Error('未找到可起的 headless 浏览器 (设 CHROME_PATH 指一份, 或 npx playwright install chromium)')
  const port = 9300 + Math.floor(Math.random() * 500)
  const profile = mkdtempSync(join(tmpdir(), 'oa-walk-'))
  const proc = spawn(exe, [
    '--headless=new',
    `--remote-debugging-port=${port}`,
    `--user-data-dir=${profile}`,
    '--disable-extensions',
    '--no-first-run',
    `--window-size=${width},${height}`,
    // Ubuntu 23.10+ AppArmor 禁非特权 userns, chrome 起不来 (FATAL: No usable sandbox);
    // 走查机显式开 OA_WALK_NO_SANDBOX=1 追加 --no-sandbox (临时 profile + headless, 仅本机走查用)
    ...(process.env.OA_WALK_NO_SANDBOX === '1' ? ['--no-sandbox'] : []),
  ], { stdio: 'ignore' })

  let url = null
  for (let i = 0; i < 60; i++) {
    try {
      const res = await fetch(`http://127.0.0.1:${port}/json/version`)
      const j = await res.json()
      if (j.webSocketDebuggerUrl) { url = j.webSocketDebuggerUrl; break }
    } catch { /* 浏览器还没起完, 继续探 */ }
    await wait(250)
  }
  if (!url) { proc.kill(); throw new Error('CDP 端口未就绪 (浏览器起不来或被别的实例占了)') }

  const ws = new WebSocket(url)
  await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej })

  const pending = new Map()
  let seq = 0
  const self = {
    proc,
    port,
    onEvent: null,
    cmd: (method, params = {}, sessionId) =>
      new Promise((res, rej) => {
        const id = ++seq
        pending.set(id, { res, rej })
        ws.send(JSON.stringify({ id, method, params, ...(sessionId ? { sessionId } : {}) }))
      }),
    async close() {
      try { ws.close() } catch { /* 已断 */ }
      proc.kill()
      // 浏览器进程异步收尾, 临时 profile 常还剩文件在写 —— 重试而不是让它掀掉结果输出
      for (let i = 0; i < 10; i++) {
        try {
          rmSync(profile, { recursive: true, force: true })
          return
        } catch {
          await wait(300)
        }
      }
    },
  }
  ws.onmessage = (e) => {
    const m = JSON.parse(e.data)
    if (m.id && pending.has(m.id)) {
      const p = pending.get(m.id)
      pending.delete(m.id)
      if (m.error) p.rej(new Error(`${m.error.message} (${m.method})`))
      else p.res(m.result)
    } else if (m.method && self.onEvent) {
      self.onEvent(m)
    }
  }
  return self
}

/**
 * 单 target 页面对象。网络与异常都在这里累计, 上层只问「就绪了吗 / 有 JS 错吗 / 截一张」。
 */
export class Walk {
  constructor(browser, { width = 1280, height = 800 } = {}) {
    this.b = browser
    this.w = width
    this.h = height
    this.sessionId = null
    this.inflight = new Map()
    this.apiLog = []
    this.apiBad = []
    this.stuck = 0
    this.errors = []
  }

  async open() {
    const { targetId } = await this.b.cmd('Target.createTarget', { url: 'about:blank' })
    const { sessionId } = await this.b.cmd('Target.attachToTarget', { targetId, flatten: true })
    this.sessionId = sessionId
    // 事件按 sessionId 认领; 本实例只开一个 target, 故不再按 targetId 二次筛
    this.b.onEvent = (m) => {
      if (!m.sessionId || m.sessionId === this.sessionId) this.onEvent(m.method, m.params)
    }
    await this.s('Page.enable')
    await this.s('Runtime.enable')
    await this.s('Network.enable')
    await this.s('Emulation.setDeviceMetricsOverride', { width: this.w, height: this.h, deviceScaleFactor: 1, mobile: false })
    return this
  }

  s(method, params = {}) {
    return this.b.cmd(method, params, this.sessionId)
  }

  onEvent(method, p) {
    if (method === 'Network.requestWillBeSent' && p.request.url.includes('/api/')) {
      this.inflight.set(p.requestId, p.request.method)
    } else if (method === 'Network.responseReceived' && p.response.url.includes('/api/')) {
      this.inflight.delete(p.requestId)
      const line = `${p.response.status} ${p.response.url.replace(/^https?:\/\/[^/]+/, '')}`
      this.apiLog.push(line)
      if (p.response.status >= 400) this.apiBad.push(line)
    } else if (method === 'Network.loadingFailed') {
      this.inflight.delete(p.requestId)
    } else if (method === 'Runtime.exceptionThrown') {
      const d = p.exceptionDetails
      this.errors.push(d.exception?.description || d.text || 'exception')
    } else if (method === 'Runtime.consoleAPICalled' && p.type === 'error') {
      this.errors.push((p.args || []).map((a) => a.value ?? a.description ?? a.type).join(' '))
    }
  }

  /** 每次 navigate 前注入脚本 (等价于 playwright 的 addInitScript): 路由闸口读的会话键靠它写进 localStorage */
  async initScript(source) {
    await this.s('Page.addScriptToEvaluateOnNewDocument', { source })
  }

  async goto(url) {
    await this.s('Page.navigate', { url })
  }

  async evalJs(expression) {
    const r = await this.s('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text)
    return r.result && r.result.value
  }

  textLen() {
    return this.evalJs('document.body ? document.body.innerText.replace(/\\s+/g," ").trim().length : 0')
  }

  /**
   * 等就绪: 正文达到阈值 + (/api 在途清零, 或连续几轮正文不再变且请求挂着 —— 那是代理与后端的慢,
   * 不是页面崩, 等到底只会误判红: SRC 对隧道窄的同款处置)。
   * 执行上下文被导航销毁时重试 (登录后的整页刷新正好卡在这一刻, SRC:78-87 同款处理)。
   */
  async ready({ timeout = 30000, minText = 200, label = '', stall = 3000 } = {}) {
    const deadline = Date.now() + timeout
    let last = -1
    let same = 0
    let stable = 0
    let hitAt = 0
    while (Date.now() < deadline) {
      try {
        const n = await this.textLen()
        same = n === last ? same + 1 : 0
        last = n
        if (n < minText) {
          stable = 0
          hitAt = 0
        } else {
          if (!hitAt) hitAt = Date.now()
          if (this.inflight.size === 0) {
            if (++stable >= 2) return n
          } else if (same >= 3 && Date.now() - hitAt >= stall) {
            this.stuck = Math.max(this.stuck, this.inflight.size)
            return n
          }
        }
      } catch (e) {
        if (!/context was destroyed|Cannot find context/i.test(String(e && e.message))) throw e
        same = 0
        stable = 0
      }
      await wait(200)
    }
    if (minText <= 0) return last
    throw new Error(`等就绪超时 ${label || ''}: 正文 ${last < 0 ? '?' : last} 字, 在途请求 ${this.inflight.size}`)
  }

  /** 截图是证据: 失败只回 false, 不进断言 */
  async shot(file) {
    try {
      mkdirSync(join(file, '..'), { recursive: true })
      const { data } = await this.s('Page.captureScreenshot', { format: 'png' })
      writeFileSync(file, Buffer.from(data, 'base64'))
      return true
    } catch (e) {
      console.log(`  · 截图「${file.split('/').pop()}」失败, 跳过（不影响判定）: ${String(e.message).slice(0, 80)}`)
      return false
    }
  }

  /** 登录前的 401 与「登录已过期」是本应用正常噪音 (SRC 同款过滤), 其余 JS 错误都算 */
  realErrors() {
    return this.errors.filter((e) => !/401|登录已过期|Unauthorized/i.test(e))
  }
}
