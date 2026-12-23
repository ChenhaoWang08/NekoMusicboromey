# Web 顶栏输入建议的复现与选择

2026-12-24，基线 `b69b37d`。**采用每次输入时撤销旧建议，保留 500 ms 防抖。** 最终构建通过 41/41 项顶栏功能检查及 8/8 项输入法、回车、退格与运行检查。固定 20 ms 模拟响应下，20 次独立输入的 P95 为 529.1 ms，仍未达到 100 ms。保留这项失败记录。不能用后端查找时间代替用户等待时间。

## 从输入到结果

- 基线 `frontend/src/ui/NInput.vue:108–117` 绑定输入和回车，`frontend/src/layouts/SiteHeader.vue:126–174` 在输入停顿 500 ms 后单独请求 `POST /api/music/search`。原 `searchSeq` 只在发起下一次请求时递增。新字已输入、定时器尚未触发时，旧建议仍在，并且上次请求仍能回写。原 `handleClickOutside` 第 217–221 行只收面板，迟到结果可重新打开。
- 实测基线从「小」改为「Rage」后仍显示《小苹果》。从「R」改为「小苹」后，放行旧请求，80 ms 内又出现《Rage Your Dream》。点击组件外再放行旧请求也复现。详见 [基线各项输入、预期及实际](baseline-500.json)。
- 新版 `SiteHeader.vue:122–165` 在输入变化时立即停表、取消上一请求、清空旧列表。`fetchSearchResults` 只采纳未失效的数组结果。忽略网络层取消并强制送达旧响应也不会显示旧歌。只有当前请求可以清理自己的控制器。选择、回车、回首页、点击外部、卸载及组合输入开始时复用清理逻辑（168–183、205–209、230–231、258 行）。原始词、返回 Music ID、队列与播放入口均不改动。
- 回车仍走 `router/index.js:193–195` 的 `/search?q=`。`views/SearchResultsView.vue:43–52` 和 `composables/useSearchResults.js:62–95` 并行查单曲、歌单、艺人，独立于建议。已有 `node --test frontend/tests/useSearchResults.test.js` 回归 14/14 通过。
- 截止客户端取消时，服务器可能已经开始处理。没有实验依据证明后端、数据库或第三方插件一定会终止。为避免增加真实补库风险，全部浏览器测试在本地拦截，无生产请求。

## 输入法确认与正式搜索

先前的 [四项输入法检查](ime.json) 在合成过程中发送 `keyup`，此时 `isComposing` 为真。实际的事件顺序也可能是按下 Enter 选字、合成结束、松开 Enter。`NInput.vue:117` 在松开时发出 `enter`，此时合成标志已清除。为复核这个边界，在同一版撤销旧建议逻辑上先后构建两次，测试脚本拦截全部请求，未访问生产。

| 检查 | [改动前，5/8](before-ime-final.json) | [最终构建，8/8](header-ime-final.json) |
| --- | --- | --- |
| 按下时 `isComposing=true`，确认「小苹果」后松开 | 错误跳转，发送单曲、歌单、艺人 3 次搜索 | 路由不变，只发 1 次单曲建议 |
| 按下时仅有输入法键码 229，确认「小苹」后松开 | 同样提前跳转并发出 3 次搜索 | 路由不变，只发 1 次单曲建议 |
| 确认后再按一次普通 Enter | 已提前跳到同一路由，本次未发送正式搜索 | 进入 `/search?q=小苹`，三类正式搜索各 1 次 |
| 合成中、普通确认、退格、点击外部及运行错误 | 5 项通过 | 5 项通过 |

