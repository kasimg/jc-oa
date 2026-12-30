# 正式发版拆两阶段并在企微群发预告与结束通知

jc-oa 的正式发版（`~/.gatrondata-oa/release.sh`，dev 机仓外脚本）原为一条龙：门禁、构建、快照、切换、重启、验证一次跑完，发版期间用户毫无感知。2026-12-23 参照 dialect 改为显式两阶段：`--prepare` 在临时副本跑门禁、构建 jar/web/portal 并上传到远端 incoming，写准备清单 `~/.gatrondata-oa/prepared.json`（commit、产物 sha256），全程不停机；`--release` 核对准备清单、main 未前进、产物 sha256 未变（不符退出 18，须重跑 prepare），再做 pre-release 库快照、原子切换、重启、健康检查、权限对账与 prune。无参数打印用法退出 10，不保留一条龙捷径。

真实发版须用户授权阶段二；授权后用 `CronCreate` 建一次性任务执行 `--release`，延时取 dev 机 `OA_RELEASE_DELAY_MINUTES`（默认 10，与预告卡片同源），给用户反悔窗口。生产现役版本已等于 main HEAD 时阶段一输出 `PREPARE_SKIP` 退出 0，不写清单、不构建、不发预告。

企微群通知只两个事件、全部 fail-open：**发版预告**在授权阶段二后由 agent 经 ssh 调用通知脚本发出，含 **本次更新**（生产现役版本到本次 commit 的 git log 提炼的 3–8 行可感知变化，逐行 `· ` 列出）与 10 分钟倒计时，维护时长文案沿用「预计 2–3 分钟」；**发版结束通知**由 `release.sh` 阶段二末尾自行调用通知脚本发出（总耗时取自脚本内部计时），只报完成时刻与用时，不重复更新内容。失败、中止、回滚不通知。文案沿用 dialect 面向普通用户的卡片体，不展示 commit、退出码、日志路径、PR/分支。

通知脚本入仓 `scripts/wecom-notify.mjs`（可 dry-run 自测，支持 `--no-at-all` 等 dialect 同款选项），webhook key 放 dev 机 `~/.gatrondata-oa/wecom.env`（600，独立于 deploy.conf），使用 jc-oa 专用群机器人（不复用 dialect 的机器人）。接入前先 dry-run，再经用户点名向目标群发一条标明测试的消息验证送达。

## 考虑过的选项

- 保留无参数一条龙：被否，会绕过准备清单核对与反悔窗口。
- 照 dialect 三个事件（预告 / 开始 / 完成）：被否，本次只需预告与结束两个环节。
- 更新内容放结束通知（dialect 现状）：被否，用户要求提前到预告里给出。
- 更新内容压成单行（dialect 完成卡片现状）：被否，预告里 3–8 行逐条列出更易读。
- 两条通知都由 agent 调用：被否，结束通知的总耗时只有 `release.sh` 内部掌握。
- 库快照放阶段一：被否，快照与切换相隔等待窗口，回滚点数据会略旧。
