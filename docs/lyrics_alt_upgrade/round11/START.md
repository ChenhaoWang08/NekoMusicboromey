# NekoMusic · RTX 4060 单曲离线复验

目标环境为 i5-13600KF、64 GB DDR4、RTX 4060 8 GB。仅本地运行，不接管网站，不写入歌词库。仓库中未附实验录音、歌词、模型权重或依赖安装包。需要 Linux 或已启用 NVIDIA CUDA 的 WSL2。请用独享的本地盘目录，在没有其他推理任务时跑。

1. 检出本次 PR 的分支，从仓库根执行 `cd docs/lyrics_alt_upgrade/round11`。先按 [CUDA 环境准备](CUDA.md#准备) 准备 Python 环境、FFmpeg、驱动与[固定的 Qwen3-ASR 1.7B HF 权重](https://huggingface.co/Qwen/Qwen3-ASR-1.7B-hf/tree/bcd2b5b7f32b480ab5790554cfa8347f246a14f3)。普通 MLX 权重不能用于 CUDA。依赖和权重均须事先准备好。
2. 先关额外复核，跑一首授权的独立录音。修改 `D`、`A`、`M` 指向本地目录。下例的 `$D/nf4-off-01` 必须为尚未创建的路径，脚本会把队列和歌词留在该私有目录。

```bash
umask 077
D="$HOME/lyrics-alt-private"
A="$D/input.wav"
M="$D/Qwen3-ASR-1.7B-hf"
source "$D/venv/bin/activate"
export CUDA_VISIBLE_DEVICES=0 HF_HUB_OFFLINE=1 TORCH_HOME="$D/torch"
python -B probe4060.py "$A" --model-dir "$M" --root "$D/nf4-off-01" \
  --precision nf4 --mode off > "$D/nf4-off-01.json"
cat "$D/nf4-off-01.json"
```

3. 若有按实唱核准的 UTF-8 纯文本参考，可在命令末尾、重定向之前加 `--ref "$D/reference.txt" --lang zh`。英文用 `en`，中英混唱用 `mix`。只比较相同音频、相同参考的结果。中文比较规范化字符，英文比较单词，混唱按汉字和非汉字词混合计分。输入带时码或演唱人标记会干扰评分。无参考时不报准确率。
4. 看 `state`、`attempt`、`profile.main_calls`、`worker_s`、`cold_rtf`、`peak_rss_mib`、`card.peak_mib` 和 `score`。每次仅一个工作进程，脚本再次提交同一请求，核实不会发起第二次转写。`cached` 只在完整结果命中时为真。`needs_review` 和 `no_text` 仍需人工检查。受控失败返回非零，停止调度，保留私有目录检查。请勿把该目录发给别人。
5. `nvidia-smi` 每 200 毫秒采样显卡 0，覆盖提交、工作进程、重复提交及队列检查。`card` 为整卡读数，包括桌面和其他进程。`mean_board_w` 为有读数样本的平均功率，不能代表整机能耗。`measured=false`、`early_exit=true` 或空字段均意味着证据不足。`cold_rtf` 只计第一次提交和工作进程的总墙钟除以音频时长。显存分配器预算 6.5 GiB，另看整卡剩余空间。进程树 RSS 默认限额 12 GiB。出现 OOM 时先停止，勿自动重跑。
6. 资源充足时才用同一份音频、不同的新目录、`--precision bf16` 做同卡对照。默认不启动人声分离。确需测试 `--mode auto` 时按 `VOCALS.md` 备好本地权重，再用新目录。抽查结果只供复听，不自动写回。`QUEUE.md` 记录了批量排队、取消及故障处理。撤回时停止调用实验入口，原应用无需回滚。

该路径目前仅在 Apple Silicon 上验证过完整录音和队列流程。CUDA 的 4 位量化及 16 位对照均待目标机实测。见[项目许可](../../../LICENSE.txt)和[已知限制](README.md)。
