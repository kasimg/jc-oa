---
name: uniapp-test
description: jc-oa app 真机测试链唯一入口（HBuilderX CLI 封装：编译冒烟/运行到安卓真机/日志/截图/推送测试/云打包危险动作拦截）。触发：app 编译、真机测试、运行到手机、真机日志、截图、云打包、推送测试、发推送、横幅、HBuilderX、uniapp、缺少编译器模块、编译器模块、预编译器错误。
---

# uniapp-test — app 真机链唯一入口

对 `app/`（经典 uni-app Vue3 CLI 工程）的一切 HBuilderX CLI 操作**一律**
`bash app/tools/uniapp-test.sh <子命令>`，禁止裸敲 `cli` 命令——cli 退出码恒 0，
成败判定（扫 `error:` 行与中文失败文案）与前置（HBuilderX 进程/登录态/项目导入/死项目清理）只在脚本里。
子命令：check / compile / run〔--ios --custom〕/ log / shot / push-test / base info|build / pack〔--config〕/ publish
（`--project` 可指向任意 app 目录副本；真机/打包/基座/推送测试全套已 CLI 化，GUI 零手点，详见铁律 6 与推送 SOP）。

## 铁律

1. **App 端本地编译入口**：`bash app/tools/uniapp-test.sh compile`（默认走 `pnpm build:app` 快速验证；`compile --hx` 走 HBuilderX cli；`app/` 的 lint/typecheck/vitest 归 `harness` fast 门禁）。
2. **HBuilderX 源码编译的两个机器侧前提**（2026-10-27 反汇编 HBuilderX 5.33 定位；与
   node_modules 布局无关，pnpm 默认隔离布局即可）：
   - HBuilderX 对 cli 工程的 vue3 识别**只认 `vite.config.js`/`vite.config.ts` 存在**（硬编码）。
     本工程真配置是 `vite.config.mts`，仓库里的 `vite.config.ts` 是为 HBuilderX 识别垫的壳；
     HX 自身编译（GUI 运行/制作基座，不认 --config）会优先加载 .ts 壳并按 CJS 捆包——壳因此
     写成动态 `import("#vite-config")`（`package.json` 的 imports 字段指 .mts，2026-10-28 推送
     复测刀落地）：裸说明符被 vite externalize-deps 外置、import() 原样保留，运行时经 node
     ESM 加载。相对路径动态 import 三种写法都活不下来——写死被常量折叠、模板串被当 glob、
     拼运行时表达式被改抛错桩（esbuild 捆包语义），勿改回；全部 uni 脚本仍显式 `--config vite.config.mts`。
     （2026-10-28 复测定性修正：main 上老壳写法在 HX Node 路径修好后也可编译活——当时
     卡编译的真根因是 nvm node 不可见；壳保留勿回改。）
   - HBuilderX 注入编译子进程的白名单 map（`HX_PLUGIN_PATHS`，源自 `uniapp-extension` 的
     `COMMON_COMPILER_PLUGIN_IDS`）**不含 `compile-typescript`**，而项目侧
     `@dcloudio/uni-cli-shared/dist/hbx/pluginPaths.js` 只要 map 存在就只查 map 不回退 →
     「预编译器错误…已停止运行」。改 HBuilderX 本体不可行：防篡改自检会还原文件并弹窗
     （2026-10-27 实测「检测到插件 uniapp-extension 代码被篡改」）。根治（2026-10-27 落地）：
     项目侧 `pnpm patch uni-cli-shared`，pluginPaths 三级回退（map → `UNI_HBUILDERX_PLUGINS`
     → darwin 本机 HX 插件目录），HBuilderX 本体零改动。`check` 有双探针（项目补丁 jc-oa
     标记 / HX 插件目录）。
3. **编译器版本随 HBuilderX 同线升级是惯例**：`app/package.json` 的 8 个 `@dcloudio/*` 包形如
   `3.0.0-<HBuilderX版本><日期>001`，取 npm `@dcloudio/uni-app` 的 vue3 latest 对齐。当前配对
   （2026-10-27）：HBuilderX 5.33 ↔ `3.0.0-5030320261023001`。
