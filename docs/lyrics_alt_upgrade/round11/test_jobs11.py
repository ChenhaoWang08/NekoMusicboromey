"""Exercise the real CLI, locks and process tree against an isolated fake decoder."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time
import unittest

import psutil

FAKE = r"""
import hashlib, json, os, pathlib, subprocess, sys, time
P = pathlib.Path
root = P(sys.argv[sys.argv.index('--model-dir')+1])
assert os.environ['HF_HUB_OFFLINE']=='1'
identity=(root/'version').read_text()
if '--identity' in sys.argv:
    print(json.dumps(dict(identity=identity)))
    sys.exit(0)
with (root/'calls').open('a') as f:
    f.write('1')
mode=P(sys.argv[1]).read_text()
if mode=='error':
    print(json.dumps(dict(fault='ValueError',oom=False)))
    sys.exit(4)
if mode in ('TimeoutError','TimeoutExpired'):
    print(json.dumps(dict(fault=mode,oom=False)))
    sys.exit(4)
if mode=='gpu':
    print(json.dumps(dict(fault='OutOfMemoryError',oom=True)))
    sys.exit(4)
if mode in ('sleep','large'):
    child=subprocess.Popen([sys.executable,'-c',
        'import time; a=bytearray(%d); time.sleep(20)' % (64*2**20 if mode=='large' else 1)])
    (root/'child').write_text(str(child.pid))
    time.sleep(20)
if mode=='cut':
    print('{')
    sys.exit(0)
if mode=='wrong':
    identity='wrong'
data=dict(pred=dict(text='' if mode=='empty' else 'private test', language='zh', words=[]),
    audit=dict(status='watch' if mode in ('review','forged') else 'unflagged'),
    trace=dict(status='no_text' if mode=='empty' else 'complete', pending=[],empty=[],samples=16000,sample_rate=16000),
    recheck=dict(applied=False, calls=0, stop='memory' if mode=='stopped' else None,
        mode=sys.argv[sys.argv.index('--mode')+1],asr=0,separation=0),
    identity=identity,mono='0'*64,profile=dict(backend='mlx',precision='mlx4'))