最终 [SiteHeader.vue](../../../../frontend/src/layouts/SiteHeader.vue#L159) 仅在搜索框的 `keydown.enter` 判断是否提交，忽略合成状态、输入法键码 229 和按住键时的重复触发。未修改共用 `NInput`。测试使用浏览器合成事件验证这两种顺序，未操作操作系统输入法候选窗。重建与 Node 回归分别通过，Vite 用时 1.90 秒，Node 测试 14/14。正式回车测试使用浏览器按键。

## 防抖对照

MEASURED 为 Chrome 计时和拦截到的 POST 数。SIMULATED 为输入、曲目与响应。英语六步为 `R → Ra → Rag → Rage → Rage Your → Rage Your Dream`。七组依次为英语相邻步骤 35、120、260、450、620 ms，中文「小 → 小苹 → 小苹果」120 ms，反向删除「Rage → Rag → Ra → R」120 ms。预期维持原请求量，间隔低于 500 ms 时合并为一次。每份 JSON 的 `traffic` 含实际间隔、原输入与发出的词，`tests` 含逐项 PASS/FAIL。下表独立输入每轮均从空框开始，每组 20 次，含短前缀和整词。连续键入延迟见下一表。

| 方案 | 首次 ms | P50 ms | P95 ms | P99 ms | 七组请求量 | 总量 | P95 ≤100 ms |
| --- | ---: | ---: | ---: | ---: | --- | ---: | --- |
| [原版 500](baseline-500.json) | 531.4 | 528.3 | 529.9 | 536.2 | 1/1/1/1/6/1/1 | 12 | FAIL |
| [50](sweep-50.json) | 85.4 | 79.0 | 79.7 | 80.5 | 1/6/6/6/6/3/4 | 32 | PASS |
| [180](sweep-180.json) | 211.5 | 212.1 | 212.7 | 227.8 | 1/1/6/6/6/1/1 | 22 | FAIL |
| [320](sweep-320.json) | 349.9 | 345.7 | 354.4 | 354.5 | 1/1/1/6/6/1/1 | 17 | FAIL |
| [修复旧建议后 500](final-500.json) | 530.1 | 528.1 | 530.2 | 530.2 | 1/1/1/1/6/1/1 | 12 | FAIL |
| [再修复输入法后 500](header-final.json) | 526.9 | 527.9 | 529.1 | 529.3 | 1/1/1/1/6/1/1 | 12 | FAIL |

50 ms 使 120 ms 间隔英文输入从一次请求升至六次。180 和 320 ms 同样增加请求，且未达到延迟目标。修复仅改善过期结果和客户端取消，未观察到延迟收益。慢速键入超过 500 ms 时现有方案仍会逐次发出请求。

## 整段粘贴与连续输入分开计时

两组在修复旧建议后、调整输入法回车前的浏览器构建上执行。每个样本集英文和中文各 10 次。整段从空框一次粘贴，连续输入按上述英语六步或中文三步，间隔 80 ms。连续输入从最后一次输入事件开始计时。折中实验仅将从空框首次粘贴或插入至少两个字符的那一次防抖缩至 50 ms，保留单字追加、退格和组合输入 500 ms。

| 测试 | 整段粘贴 P95 | 连续输入 P95 | 粘贴后补词 | 粘贴后退格 | 粘贴后回车 |
| --- | ---: | ---: | ---: | ---: | ---: |
| [固定 500](fixed.json) | 528.5 ms FAIL | 535.7 ms FAIL | 1 | 1 | 3 |
| [首段 50，后续 500](hybrid.json) | 77.8 ms PASS | 536.1 ms FAIL | 2 | 2 | 4 |

后三列为粘贴后 120 ms 进行下一步的 POST 总数。回车本应只发单曲、歌单、艺人各一次。混合方案多发一次单曲搜索，退格和补词也多发一次。该方案仅用于实验。若将来有轻量、无补库副作用的建议接口，可重新验证。另见 [IME、键盘 Backspace 与点击外部](ime.json)。

## 环境和方法

Apple M5 Pro，24 GiB，macOS 26.5.2，Chrome 159.0.8154.113 无头模式，1440×900，Node 26.0.0，npm 11.12.1，Playwright Core 1.61.0，Vue 3.5.48，Vue Router 5.7.6，Vite 8.4.5 生产构建。输入顺序固定，无随机源。单浏览器上下文顺序执行。计时为捕获 input 到首个可见建议的动画帧，按最近秩计算，n=20 的 P99 等于最大值。首次指页面已加载后的首次交互，未含 Chrome 启动、下载和服务端冷启动。计时有浏览器调度和渲染抖动，小样本仅供同机比较。

[脚本](../../bench/ui/suggestions.cjs) 将 `https://test.invalid` 映射到本地构建，禁用 Service Worker，拦截所有请求。只返回四首固定模拟曲目的第一条前缀命中，未命中为 `success:false, results:null`。延时 20 ms 另加调度和序列化开销。额外测试由闸门控制旧响应的时序，注入网络中断、503 和无效 JSON。此处只测 Web 请求与渲染，不评价召回、数据库性能或生产网络。IME 用合成事件，Backspace 用真实浏览器按键。未覆盖操作系统候选窗、移动客户端、真实登录和播放。

## 复跑和回退

从仓库根目录执行，需已准备前端依赖、Chrome、可解析的 `playwright-core@1.61.0`。也可通过 `PW_MODULE` 指向外部已安装模块、`CHROME_PATH` 指向 Chrome 可执行文件。直接运行脚本会更新同名 JSON。以下命令把脚本复制到临时目录，输出不覆盖历史证据。脚本在 `header-final`、`ime-final` 或 `final` 模式遇到功能错误时返回非零码，100 ms 目标在 JSON 中独立记录。`sweep` 只在内存修改基线构建中的唯一计时器，若 Vite 输出变化导致匹配失败则中止。`hybrid` 只在输入事件触发的计时器上模拟折中策略，不写入构建文件。

```sh
set -eu
tmp=$(mktemp -d)
mkdir -p "$tmp/bench/ui"
script="$tmp/bench/ui/suggestions.cjs"
cp docs/music_search_optimization/bench/ui/suggestions.cjs "$script"
export PW_MODULE="${PW_MODULE:-$(node -p "require.resolve('playwright-core')")}"
export npm_config_offline=true npm_config_update_notifier=false
echo "本次结果写入 $tmp/evidence/ui"
git archive b69b37d frontend | tar -x -C "$tmp"
ln -s "$PWD/frontend/node_modules" "$tmp/frontend/node_modules"
npm --prefix "$tmp/frontend" run build
SITE="$tmp/backend/src/main/resources/site" node "$script" baseline
SITE="$tmp/backend/src/main/resources/site" node "$script" sweep
# 以下重放保留撤销建议功能，只在临时副本复原改动前的回车行为。
cp frontend/src/layouts/SiteHeader.vue "$tmp/frontend/src/layouts/SiteHeader.vue"
python3 - "$tmp/frontend/src/layouts/SiteHeader.vue" <<'PY_HEADER'
from pathlib import Path
import sys
p = Path(sys.argv[1])
s = p.read_text()
assert '@keydown.enter="performSearch"' in s
s = s.replace('@keydown.enter="performSearch"', '@enter="performSearch"')
s = s.replace('event.isComposing || event.keyCode === 229 || event.repeat || ', 'event?.isComposing || ')
p.write_text(s)
PY_HEADER
npm --prefix "$tmp/frontend" run build -- --outDir "$tmp/before"
# ime-repro 预期失败，逐项查看 before-ime-final.json 的 3 项 FAIL。
if SITE="$tmp/before" node "$script" ime-repro
then
  echo "未复现旧行为，请核对回车处理"
  exit 1
fi
python3 - "$tmp/evidence/ui/before-ime-final.json" <<'PY_REPRO'
import json, pathlib, sys
tests = json.loads(pathlib.Path(sys.argv[1]).read_text())["tests"]
assert [t["name"] for t in tests if t["status"] == "FAIL"] == [
    "ime-enter-release", "ime-enter-release", "enter-after-composition"
]
PY_REPRO
SITE="$tmp/before" node "$script" final
SITE="$tmp/before" node "$script" ime
SITE="$tmp/before" node "$script" fixed
SITE="$tmp/before" node "$script" hybrid
npm --prefix frontend run build -- --outDir "$tmp/after"
node --test frontend/tests/*.test.js
SITE="$tmp/after" node "$script" ime-final
SITE="$tmp/after" node "$script" header-final
```

回退前先核对 `git diff b69b37d -- frontend/src/layouts/SiteHeader.vue`。仅在没有其他人的同文件改动时恢复该文件至基线，存在其他改动则只撤回本次建议处理差异。重新执行 `npm --prefix frontend run build` 与 `baseline`，确认原键速请求量。无需 API、索引、数据库、运行配置或依赖迁移。回退会重新暴露已记录的四项过期结果问题。