4. **真机联调 BASE_URL**：`VITE_API_BASE`（`app/.env.development.local` 或构建环境变量）指向 dev 机 LAN 地址；
   `localhost` 真机不可达。`check` 子命令回显生效值。
5. run 前先 `compile` 确认编译干净再 `run`，省真机往返；pack/publish/base build 消耗 DCloud
   云端资源，无 `--yes-i-know-cost` 一律拒绝，agent 还须先向用户口头确认过才可带该参数。
   `push-test` 由**用户手动发起**（agent 不得自主发送，属对外触达用户设备的动作）。
6. **全套真机/打包链已 CLI 化，GUI 零手点**（2026-10-28 落地，命令签名实测自 HX 5.33）：
   - `base info` 基座信息（免费只读）；`base build` = Android 自定义调试基座（`pack --iscustom
     true --safemode true` + 钦定包名 + 云端证书，产物落 `dist/debug/android_debug.apk`，
     等价 GUI「制作自定义调试基座」；云端排队可长达 20 分钟）。
   - `run --ios` 走 `launch app-ios --iosTarget device`（设备平台值是 `ios-iPhone` 不是 `ios`）；
     `run --custom` 走 `--playground custom --customType local`（Android/iOS 同参；iOS 自定义
     基座细分参数 customType/ipaPath 尚未真机验证）。
   - `pack --config <json>` 全量配置透传（iOS/自有证书场景，含密码 json 放本机不入库）。
   - `shot` 走 adb 直截（`cli screencap` 只认 uni-app x，经典 uni-app 报「该命令仅支持
     uni-app x 项目」，2026-10-28 实测）；仅 Android，iOS 走 Xcode/QuickTime。
   - `push-test` 经 uniCloud relay 发测试推送（`--cid` 缺省自动查槽位库最新活跃 cid；
     relay 凭据在 Linux 机 `server/dev-env.local`，脚本远程展开不落本地）。
   - cli 登录态自动探针（`common_ready` 内置）：`user info` 未登录时读 `app/hx-auth.local`
     （`HX_CLI_USER=`/`HX_CLI_PASS=` 两行，`*.local` 已 gitignore）自动 login。
   - **`pack --precheck` 仅支持 uni-app x 项目**，经典 uni-app 传入被拒（2026-10-28 实测），
     脚本不设 precheck 子命令，打包前校验由 `compile --hx` 承担。
   - 三条替代不掉的体系依赖：HX 进程必须活着（cli 是 IDE 遥控器，脚本 `open -a` 唤起）；
     苹果侧手续（证书/profile/UDID 登记/首装信任开发者）；DCloud 网页侧一次性资源
     （云端证书/打包配额）。
   - 自制基座证书路线已定盘：DCloud 云端证书（同账号同包名同证书）与 uniPush 配置页登记的
     SHA1 同源（外包 APK 实测过推送），DCloud 侧零改动；仓库无自有证书，此路线无分叉。

## 推送测试 SOP（2026-10-28 全链实测沉淀）

前置：Linux 机槽位 api 在跑（relay 凭据 `PUSH_RELAY_URL/SECRET` 在其 `server/dev-env.local`）；
manifest 已启用 Push（main/分支一致，2026-10-28 起）；设备 USB 在线。

1. `bash app/tools/uniapp-test.sh run --custom` —— 编译+装自制基座+启动（自制基座已登记，
   免重做；标准基座收不到本应用推送）。
2. 真机三步：同意隐私政策 → 登录（使用测试环境账号与口令）→ 允许
   通知权限（uni-push 不自动弹授权框，须系统设置手动开——缺陷候选）。
3. 查 cid 落库：`sys_push_device`（ssh Linux 机 `docker exec infra-postgres psql -U infra -d
   oa-dev`）——登录即上报，落了才知往哪推。
4. 通道验证：`bash app/tools/uniapp-test.sh push-test --title x --content y` —— 直推测试
   消息，手机弹通知 = relay→uniPush→设备通。
5. 业务链验证：业务动作触发（结算申请→商务负责人，受众=项目商务负责人配置；curl 模拟
   配方见 memory）；站内信落 `sys_message`，推送走 `sys_msg_route`（同模板多行 site/push）。
