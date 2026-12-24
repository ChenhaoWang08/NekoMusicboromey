# RTX 4060 8 GB 离线复验

仅实验入口。目标机用 Linux 或可访问 CUDA 的 WSL2，现有分阶段计时器要求 POSIX 信号。没有在 4060 上实测。下列命令从本目录执行，路径均指向仓库外、当前用户独享的本地文件。单卡、单进程推理、批量 1，CPU 线程目标为 4。

## 准备

- 准备 Python 3.12、FFmpeg、NVIDIA 驱动和匹配的 CUDA 版 PyTorch 及 torchaudio。下例使用事先备齐的本地 wheel 目录和独立环境，其中只放选定的 CUDA 构建与依赖。使用 [Transformers 原生 Qwen3 ASR 接口](https://huggingface.co/docs/transformers/model_doc/qwen3_asr)。无需 qwen-asr 包。
- 模型目录限 [Qwen/Qwen3-ASR-1.7B-hf 固定快照](https://huggingface.co/Qwen/Qwen3-ASR-1.7B-hf/tree/bcd2b5b7f32b480ab5790554cfa8347f246a14f3)。保留原始字节。程序逐个核验配置、模板、分词器与单文件权重共 7 项长度和 SHA-256。允许额外的 README.md、.gitattributes 和 .cache。其他修订、原版无 -hf 后缀的双分片权重、MLX 和 Git LFS 指针都将被拒绝。每次计算身份会顺序读取约 4.08 GB，载入前再次核对，计入端到端成本。
- 先测 `--mode off`。启用 `auto` 前另备 [HTDemucs 权重和环境](VOCALS.md)。[NF4](https://huggingface.co/docs/transformers/quantization/bitsandbytes) 在加载时把 28 层语言模型的 196 个线性层转为 4 位，双重量化，BF16 计算。音频编码、投影、词嵌入与输出保持 BF16。BF16 和 FP16 是两组独立的 16 位对照，均不作自动降级或 CPU 卸载。

```bash
umask 077
D="$HOME/lyrics-alt-private"
M="$D/Qwen3-ASR-1.7B-hf"
A="$D/input.wav"
python3.12 -m venv "$D/venv"
source "$D/venv/bin/activate"
export HF_HUB_OFFLINE=1 HF_HUB_DISABLE_TELEMETRY=1 CUDA_VISIBLE_DEVICES=0 TORCH_HOME="$D/torch"
python -m pip install --no-index --find-links "$D/wheels" torch torchaudio transformers==5.17.0 accelerate bitsandbytes numpy scipy regex rapidfuzz psutil safetensors demucs==4.0.1
python -m pip check
python -m pip freeze > "$D/environment.txt"
nvidia-smi
python -B -c 'import torch; print(torch.__version__, torch.version.cuda, torch.cuda.get_device_name(0))'
python -B -m unittest -v test_cuda11
python -B alt11.py --identity --model-dir "$M" --backend cuda --precision nf4 --mode off
```

环境检查通过后，优先返回[单曲复验步骤](START.md)记录显存、耗时和识别结果。下列手动入队命令仅供单独验证队列时使用，两套命令会各跑一次模型。

```bash
python -B jobs11.py --root "$D/queue" submit "$A" --model-dir "$M" --backend cuda --precision nf4 --mode off --rss-mib 12288 --timeout 900
python -B jobs11.py --root "$D/queue" worker --once
python -B jobs11.py --root "$D/queue" status
```

## 验收与撤回

1. 保持音频字节与运行环境一致，分别用 `nf4`、`bf16`、`fp16` 重跑提交和 worker。先比主识别，再独立测 `auto`。分列失败、拒绝、重试与缓存命中。比较相同参考上的错字、删除、插入和实际冷启动开销，记录 `profile` 的载入、主推理、调用数、峰值及 `recheck` 额外耗时。复核不回写歌词。
2. 在另一终端执行 `nvidia-smi --query-gpu=timestamp,name,memory.used,memory.total,utilization.gpu --format=csv -lms 200`，记录空闲基线和全过程。设备采样含桌面与其他进程且可能漏峰。队列检查进程树 RSS。PyTorch 分配器上限 6.5 GiB，`cuda_peak_reserved_bytes` 含分配器缓存，`cuda_peak_allocated_bytes` 统计张量分配。驱动、上下文和外部库另占显存，分配器上限不能证明整卡峰值达标。任何 OOM 均停止当前任务，核实资源后才手工另测。
3. 原始词元同步返回，外层负责循环、2048 词元整段上限及分段回退。关闭生成器即停止后续解码。只有两个指定 EOS 表示正常结束。无语言头时沿用旧解析器的 English 默认值，不能据此认定语种。无自动清理重复内容。撤回时停止实验 worker，保留私有证据，继续使用原入口。

本机 CPU 测试用合成信号、夹具及随机小型 Qwen3ASR 网络，核对实际前向和 KV 缓存的前三步与原生贪心生成一致。另以官方处理器和合成信号实测 16,000、480,001、6,400,007 样点分别得到 100、3,000、40,000 个有效帧。未加载完整 CUDA 权重，NF4 数值、显存、驱动与依赖组合及实卡速度均待验证。
