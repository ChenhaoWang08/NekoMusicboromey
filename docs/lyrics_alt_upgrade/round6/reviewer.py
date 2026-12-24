"""One bounded alternative per interval, after all original audio has been processed."""
import hashlib
import math
import time
import subprocess
import signal
from contextlib import contextmanager
import numpy as np
from capture import engine, auto, capture
from guard import inspect, compare, profile, SR, tokens
from triage import triage, conflicts

MAX_CALLS = 4
MAX_SECONDS = 30.
MAX_RSS = 12 * (1 << 30)
PRIORITY = ['cycle','budget','empty','no_units','sparse','repeat_check','sample']
METHODS = ('recut','stem','whisper','prompt','tempo')


@contextmanager
def deadline(seconds):
    """POSIX single-worker command. Never overwrite a caller's deadline."""
    def expire(*_):
        raise TimeoutError()
    if seconds<=0:
        raise TimeoutError()
    if signal.getitimer(signal.ITIMER_REAL)[0]:
        raise RuntimeError('worker timer in use')
    old = signal.signal(signal.SIGALRM, expire)
    try:
        signal.setitimer(signal.ITIMER_REAL, seconds)
        yield
    finally:
        signal.setitimer(signal.ITIMER_REAL, 0)
        signal.signal(signal.SIGALRM, old)


def priority(row):
    return min(PRIORITY.index(k) for k in row['signals']),row['units']/(row['end']-row['start'])


def windows(x, data, report, sample=False):
    # Full-song output has no ownership below the whole track. Local probes
    # give evidence for review only, never associate its words with timestamps.
    queue = [r for r in report['items'] if r['localized']]
    if data['trace']['route']=='full':
        if report['items'] or sample:
            bins = list(engine.windows(x))
            for group in np.array_split(np.arange(len(bins)), min(len(bins),3)):
                best = max(group,key=lambda j:profile(x[slice(*bins[j])])['pitched'])
                a,b = bins[best]
                queue.append(dict(index=0,start=a,end=b,signals=['sample'],units=0,prompt=None))
    elif sample:
        exclude = {r['index'] for r in queue}
        clean = [i for i in data['trace']['leaves'] if i not in exclude and data['records'][i]['text']]
        if clean:
            k = int(hashlib.sha256(x.tobytes()).hexdigest()[:8],16)%len(clean)
            i = clean[k]
            a = data['trace']['attempts'][i]
            queue.append(dict(index=i,start=a['start'],end=a['end'],signals=['sample'],units=0,prompt=None))
    return sorted(queue, key=priority)


