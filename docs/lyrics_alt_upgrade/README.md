# 歌曲音频转写实验

这里包含一个独立的 Qwen3-ASR 1.7B 离线命令行工具和测试报告。用于比较一张 RTX 4060 8 GB 上的识别效果与开销。网站、播放器、检索和现有歌词接口不会调用它。

- [从单曲开始在 4060 复验](round11/START.md) · [准备 CUDA 与本地权重](round11/CUDA.md)
- [阅读实测报告及失败案例](round11/README.md) · [查看逐条数据](round11/results/tracks.csv)
- [管理任务、缓存和取消](round11/QUEUE.md) · [检查可选的短窗分离](round11/VOCALS.md)

## 本地检查

从仓库根目录执行。公开数字复算仅需 Python 3.12 标准库。单元测试另需 CUDA 说明列出的 Python 依赖和 FFmpeg，可使用 CPU 版 PyTorch。测试使用夹具和随机小网络，不下载模型或访问曲库。

```bash
cd docs/lyrics_alt_upgrade/round11
python -B verify_results.py
python -B -m unittest discover -v -p 'test_*11.py'
```

支持的入口均在 `round11`。`bench`、`round3`、`round6`、`round7` 和 `round8` 提供本轮复用的计分器、解码逻辑、音频检查和模型版本信息。保留这些目录的相对位置。旧轮次独立运行所需的历史环境没有一并发布。

单曲和队列默认关闭额外复核。启用 `--mode auto` 后，额外候选也只供人工复听。主结果没有逐字时间，不应按索引套用历史时间轴。原始命令行输出、参考歌词、音频和私有队列须留在仓库外。停止实验进程即可退出，无需修改应用配置或数据库。