6. 横幅：架构=relay 透传（`force_notification:false`）+ app 端 receive 自渲染紧急档本地
   通知（`push.ts`，importance=4 渠道 `jc_oa_push_high_v1`）——app 后台横幅可弹。
7. 边界（已定盘）：在线通道「时好时坏」取决于个推长连接（app 刚拉起要等 ~30s 建连再发；
   息屏/冻结期丢）；**息屏/后台稳定到达必须厂商通道**（OPPO 四件套要应用上线后才能拿，
   正式分发阶段办理）。

## 坑（实测沉淀）

- cli 退出码恒 0，且失败输出可能没有 `error:` 行（中文文案「编译失败。」「缺少编译器模块」
  「预编译器错误」）——只扫 error: 会假绿（2026-10-27 实测踩过）。
- 设备序列号从 `devices list` 输出的【】里提取，不写死。
- 本机 bash 3.2：脚本内禁关联数组/`${var,,}` 等新语法；改脚本先读头注。
- HBuilderX 必须在跑且项目已导入——脚本 `common_ready` 已编码，手工必漏。
- **Dock/Launchpad 唤起的 HX 拿不到 nvm node**（PATH 不含 `~/.nvm/...`），编译报
  「cli项目运行依赖本地的Nodejs环境」——修法：HX 设置→运行配置→Node 路径填 nvm node
  绝对路径（一次性，持久化），2026-10-28 实测生效；脚本 `open -a` 唤起同走此配置。
- HX 项目列表可同名并存（main 工作区与 worktree 的 app 都叫「app」），`--project` 绝对路径
  是唯一区分手段——操作前确认指向的是目标工作区，别只看项目名。
- **while+case 旗标分支漏 shift = 死循环空转**（R 状态、无输出、无子进程，2026-10-28
  `run --custom` 踩过）——给 run/log/shot 加旗标参数时 shift 必须与 case 分支同在。
- **`die` 在 `$(...)` 命令替换里只退出子壳**，主脚本带着空值继续跑（2026-10-28 实测：
  无设备时 `id=$(resolve_device ...)` 后照常打出「运行到真机: (空)」）——凡 $() 捕获
  resolve_device 结果处必须跟 `[[ -n $id ]] || exit 1` 兜底。
- **run 的 bash 不退出 ≠ 卡死**：运行模式编译服务（`vite-plugin-uni/bin/uni.js`，vite dev
  server）常驻不退；但下一轮 run 起新编译会**死等锁卡死**在「HBuilderX Version」行
  （2026-10-28 连卡两轮）——重跑前先 `pgrep -f vite-plugin-uni | xargs kill -9`；
  部署成败看日志「应用【app】已启动」，不等 bash 退出。
- **透传到达时序**：app 刚被 run 拉起时长连接未就绪，立即发推送会静默丢失（relay 照样回
  sent=1！uniPush 在线消息不排队不补发）——发送前等 ~30s 或让 app 前台跑一会儿。
- **查库别用 limit/截断糊关键列**（2026-10-28 误判一次）：`sys_msg_route limit 8` 截断把
  已有的 push 渠道行看成缺失，差点重复补行——核对路由/配置表时 select 全量关键列。

## plus.android 原生桥三坑（2026-10-28 推送横幅刀一次踩齐）

项目 `push.ts` 的 receive 自渲染（透传→紧急档本地通知）是全仓首例 plus.android 用法：

1. `getSystemService` 等**现成原生对象必须再 `importClass(obj)`** 才有方法表——
   否则 `createNotificationChannel is not a function`；`importClass` 后 `new` 出来的
   实例不用。
2. **Java public 字段经桥读不到**（`appInfo.icon` 返回 undefined，importClass 也救不了）
   ——需要资源 id 时用 AOSP 内置（`android.R$drawable.ic_dialog_info`，类静态字段访问
   已验证可行）。
3. **smallIcon 无效时 `notify()` 不抛但系统静默拒收**（无记录、无异常、无横幅）——
   排查只能 `dumpsys notification --noredact` 对账活跃记录/渠道配置，别信调用成功。