def division(x):
    n = len(x)
    if n<4*SR:
        return None
    radius = min(SR, n//2-2*SR)
    return engine.quiet_cut(x,n//2-radius,n//2+radius)


class Prompted:
    def __init__(self, model, language):
        self.model, self.language = model, language
        self._tokenizer = model._tokenizer

    def stream_generate(self, *args, **kw):
        return self.model.stream_generate(*args, **dict(kw,language=self.language))

    def extract_language(self,raw):
        if raw.startswith('language ') and '<asr_text>' in raw:
            return self.model.extract_language(raw)
        return self.language,raw


class Worker:
    def __init__(self, model, method):
        if method not in METHODS:
            raise ValueError('invalid method')
        self.model, self.method = model, method
        self.backend = None

    def load(self):
        if self.method not in ('stem','whisper') or self.backend:
            return 0.
        import experiment as ex
        if not __debug__:
            raise RuntimeError('run without -O')
        start = time.perf_counter()
        ex.load('sep' if self.method=='stem' else 'whisper')
        self.backend = ex
        self.auxiliary = ex.model
        return time.perf_counter()-start

    def candidate(self,y,wave,item,budget):
        model = self.model
        info = {}
        if self.method=='tempo':
            # Pitch-preserving slowdown on this span only. No retiming of lyrics.
            raw = subprocess.check_output(
                ['ffmpeg','-nostdin','-v','error','-f','f32le','-ar','16000','-ac','1',
                 '-i','pipe:0','-af','atempo=0.8','-f','f32le','pipe:1'],
                input=y.astype('<f4').tobytes(),timeout=5)
            tmp = np.frombuffer(raw,dtype='<f4')
            if not len(y)<len(tmp)<len(y)*1.4 or not np.isfinite(tmp).all():
                return dict(state='invalid_tempo')
            info['tempo_samples'] = len(tmp)
            y = tmp
        if self.method=='prompt':
            if not item['prompt']:
                return dict(state='no_consensus')
            model = Prompted(model,item['prompt'])
        if self.method=='stem':
            begin = time.perf_counter()
            ex = self.backend
            ex.model = self.auxiliary
            a,b = item['start'],item['end']
            # Align to a common 10ms grid before resampling, then trim by sample.
            off = a//160
            mix = wave[:,off*441:math.ceil(b*441/160)].copy()
            stem = ex.sep(mix)
            info.update(ex.diagnostics(mix,stem))
            y = ex.mono(stem)[a-off*160:b-off*160]
            if len(y)!=b-a or not np.isfinite(y).all() or info['length_delta']:
                return dict(state='invalid_stem')
            info.update(separation_s=time.perf_counter()-begin,stem_activity=profile(y))
        if self.method=='whisper':
            ex = self.backend
            # Exactly one short generation, no temperature fallback or carried prompt.
            from mlx_whisper.decoding import DecodingOptions, decode
            from mlx_whisper.audio import log_mel_spectrogram, pad_or_trim
            import mlx.core as mx
            limit = min(200,budget)
            mel = log_mel_spectrogram(pad_or_trim(mx.array(y)),n_mels=self.auxiliary.dims.n_mels)
            r = decode(self.auxiliary,mel,DecodingOptions(temperature=0.,sample_len=limit,
                                                         without_timestamps=True))
            if len(r.tokens)>=limit or engine.cycle(list(r.tokens)):
                return dict(state='budget_or_cycle',tokens=len(r.tokens))
            info.update(tokens=len(r.tokens),language=r.language)
            text = r.text.strip()
        else:
            cut = division(y) if self.method=='recut' else None
            if self.method=='recut' and cut is None:
                return dict(state='too_short')
            if cut is None:
                parts = [(y,budget)]
            else:
                first = round(budget*cut/len(y))
                parts = [(y[:cut],first),(y[cut:],budget-first)]
                info['cut'] = item['start']+cut
            texts = []
            info['parts'] = []
            for z,cap in parts:
                if len(z)<SR:
                    z = np.pad(z,(0,SR-len(z)))
                part,lang,state,n,p = engine.decode(model,z,cap)
                info['parts'].append(dict(state=state,language=lang,tokens=n,period=p,cap=cap))
                if state!='ok':
                    return dict(state=state,**info)
                texts.append(part)
            info['silent_parts'] = sum(not tokens(v) for v in texts)
            text = '\n'.join(t for t in texts if t)
        if not tokens(text):
            return dict(state='empty',**info)
        return dict(state='proposal',text=text,**info)


def recheck(worker,x,wave,data,report,*,calls=MAX_CALLS,seconds=MAX_SECONDS,
            sample=False,cancelled=lambda:False,rss_limit=MAX_RSS):
    """Failure or budget exhaustion never commits partial text, or erases an alert."""
    import psutil
    if data['mono']!=hashlib.sha256(x.tobytes()).hexdigest():
        raise ValueError('stale PCM')
    proc = psutil.Process()
    if type(calls) is not int or not 0<=calls<=MAX_CALLS or not 0<=seconds<=MAX_SECONDS:
        raise ValueError('requested limits exceed local budget')
    begin = time.perf_counter()
    answers = []
    used = 0
    halt = None
    for item in windows(x,data,report,sample):
        a,b,i = item['start'],item['end'],item['index']
        result = dict(index=i,start=a,end=b,method=worker.method,signals=item['signals'],
                      state='deferred',applied=False)
        answers.append(result)
        if halt or used>=calls:
            result['state'] = halt or 'call_limit'
            continue
        if worker.method=='prompt' and not item['prompt']:
            result['state']='no_consensus'
            continue
        t0 = time.perf_counter()
        try:
            if cancelled():
                raise InterruptedError()
            if proc.memory_info().rss>rss_limit:
                raise MemoryError()
            with deadline(seconds-(t0-begin)):
                result['load_s'] = worker.load()
                used += 1
                cap = min(data['trace']['attempts'][i]['budget'],max(128,64+math.ceil(16*(b-a)/SR)))
                extra = worker.candidate(x[a:b],wave,item,cap)
                if proc.memory_info().rss>rss_limit:
                    raise MemoryError()
                if cancelled():
                    raise InterruptedError()
                if time.perf_counter()-begin>seconds:
                    raise TimeoutError()
                if extra['state']=='proposal':
                    comparison = compare(data['records'][i]['text'],extra['text'])
                    extra.update(comparison)
                    if comparison['repeat_period']:
                        extra['state']='repeat_check'
                    elif not comparison['extra'] and not comparison['missing']:
                        extra['state']='same'
                    elif not comparison['extra']:
                        extra['state']='subset'
                    elif 'sample' in item['signals']:
                        extra['state']='sample_disagreement'
                result.update(extra)
        except (Exception,KeyboardInterrupt) as exc:
            halt = ('timeout' if isinstance(exc,TimeoutError) else
                    'cancelled' if isinstance(exc,(InterruptedError,KeyboardInterrupt)) else
                    'memory' if isinstance(exc,MemoryError) else 'backend_error')
            result.update(state=halt,error=type(exc).__name__)
        finally:
            result['elapsed_s'] = time.perf_counter()-t0
    return dict(attempted=used,stop=halt,elapsed_s=time.perf_counter()-begin,items=answers)


def transcribe(model,x,wave=None,*,mode='off',method='recut',**options):
    if mode=='off':
        with deadline(420):
            pred,trace = auto.transcribe(model,x)
        return dict(pred=pred,trace=trace)
    if mode not in ('audit','review'):
        raise ValueError('invalid mode')
    x = np.asarray(x,dtype=np.float32)
    with deadline(420):
        data = capture(model,x)
    out = dict(pred=data['pred'],trace=data['trace'],pcm=data['mono'])
    try:
        screen = inspect(x,data)
        out['audit'] = dict(**triage(data,screen),version=screen['version'],
                            decode_status=screen['decode_status'])
        if mode=='review':
            out['recheck'] = recheck(Worker(model,method),x,wave,data,screen,**options)
            out['audit']['probe_warnings'] = conflicts(out['recheck']['items'])
            if out['audit']['probe_warnings'] and out['audit']['status']=='unflagged':
                out['audit']['status'] = 'watch'
    except (Exception,KeyboardInterrupt) as exc:
        out['fault'] = type(exc).__name__
    return out
