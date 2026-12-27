"""协调 Harmony V4 常驻进程的 CUDA 显存准入，显存不足时回退 CPU。"""

import atexit
import os
import subprocess
import time
from pathlib import Path

try:
    import fcntl
except ImportError:  # Windows 等无 fcntl 环境直接使用 CPU。
    fcntl = None


GPU_RESERVED_MIB = max(1024, int(os.environ.get('NEKO_HARMONY_V4_GPU_RESERVE_MIB', '2304')))
GPU_ADMIT_MIB = max(1024, int(os.environ.get('NEKO_HARMONY_V4_GPU_ADMIT_MIB', '2800')))
GPU_MAX_WORKERS = max(1, int(os.environ.get('NEKO_HARMONY_V4_GPU_WORKERS', '2')))
GPU_WAIT_SECONDS = max(0.0, float(os.environ.get('NEKO_HARMONY_V4_GPU_WAIT_SECONDS', '600')))
GPU_DIR = Path(os.environ.get('NEKO_HARMONY_V4_GPU_DIR', '/tmp/.neko/harmony-v4-gpu'))
_reservation = None


def _free_vram_mib():
    try:
        result = subprocess.run(
            ['nvidia-smi', '--id=0', '--query-gpu=memory.free',
             '--format=csv,noheader,nounits'],
            capture_output=True,
            text=True,
            timeout=3,
            check=True,
        )
        line = result.stdout.strip().splitlines()[0]
        return int(float(line.strip()))
    except (OSError, subprocess.SubprocessError, ValueError, IndexError):
        return None


def _pid_alive(pid):
    if pid <= 0:
        return False
    try:
        os.kill(pid, 0)
        return True
    except ProcessLookupError:
        return False
    except PermissionError:
        return True


def _prune_reservations_locked():
    active = []
    for path in GPU_DIR.glob('*.resv'):
        try:
            pid = int(path.stem)
        except ValueError:
            path.unlink(missing_ok=True)
            continue
        if not _pid_alive(pid):
            path.unlink(missing_ok=True)
            continue
        active.append(path)
    return active


def _release_reservation():
    global _reservation
    path = _reservation
    _reservation = None
    if path is not None:
        try:
            path.unlink(missing_ok=True)
        except OSError:
            pass


def release():
    """显存回退到 CPU 或进程退出时释放本进程的 GPU 预留。"""
    _release_reservation()


def select_device(requested='auto'):
    """在 CUDA 显存预算允许时返回 cuda，否则回退 cpu。"""
    if requested not in ('auto', 'cpu', 'cuda'):
        raise ValueError('invalid separation device')
    if requested == 'cpu':
        return 'cpu'

    import torch

    if torch.version.cuda is None:
        if requested == 'cuda':
            raise RuntimeError('当前 PyTorch 未编译 CUDA 支持')
        return 'cpu'
    if fcntl is None:
        if requested == 'cuda':
            raise RuntimeError('当前平台无法协调 CUDA 进程')
        return 'cpu'

    global _reservation
    deadline = time.monotonic() + GPU_WAIT_SECONDS
    while True:
        free_mib = _free_vram_mib()
        if free_mib is None:
            if requested == 'cuda':
                raise RuntimeError('无法读取 CUDA 可用显存')
            return 'cpu'

        GPU_DIR.mkdir(parents=True, exist_ok=True)
        with open(GPU_DIR / 'global.lock', 'a+', encoding='ascii') as lock:
            fcntl.flock(lock.fileno(), fcntl.LOCK_EX)
            active = _prune_reservations_locked()
            can_admit = (
                len(active) < GPU_MAX_WORKERS
                and free_mib - len(active) * GPU_RESERVED_MIB >= GPU_ADMIT_MIB
            )
            gpu_healthy = free_mib + len(active) * GPU_RESERVED_MIB >= GPU_ADMIT_MIB
            if can_admit:
                if not torch.cuda.is_available():
                    if requested == 'cuda':
                        raise RuntimeError('CUDA 驱动不可用')
                    return 'cpu'
                reservation = GPU_DIR / f'{os.getpid()}.resv'
                reservation.write_text(str(GPU_RESERVED_MIB), encoding='ascii')
                _reservation = reservation
                atexit.register(_release_reservation)
                return 'cuda'
            # GPU 本身仍然健康、只是槽位被其他 Harmony 任务占用时等待；
            # 显存确实紧张（例如同机其他服务占满）则立即回退 CPU。
            if not gpu_healthy:
                if requested == 'cuda':
                    raise RuntimeError(
                        f'CUDA 显存不足: free={free_mib}MiB active={len(active)}'
                    )
                return 'cpu'
            if time.monotonic() >= deadline:
                if requested == 'cuda':
                    raise RuntimeError(
                        f'等待 CUDA 槽位超时: free={free_mib}MiB active={len(active)}'
                    )
                return 'cpu'
        time.sleep(0.5)
