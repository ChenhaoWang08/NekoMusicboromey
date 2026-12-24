"""Private, single-host, on-demand queue for alt11. See QUEUE.md."""
import argparse
import contextlib
import hashlib
import json
import math
import os
from pathlib import Path
import re
import signal
import subprocess
import sys
import tempfile
import time

import psutil

CLI = Path(__file__).resolve().with_name("alt11.py")
REPO = CLI.parents[3]
KEY = re.compile("[0-9a-f]{64}")
OFFLINE = dict(HF_HUB_OFFLINE="1", TRANSFORMERS_OFFLINE="1", HF_HUB_DISABLE_TELEMETRY="1",
               PYTHONUTF8="1", PYTHONDONTWRITEBYTECODE="1")
OOM = re.compile(rb"memoryerror|outofmemory|out of memory|\boom\b|cannot allocate memory", re.I)
RETRY = {"expired", "interrupted", "cancelled", "corrupt", "timeout", "oom", "failed",
         "needs_review", "no_text"}


def encode(data):
    return json.dumps(data, ensure_ascii=False, sort_keys=True, allow_nan=False,
                      separators=(",", ":")).encode()


def digest(data):
    return hashlib.sha256(data).hexdigest()


def hash_file(path):
    if not Path(path).is_file():
        raise ValueError("local file required")
    with open(path, "rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def save(path, data):
    raw = encode(data)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as f:
        tmp = Path(f.name)
        f.write(raw)
        f.flush()
        os.fsync(f.fileno())
    tmp.replace(path)
    return digest(raw)


def private(path):
    if path.is_symlink():
        raise ValueError("unsafe directory")
    path.mkdir(mode=0o700, parents=True, exist_ok=True)
    info = path.stat()
    if os.name == "posix" and (info.st_uid != os.getuid() or info.st_mode & 0o077):
        raise ValueError("unsafe permissions")
    return path


class Busy(Exception):
    pass


@contextlib.contextmanager
def lock(path, wait=True):
    # Separate scheduler and state locks let cancellation proceed during a model call.
    with path.open("a+b") as f:
        try:
            if os.name == "nt":
                import msvcrt
                f.seek(0)
                msvcrt.locking(f.fileno(), msvcrt.LK_LOCK if wait else msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(f, fcntl.LOCK_EX | (0 if wait else fcntl.LOCK_NB))
        except OSError as exc:
            raise Busy from exc
        yield f.fileno()


def key(job):
    return digest(encode([1, job["sha256"], job["identity"], job["config"]]))


def command(job, identity=False):
    cfg = job["config"]
    return [sys.executable, "-B", str(CLI), "--identity" if identity else job["audio"],
            "--model-dir", job["model_dir"], "--backend", cfg["backend"],
            "--mode", cfg["mode"], "--precision", cfg["precision"]]


def identity(job):
    result = subprocess.run(command(job, True), env={**os.environ, **OFFLINE},
                            capture_output=True, timeout=120, check=True)
    version = json.loads(result.stdout.splitlines()[-1])["identity"]
    if not isinstance(version, str) or not version.strip():
        raise ValueError("missing identity")
    return version


def classify(obj, code, job):
    if obj["identity"] != job["identity"]:
        raise ValueError("wrong version")
    pred, trace, audit, extra = obj["pred"], obj["trace"], obj["audit"], obj["recheck"]
    if (not isinstance(pred["text"], str) or not isinstance(pred["language"], str)
            or pred["words"] != [] or not isinstance(trace["pending"], list)
            or trace["status"] not in ("complete", "needs_review", "no_text")
            or audit["status"] not in ("unflagged", "watch", "needs_review")
            or extra["applied"] is not False or type(extra["calls"]) is not int
            or not 0 <= extra["calls"] <= 8 or (job["config"]["mode"] == "off" and extra["calls"])
            or (extra["stop"] is not None and not isinstance(extra["stop"], str))):
        raise ValueError("invalid result")
    cfg = job["config"]
    meta = obj["profile"]
    if (meta["backend"] != cfg["backend"] or meta["precision"] != cfg["precision"]
            or not KEY.fullmatch(obj["mono"]) or trace["sample_rate"] != 16000
            or type(trace["samples"]) is not int or trace["samples"] <= 0
            or extra["mode"] != cfg["mode"] or extra["primary"] != digest(pred["text"].encode())
            or not 0 <= extra["asr"] <= trace["samples"] * 15 // 100
            or not 0 <= extra["separation"] <= trace["samples"] * 15 // 100):
        raise ValueError("inconsistent provenance")
    if code == 3 and trace["status"] == "no_text" and not pred["text"].strip():
        return "no_text"
    if code == 2:
        return "needs_review"
    if (code == 0 and trace["status"] == "complete" and pred["text"].strip()
            and not trace["pending"] and not trace["empty"] and audit["status"] == "unflagged"
            and extra["stop"] is None and not obj.get("fault") and not obj.get("downgraded")):
        return "complete"
    raise ValueError("inconsistent result")


def read(root, token):
    if not KEY.fullmatch(token):
        raise ValueError("invalid id")
    folder = root / token
    if folder.is_symlink():
        raise ValueError("invalid directory")
    path = folder / "job.json"
    job = json.loads(path.read_bytes())
    if job["id"] != token or token != key(job):
        raise ValueError("bad job")
    state = job["state"]
    if state == "queued" and time.time() >= job["submitted"] + job["ttl"]:
        job.update(state="expired")
        save(path, job)
    if state == "complete":
        try:
            result = folder / "result.json"
            raw = result.read_bytes()
            if result.is_symlink() or digest(raw) != job["result_sha256"]:
                raise ValueError("bad digest")
            data = json.loads(raw)
            encode(data)  # nonfinite values cannot be cached
            classify(data, 0, job)
        except (OSError, ValueError, TypeError, KeyError, AttributeError):
            job.update(state="corrupt")
            save(path, job)
    return job


def all_jobs(root):
    jobs = [read(root, p.name) for p in root.iterdir()
            if KEY.fullmatch(p.name) and (p / "job.json").is_file()]
    return sorted(jobs, key=lambda j: j["submitted"])


def public(job, cached=False):
    visible = ("id", "state", "attempt", "error", "queue_s", "elapsed_s", "peak_rss_mib", "exit")
    return {"cached": cached, **{k: job[k] for k in visible if k in job}}


def submit(root, args):
    audio, model = Path(args.audio).resolve(), Path(args.model_dir).resolve()
    if not model.is_dir() or audio.is_relative_to(root) or model.is_relative_to(root):
        raise ValueError("invalid inputs")
    job = dict(audio=str(audio), model_dir=str(model), sha256=hash_file(audio),
               config=dict(backend=args.backend, mode=args.mode, precision=args.precision),
               timeout=args.timeout, rss_mib=args.rss_mib, ttl=args.ttl)
    job["identity"] = identity(job)
    token = job["id"] = key(job)
    with lock(root / ".state"):
        folder = private(root / token)
        if (folder / "job.json").exists():
            prev = read(root, token)
            # Rebind identical copies for a later manual retry, never change a running job.
            if prev["state"] in RETRY:
                prev.update(audio=job["audio"], model_dir=job["model_dir"])
                save(folder / "job.json", prev)
            return public(prev, prev["state"] == "complete")
        job.update(state="queued", submitted=time.time(), attempt=1)
        save(folder / "job.json", job)
        return public(job)


def change(root, args):
    with lock(root / ".state"):
        job = read(root, args.id)
        folder = root / args.id
        if args.action == "cancel":
            if job["state"] == "queued":
                job.update(state="cancelled")
            elif job["state"] == "running":
                job.update(state="cancelling")
                (folder / "cancel").touch(mode=0o600)
        elif job["state"] in RETRY:
            save(folder / f"attempt-{job['attempt']}.json", job)
            result = folder / "result.json"
            if result.exists():
                result.replace(folder / f"result-{job['attempt']}.json")
            (folder / "cancel").unlink(missing_ok=True)
            for field in ("exit", "peak_rss_mib", "elapsed_s", "queue_s", "error", "result_sha256"):
                job.pop(field, None)
            for field in ("ttl", "rss_mib", "timeout"):
                if getattr(args, field) is not None:
                    job[field] = getattr(args, field)
            job.update(state="queued", attempt=job["attempt"] + 1, submitted=time.time())
        else:
            raise ValueError("not retryable")
        save(folder / "job.json", job)
        return public(job)


def stop_tree(proc, seen):
    if proc.returncode is None:
        with contextlib.suppress(psutil.NoSuchProcess):
            seen.update(psutil.Process(proc.pid).children(recursive=True))
    if os.name == "posix" and proc.returncode is None:
        with contextlib.suppress(ProcessLookupError):
            os.killpg(proc.pid, signal.SIGKILL)
    if proc.poll() is None:
        proc.kill()
    for child in seen:
        with contextlib.suppress(psutil.NoSuchProcess):
            child.kill()
    proc.wait()
    psutil.wait_procs(seen, timeout=1)


def process(job, folder, fd, deadline, probe=False):
    """Monitor the entire subprocess tree, keeping all raw output in private scratch."""
    if (folder / "cancel").exists():
        return "cancelled", None
    if time.monotonic() >= deadline:
        return "timeout", None
    peak = 0
    reason = None
    opts = dict(start_new_session=True, pass_fds=(fd,)) if os.name == "posix" else {}
    with tempfile.TemporaryFile(dir=folder) as out, tempfile.TemporaryFile(dir=folder) as err:
        proc = subprocess.Popen(command(job, probe), stdin=subprocess.DEVNULL, stdout=out, stderr=err,
                                env={**os.environ, **OFFLINE}, **opts)
        children = set()
        try:
            # Windows byte-range locks are not inherited by the child.
            if os.name == "nt":
                with contextlib.suppress(psutil.NoSuchProcess):
                    save(folder / "owner.json", [proc.pid, psutil.Process(proc.pid).create_time()])
            while proc.poll() is None:
                if (folder / "cancel").exists():
                    reason = "cancelled"
                elif time.monotonic() >= deadline:
                    reason = "timeout"
                with contextlib.suppress(psutil.NoSuchProcess):
                    parent = psutil.Process(proc.pid)
                    children.update(parent.children(recursive=True))
                    current = parent.memory_info().rss
                    for child in children:
                        with contextlib.suppress(psutil.NoSuchProcess):
                            if child.is_running():
                                current += child.memory_info().rss
                    peak = max(peak, current)
                    if current > job["rss_mib"] * 2**20:
                        reason = "oom"
                if reason:
                    break
                time.sleep(.05)
            if not reason and time.monotonic() >= deadline:
                reason = "timeout"
        finally:
            if proc.poll() is None or children:
                stop_tree(proc, children)
            if os.name == "nt":
                (folder / "owner.json").unlink(missing_ok=True)
            job.update(peak_rss_mib=max(job.get("peak_rss_mib", 0), round(peak / 2**20, 2)),
                       exit=proc.returncode)
        if reason:
            return reason, None
        out.seek(0)
        err.seek(0)
        output = out.read()
        if proc.returncode not in (0, 2, 3):
            try:
                fault = json.loads(output.splitlines()[-1])
                oom = fault["oom"] is True
                if not oom and fault.get("fault") in ("TimeoutError", "TimeoutExpired"):
                    return "timeout", None
            except (ValueError, IndexError, KeyError, TypeError):
                oom = bool(OOM.search(err.read()) or OOM.search(output))
            job.update(error="backend")
            return ("oom" if oom else "failed"), None
        data = json.loads(output.splitlines()[-1])
        if probe:
            if proc.returncode or data["identity"] != job["identity"]:
                job.update(error="input_or_model_changed")
                return "failed", None
            return None, None
        encode(data)
        state = classify(data, proc.returncode, job)
        if data["recheck"]["stop"] is not None:
            why = data["recheck"]["stop"]
            job.update(error="recheck_" + (why if why in ("memory", "timeout", "cancelled")
                                           else "backend_error"))
        return state, data


def run_one(root, job, fd):
    folder = root / job["id"]
    start = time.monotonic()
    data = None
    try:
        deadline = start + job["timeout"]
        if hash_file(job["audio"]) != job["sha256"]:
            job.update(error="input_or_model_changed")
            state = "failed"
        else:
            state, _ = process(job, folder, fd, min(start + 120, deadline), probe=True)
            if state is None:
                state, data = process(job, folder, fd, deadline)
            if data and hash_file(job["audio"]) != job["sha256"]:
                job.update(error="input_changed")
                state, data = "failed", None
    except KeyboardInterrupt:
        state = "cancelled"
    except Exception as exc:
        job.update(error=type(exc).__name__)
        state = "failed"
        data = None
    with lock(root / ".state"):
        if (folder / "cancel").exists() or read(root, job["id"])["state"] == "cancelling":
            state, data = "cancelled", None
        if data is not None and state in ("complete", "needs_review", "no_text"):
            job["result_sha256"] = save(folder / "result.json", data)
        job.update(state=state, elapsed_s=round(time.monotonic() - start, 4))
        save(folder / "job.json", job)
        return public(job)


def worker(root, once=False):
    with lock(root / ".worker", wait=False) as fd:
        while True:
            with lock(root / ".state"):
                pending = None
                for job in all_jobs(root):
                    if job["state"] in ("running", "cancelling"):
                        owner = root / job["id"] / "owner.json"
                        if owner.is_file():
                            pid, created = json.loads(owner.read_bytes())
                            with contextlib.suppress(psutil.NoSuchProcess):
                                if psutil.Process(pid).create_time() == created:
                                    raise Busy
                            owner.unlink()
                        job.update(state="interrupted")
                        save(root / job["id"] / "job.json", job)
                        print(json.dumps(public(job)), flush=True)
                    if not pending and job["state"] == "queued":
                        pending = job
                if pending is None:
                    return
                pending.update(state="running", queue_s=round(time.time() - pending["submitted"], 4))
                save(root / pending["id"] / "job.json", pending)
            info = run_one(root, pending, fd)
            print(json.dumps(info), flush=True)
            if once or info.get("error") or info["state"] in ("oom", "timeout", "cancelled", "failed"):
                return


def positive(value):
    n = float(value)
    if n <= 0 or not math.isfinite(n):
        raise argparse.ArgumentTypeError("positive finite number required")
    return n


def main():
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", required=True, type=Path)
    sub = parser.add_subparsers(dest="action", required=True)
    add = sub.add_parser("submit")
    add.add_argument("audio")
    add.add_argument("--model-dir", required=True)
    add.add_argument("--backend", required=True, choices=("mlx", "cuda"))
    add.add_argument("--mode", default="off", choices=("off", "auto"))
    add.add_argument("--precision", required=True, choices=("mlx4", "nf4", "bf16", "fp16"))
    sub.add_parser("worker").add_argument("--once", action="store_true")
    sub.add_parser("status").add_argument("id", nargs="?")
    sub.add_parser("cancel").add_argument("id")
    retry = sub.add_parser("retry")
    retry.add_argument("id")
    for cmd in [add, retry]:
        for field, default in [("ttl", 86400), ("timeout", 900), ("rss-mib", 12288)]:
            cmd.add_argument("--" + field, type=positive, default=default if cmd is add else None)
    args = parser.parse_args()
    try:
        root = args.root.resolve()
        if root.is_relative_to(REPO) or args.root.is_symlink():
            raise ValueError("private queue outside repo required")
        private(root)
        if args.action == "worker":
            worker(root, args.once)
            return 0
        if args.action == "submit":
            response = submit(root, args)
        elif args.action == "status":
            with lock(root / ".state"):
                response = public(read(root, args.id)) if args.id else list(map(public, all_jobs(root)))
        else:
            response = change(root, args)
        print(json.dumps(response))
        return 0
    except Busy:
        print(json.dumps({"state": "busy"}))
        return 5
    except Exception as exc:
        print(json.dumps({"state": "error", "error": type(exc).__name__}))
        return 4


if __name__ == "__main__":
    sys.exit(main())
