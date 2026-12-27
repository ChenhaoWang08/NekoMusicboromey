# Harmony V4 人声 / 伴奏分离

Harmony V4 是当前唯一且默认的人声分离引擎。旧版 V1 Demucs MP3 路径、V3 入口与版本切换逻辑已移除；服务端不再根据工作脚本参数选择旧引擎，也不再读取旧的 `audio_separation.*` 系统设置。

## 运行与部署

- Python 实现位于 `backend/src/main/resources/python/harmony_v4/`，入口为 `harmony_v4.py`，共享常驻协议位于 `engine.py`，模型与融合逻辑位于 `models.py`、`fusion.py`。
- JAR 内已包含上述脚本，缺省时会提取到临时目录。生产部署也可将整个目录放到只读路径，并通过 `-Dneko.separation.worker=/opt/neko/harmony_v4/harmony_v4.py`、`-Dneko.separation.python=/opt/neko/venv/bin/python` 指定。
- 模型权重不随代码分发。Mel-Band Karaoke 权重 `mel.ckpt.verified`、`mel.yaml` 放在脚本旁的 `weights/` 目录，也可用 `-Dneko.separation.weights=/绝对路径/weights` 指向外部目录；HTDemucs 权重 `955717e8-8726e21a.th` 放在运行账户的 `torch.hub.get_dir()/checkpoints/`。预期 SHA-256 见 `models.py` 与 `engine.py`。
- 运行环境需要 Python 3、PyTorch/torchaudio（建议 CUDA 版，无 CUDA 时自动使用 CPU）、demucs 4.1.0、audio-separator 0.49.2、rotary-embedding-torch 0.6.5、NumPy、SciPy、librosa、beartype、SoundFile、PyYAML、einops 及 FFmpeg。启动时校验模型文件与两个关键依赖版本，缺失或不匹配时拒绝推理。
- 输出固定为 44.1 kHz 双声道 `pcm_f32le` WAV：完整文件为 `vocals-v4.wav`、`accompaniment-v4.wav`，播放期间分片为 `vocals-v4-NNN.wav`、`accompaniment-v4-NNN.wav`。

## 并行与内存调度

- 分离任务不再受固定工作线程数或固定队列容量限制。内存充足时，每个有效 VIP 请求立即启动独立常驻 worker 并行处理，不发送 `queued` 事件。
- 每个活跃任务按 4 GiB 工作集预留内存；调度时使用当前可用内存加回活跃 worker 的实际 RSS。只有可用内存不足以容纳下一个任务时，才把任务放入内存等待队列并发送 `queued` 事件。
- 内存队列按提交顺序分派；任务完成、内存释放或定时检查时会重新评估。内存紧张且存在闲置模型进程时会先关闭多余闲置进程，避免模型常驻占住准入预算。
- `--device auto`（默认）优先使用 CUDA；`gpu_budget.py` 通过跨进程锁按单进程 2304 MiB 预留、至少 2800 MiB 可用显存准入，默认最多两个 GPU worker。GPU 可用但槽位暂满时等待槽位，显存确实不足、CUDA 不可用或推理 OOM 时回退 CPU；GPU worker 任务结束后关闭以释放显存。
- CPU 路径默认使用 8 个 PyTorch 线程（`NEKO_HARMONY_V4_THREADS` 可覆盖）；GPU 路径保持 FP32，不使用半精度。只有显式配置 `-Dneko.separation.device=cpu` 时才保留一个 CPU 空闲模型进程用于热复用。
- 同一歌曲的并发请求复用同一个正在运行或等待中的任务；完整结果通过版本标记 `harmony-v4.ready` 复用缓存。

## 推理与缓存

- 每条音轨按 45 秒分片，两侧最多取 2 秒上下文，相邻估计在交接处淡化半秒。
- 复用 Mel 权重进行 4 秒主唱短窗口复算，按频谱变化、熵与双模型分歧排序；按已处理时长实施复算预算，每片最多 3 次。短窗口异常时保留原估计并在完成事件标记降级，降级结果不写可复用标记。
- 缓存标记绑定版本号 `harmony-v4-r2`、源文件属性与两条输出文件属性；音源在分离期间变化会中止任务。成功发布两条完整音轨后才写入标记。
- 推理优先使用 CUDA FP32，显存不足或不可用时回退 CPU 八线程 FP32，不使用半精度；所有歌曲共用同一条路径，禁止按曲名、ID、用户或试听时间点选择模型。

## 验证

```sh
# 无需模型权重的协议、融合、缓存隔离与并行调度测试
PYTHONPATH=backend/src/main/resources/python/harmony_v4 \
  python -m unittest discover -s backend/src/test/python -p 'test_vip_harmony_v4.py'

# 后端 Java 测试
cd backend && mvn test

# 跨平台分片探针（需 NumPy、SciPy、SoundFile、PyYAML）
python tools/harmony/probe_v4.py

# 真实输出校验
python tools/harmony/verify_v4.py input.wav derived-directory --reference approved-vocals.wav
```

探针预期输出 3 片、3,969,037 帧、最大重混误差 0.0，人声摘要为
`83b375d2a023d9298de0cfc6a32bc438fdc6fc171141d9192bbe4fc2df5c4deb`。真实音源需核对 44.1 kHz 双声道、帧数一致、两轨相加可还原输入、分片与完整 WAV 一致，并复听分片接缝及主唱/和声残留。基准摘要与 Mac 比对记录见历史提交中的验收资料；听评不能只依赖重混误差。