data['recheck']['primary']=hashlib.sha256(data['pred']['text'].encode()).hexdigest()
print('log')
print(json.dumps(data))
sys.exit({'review':2, 'stopped':2, 'empty':3}.get(mode,0))
"""


class Queue(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.base = Path(tmp.name)
        src = self.base / "repo/docs/alt/round11"
        src.mkdir(parents=True)
        self.script = src / "jobs11.py"
        shutil.copyfile(Path(__file__).with_name("jobs11.py"), self.script)
        (src / "alt11.py").write_text(FAKE)
        self.root = self.base / "private"
        self.cmd = [sys.executable, "-B", str(self.script), "--root", str(self.root)]
        self.model = self.base / "model"
        self.model.mkdir()
        self.version = self.model / "version"
        self.version.write_text("v1")
        self.audio = self.base / "source"
        self.audio.write_text("ok")
        self.args = ["--backend", "mlx", "--precision", "mlx4", "--model-dir", str(self.model)]

    def cli(self, *args, code=0):
        p = subprocess.run([*self.cmd, *args], capture_output=True, text=True, timeout=10)
        self.assertEqual(p.returncode, code, p.stdout + p.stderr)
        self.assertNotIn("private test", p.stdout)
        self.assertNotIn(str(self.base), p.stdout)
        return json.loads(p.stdout) if p.stdout else None

    def add(self, *opts):
        return self.cli("submit", str(self.audio), *self.args, *opts)["id"]

    def calls(self):
        path = self.model / "calls"
        return len(path.read_text()) if path.exists() else 0

    def test_content_cache_and_model_identity(self):
        token = self.add()
        copy = self.base / "copy"
        shutil.copyfile(self.audio, copy)
        self.assertEqual(self.cli("submit", str(copy), *self.args)["id"], token)
        self.assertEqual(self.cli("worker")["state"], "complete")
        self.assertTrue(self.cli("submit", str(copy), *self.args)["cached"])
        self.assertIsNone(self.cli("worker"))
        self.assertEqual(self.calls(), 1)
        self.assertNotEqual(token, self.add("--mode", "auto"))
        self.version.write_text("v2")
        self.assertNotEqual(token, self.add())
        self.audio.write_text("ok2")
        self.assertNotEqual(token, self.add())
        if os.name == "posix":
            for path in (self.root, self.root/token, self.root/token/"result.json"):
                self.assertFalse(path.stat().st_mode & 0o077)

    def test_result_corrupt_requires_manual_retry(self):
        token = self.add()
        self.cli("worker")
        path = self.root / token / "result.json"
        path.write_bytes(path.read_bytes().replace(b"private", b"another"))
        self.assertEqual(self.cli("submit", str(self.audio), *self.args)["state"], "corrupt")
        self.assertIsNone(self.cli("worker"))
        self.assertEqual(self.cli("retry", token)["attempt"], 2)
        self.assertEqual(self.cli("worker")["state"], "complete")
        self.assertEqual(self.calls(), 2)
        self.cli("retry", token, code=4)

    def test_schema_even_with_matching_digest(self):
        token = self.add()
        self.cli("worker")
        result = self.root/token/"result.json"
        path = self.root/token/"job.json"
        output = json.loads(result.read_bytes())
        output["pred"]["words"] = [{"time": 1}]
        result.write_text(json.dumps(output))
        job = json.loads(path.read_bytes())
        job["result_sha256"] = hashlib.sha256(result.read_bytes()).hexdigest()
        path.write_text(json.dumps(job))
        self.assertEqual(self.cli("status", token)["state"], "corrupt")

    def test_noncacheable(self):
        for mode, want in (("error", "failed"), ("gpu", "oom"), ("cut", "failed"),
                           ("wrong", "failed"), ("forged", "failed"),
                           ("TimeoutError", "timeout"), ("TimeoutExpired", "timeout"),
                           ("review", "needs_review"), ("stopped", "needs_review"), ("empty", "no_text")):
            with self.subTest(mode=mode):
                self.audio.write_text(mode)
                token = self.add()
                self.assertEqual(self.cli("worker")["state"], want)
                self.assertFalse(self.cli("submit", str(self.audio), *self.args)["cached"])
                self.assertIsNone(self.cli("worker"))
                self.assertEqual((self.root/token/"result.json").exists(),
                                 mode in ("review", "stopped", "empty"))

    def test_ttl_and_queued_cancel(self):
        token = self.add("--ttl", ".001")
        self.assertEqual(self.cli("status", token)["state"], "expired")
        self.cli("retry", token, "--ttl", "60")
        self.assertEqual(self.cli("cancel", token)["state"], "cancelled")
        self.assertIsNone(self.cli("worker"))
        self.assertEqual(self.calls(), 0)

    def test_input_and_model_changed(self):
        self.add()
        self.audio.write_text("new")
        self.assertEqual(self.cli("worker")["error"], "input_or_model_changed")
        self.add()
        self.version.write_text("v2")
        self.assertEqual(self.cli("worker")["error"], "input_or_model_changed")
        self.assertEqual(self.calls(), 0)

    def test_exclusive_and_cancel_tree(self):
        self.audio.write_text("sleep")
        token = self.add()
        with subprocess.Popen([*self.cmd, "worker"], stdout=subprocess.PIPE) as proc:
            try:
                for _ in range(100):
                    if (self.model/"child").exists():
                        break
                    time.sleep(.03)
                self.assertTrue((self.model/"child").exists())
                self.assertEqual(self.cli("worker", code=5)["state"], "busy")
                self.assertEqual(self.cli("status", token)["state"], "running")
                self.assertEqual(self.cli("cancel", token)["state"], "cancelling")
                self.assertEqual(json.loads(proc.communicate(timeout=5)[0])["state"], "cancelled")
                self.assert_tree_stopped()
            finally:
                if proc.poll() is None:
                    proc.kill()

    def assert_tree_stopped(self):
        pid = int((self.model/"child").read_text())
        if psutil.pid_exists(pid):
            self.assertEqual(psutil.Process(pid).status(), psutil.STATUS_ZOMBIE)

    def test_timeout_and_tree_rss(self):
        for mode, flag, limit, want in (("sleep", "--timeout", ".6", "timeout"),
                                         ("large", "--rss-mib", "55", "oom")):
            with self.subTest(mode=mode):
                self.audio.write_text(mode)
                token = self.add(flag, limit)
                outcome = self.cli("worker")
                self.assertEqual(outcome["state"], want)
                self.assert_tree_stopped()
                self.assertFalse((self.root/token/"result.json").exists())
                self.assertIsNone(self.cli("worker"))

    def test_interruption_requires_explicit_retry(self):
        token = self.add()
        path = self.root/token/"job.json"
        job = json.loads(path.read_bytes())
        job["state"] = "running"
        path.write_text(json.dumps(job))
        owner = path.with_name("owner.json")
        owner.write_text(json.dumps([os.getpid(), psutil.Process().create_time()]))
        self.assertEqual(self.cli("worker", code=5)["state"], "busy")
        owner.unlink()
        self.assertEqual(self.cli("worker")["state"], "interrupted")
        self.assertIsNone(self.cli("worker"))
        self.assertEqual(self.calls(), 0)
        self.cli("retry", token)
        self.assertEqual(self.cli("worker")["state"], "complete")

    def test_reject_bad_paths_and_limits(self):
        self.cli("status", "../", code=4)
        self.cli("submit", str(self.audio), *self.args, "--timeout", "nan", code=2)
        p = subprocess.run([sys.executable, str(self.script), "--root", str(self.script.parent/"q"),
                            "status"], capture_output=True, timeout=5)
        self.assertEqual(p.returncode, 4)
        self.assertFalse((self.script.parent/"q").exists())


if __name__ == "__main__":
    unittest.main()
