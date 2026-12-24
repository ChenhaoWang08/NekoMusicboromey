"""Read-only termination and coverage probes. No recognition, reference or song metadata."""
from collections import Counter, defaultdict
from hashlib import sha256
import heapq
from pathlib import Path
from statistics import median
import sys
import unicodedata

import numpy as np
from rapidfuzz.distance import LCSseq, Levenshtein
import regex

D = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(D / 'round6'))
from guard import SR, engine, profile, repeat_risk, tokens, MIN_ACTIVITY, SPARSE

VERSION = 'alt8-risk-1'
MAX_WINDOWS = 4
MIN_ANCHOR = 3
MAX_CELLS = 2_000_000
MAX_WAYS = 1_000_000


def _termination(attempt, event, rec):
    """Keep a backend EOS separate from a consumer stop and missing telemetry."""
    reason = attempt['reason']
    if reason in ('cycle', 'budget', 'silence'):
        return reason
    if not event or event.get('eos') is None:
        return 'unknown'
    if not rec['text'].strip():
        return 'eos_header' if rec.get('header') else 'eos_empty'
    return 'eos_text' if tokens(rec['text']) else 'eos_no_units'


def _inspect_leaves(x, data):
    trace = data['trace']
    leaves = trace['leaves']
    events = {e['index']: e for e in data.get('events', []) if 'index' in e}
    reviews, rates = [], {}
    start = 0
    for i in leaves:
        attempt = trace['attempts'][i]
        rec = data['records'][i]
        a, b = attempt['start'], attempt['end']
        if not start == a < b <= len(x):
            raise ValueError('noncontiguous leaves')
        start = b
        e = events.get(i, {})
        if e and (e.get('start', a) != a or e.get('end', b) != b):
            raise ValueError('misplaced EOS event')
        seconds = (b-a)/SR
        seq = tokens(rec['text'])
        rate = len(seq)/seconds
        p = profile(x[a:b])
        stop = _termination(attempt, e, rec)
        reasons = []
        if stop in ('cycle','budget'):
            reasons.append(stop)
        elif stop != 'silence':
            if not seq:
                reasons.append('empty' if not rec['text'].strip() else 'no_units')
                if stop in ('eos_header','eos_empty','eos_no_units'):
                    reasons.append(stop)
            else:
                if seconds >= 4:
                    rates[i] = rate
                    if p['active'] >= 0.6 and p['pitched'] >= MIN_ACTIVITY and rate < SPARSE:
                        reasons.append('sparse')
                        if stop == 'eos_text':
                            reasons.append('eos_sparse')
                if repeat_risk(seq):
                    reasons.append('repeat_check')
                if len(seq) == 1 and seconds >= 4:
                    reasons.append('one_unit')
        if reasons:
            reviews.append(dict(index=i, start=a, end=b, signals=reasons, units=len(seq),
                                features=p, stop=stop, eos_step=e.get('eos_step'),
                                tokens=attempt.get('tokens'), budget=attempt.get('budget'),
                                rate=rate, localized=trace['route'] != 'full'))
    if start != len(x):
        raise ValueError('unowned tail')
    for row in reviews:
        peers = [r for i, r in rates.items() if i != row['index']]
        base = median(peers) if len(peers) >= 3 else None
        row['peer_median'] = base
        hard = {'cycle','budget','empty','no_units'}.intersection(row['signals'])
        drop = 'sparse' in row['signals'] and base is not None and row['rate'] < base / 2
        if row['localized'] and hard:
            row['category'] = 'decoder_gap'
        elif row['localized'] and drop:
            row['category'] = 'local_drop'
        else:
            row['category'] = 'watch'
    return reviews


def _probes(x, index):
    """Distribute real quiet-cut windows, irrespective of the whole-pass score."""
    bins = []
    for a,b in engine.windows(x):
        if not np.any(x[a:b]):
            continue
        p = profile(x[a:b])
        part = min(2, (3 * (a+b)) // (2 * len(x)))
        bins.append(dict(index=index, start=a, end=b, kind=('early','middle','tail')[part],
                         signals=['sample'], features=p))

    # Prefer periodic activity over a silent outro, retaining two opportunities
    # in the middle when possible. Neither statistic is a voice classifier.
    def rank(item):
        f = item['features']
        return (-f['seconds'], -f['active'], item['start'])

    bins.sort(key=rank)
    queue = []
    for section in ('middle','tail','middle','early'):
        group = [w for w in bins if w['kind'] == section]
        if section == 'tail':
            active = [w for w in group if w['features']['active'] >= 0.6
                      and w['features']['pitched'] >= MIN_ACTIVITY]
            winner = max(active, key=lambda w:w['end'], default=None)
            if winner is None:
                winner = next(iter(group),None)
        else:
            winner = next(iter(group),None)
        if winner is not None:
            queue.append(winner)
            bins.remove(winner)
    return queue + bins


def plan(x, data):
    """Return a *schedule*, not measured coverage or a set of confirmed omissions."""
    x = np.asarray(x, dtype=np.float32)
    t = data['trace']
    if (x.ndim != 1 or not len(x) or not np.isfinite(x).all() or
            t['sample_rate'] != SR or len(x) != t['samples']):
        raise ValueError('wrong PCM')
    if data.get('mono') is not None and sha256(x.tobytes()).hexdigest() != data['mono']:
        raise ValueError('stale PCM')
    items = _inspect_leaves(x, data)
    if t['route'] == 'full':
        if len(t['leaves']) != 1:
            raise ValueError('whole pass must have one owner')
        queue = _probes(x,t['leaves'][0])
    else:
        order = {'cycle':0,'budget':0,'empty':1,'no_units':1,'sparse':3,'repeat_check':4,'one_unit':4}
        def priority(item):
            level = 2 if item['category'] == 'local_drop' else min(order.get(s,5) for s in item['signals'])
            return level, item['rate'], item['start']
        queue = [dict(index=r['index'],start=r['start'],end=r['end'],kind='local',
                      signals=list(r['signals'])) for r in sorted(items,key=priority)]
    windows = [dict(w,priority=j+1) for j,w in enumerate(queue[:MAX_WINDOWS])]
    rest = []
    pos = 0
    for w in sorted(windows,key=lambda r:r['start']):
        if w['start'] > pos:
            rest.append([pos,w['start']])
        pos = w['end']
    if pos < len(x):
        rest.append([pos,len(x)])
    status = ('needs_review' if any(i['category']!='watch' for i in items)
              else 'watch' if items else 'unflagged')
    return dict(status=status,version=VERSION,items=items,windows=windows,
                planned_samples=sum(w['end']-w['start'] for w in windows),
                unplanned=rest,unscheduled_count=max(0,len(queue)-MAX_WINDOWS))


_WORD = regex.compile(r"\p{Han}|[\p{L}\p{N}--\p{Han}]+(?:'[\p{L}\p{N}--\p{Han}]+)*",regex.V1)


def _units(text):
    """Match the benchmark tokenizer. Keep original Unicode code point spans."""
    parts, spans = [], []
    for cluster in regex.finditer(r'\X',text):
        v = unicodedata.normalize('NFKC',cluster.group()).casefold().replace('’',"'")
        parts.append(v)
        spans.extend([cluster.span()]*len(v))
    matches = list(_WORD.finditer(''.join(parts)))
    seq = [m.group() for m in matches]
    bounds = [(spans[m.start()][0],spans[m.end()-1][1]) for m in matches]
    # Never invent positions when normalization joins or splits clusters.
    canonical = tokens(text)
    if seq != canonical or any(x[1] > y[0] for x,y in zip(bounds,bounds[1:])):
        return canonical,None
    return seq,bounds


def _hits(seq, part):
    return [j for j in range(len(seq)-len(part)+1) if seq[j:j+len(part)] == part]


def _locate(src, probe):
    """Global probe vs free-ended source. Count all optimal Levenshtein scripts.

    Initial source skips and final source skips have zero cost. Each distinct
    matched substring and each optimal internal edit path contribute separately.
    A resource guard or any tie blocks automatic position attribution.
    """
    if not src or not probe or (len(src)+1)*(len(probe)+1) > MAX_CELLS:
        return dict(starts=None,ends=None,ways=None,ways_capped=False), None
    exact = _hits(src,probe)
    if exact:
        info = dict(starts=len(exact),ends=len(exact),ways=len(exact),ways_capped=False,distance=0)
        return info, (exact[0],exact[0]+len(probe)) if len(exact)==1 else None
    codes = {k:i for i,k in enumerate(sorted(set(src+probe)))}
    source = np.asarray([codes[v] for v in src],dtype=np.int32)
    cols = np.arange(len(src)+1,dtype=np.int32)
    cost = np.empty((len(probe)+1,len(src)+1),dtype=np.int32)
    cost[0] = 0
    for i,v in enumerate(probe,1):
        row = cost[i]
        row[0] = i
        row[1:] = np.minimum(cost[i-1,1:]+1,cost[i-1,:-1]+(source!=codes[v]))
        row[:] = np.minimum.accumulate(row-cols)+cols
    best = int(cost[-1].min())
    ends = np.flatnonzero(cost[-1]==best).tolist()
    paths = Counter({j:1 for j in ends})
    for i in range(len(probe),0,-1):
        prev = Counter()
        heap = [-j for j in paths]
        heapq.heapify(heap)
        while heap:
            j = -heapq.heappop(heap)
            n = min(paths[j],MAX_WAYS+1)
            d = int(cost[i,j])
            if i and int(cost[i-1,j])+1==d:
                prev[j] += n
            if j and int(cost[i-1,j-1])+(src[j-1]!=probe[i-1])==d:
                prev[j-1] += n
            if j and int(cost[i,j-1])+1==d:
                if j-1 not in paths:
                    heapq.heappush(heap,1-j)
                paths[j-1] += n
        paths = prev
    ways = sum(paths.values())
    info = dict(starts=len(paths),ends=len(ends),ways=min(ways,MAX_WAYS),
                ways_capped=ways>MAX_WAYS,distance=best)
    return info,(next(iter(paths)),ends[0]) if ways==1 else None



def _scripts(seq):
    return {name for name,rx in [('han',r'\p{Han}'),('latin',r'\p{Latin}')]
            if any(regex.search(rx,unit) for unit in seq)}


def _comparison(old, new, row):
    common = LCSseq.similarity(old,new)
    row.update(common=common,extra=len(new)-common,missing=len(old)-common,
               script_change=_scripts(old)!=_scripts(new))
    if old and new and row['script_change']:
        row['reasons'].append('script_change')
    if row['missing']:
        row['reasons'].append('original_units_lost')


def _units_to_chars(bounds, a, b):
    if a == b:
        pos = bounds[a][0] if a < len(bounds) else bounds[-1][1]
        return [pos,pos]
    return [bounds[a][0],bounds[b-1][1]]


def _pair(data, w, text):
    """Return a numeric diagnosis and transient claim used only by assess_many."""
    t = data['trace']
    a,b,idx = w['start'],w['end'],w['index']
    if idx not in t['leaves'] or not 0 <= a < b <= t['samples']:
        raise ValueError('unknown owner')
    owner = t['attempts'][idx]
    if not owner['start'] <= a < b <= owner['end']:
        raise ValueError('outside owner')
    whole = t['route']=='full'
    original = data['pred']['text'] if whole else data['records'][idx]['text']
    src,src_spans = _units(original)
    dst,dst_spans = _units(text)
    reasons = []
    row = dict(state='listen_only',localized=False,applied=False,reasons=reasons,
               units=len(dst),common=None,extra=None,missing=None,script_change=None,
               anchor_counts=None,mapping=None,repeat_period=repeat_risk(dst))
    if w.get('context_s') or w.get('expanded'):
        reasons.append('context_only')
        row['state'] = 'context_only'
        return row,None
    if not dst:
        reasons.append('no_units')
        row['state'] = 'empty'
        return row,None
    if row['repeat_period']:
        reasons.append('candidate_repeat')
    exact_window = (a,b)==(owner['start'],owner['end'])
    if not whole:
        # Only a complete, unexpanded leaf is physically owned.
        if not exact_window:
            reasons.append('context_only')
            return row,None
        _comparison(src,dst,row)
        if src==dst:
            row['state'] = 'same'
        else:
            row['localized'] = True
            if not src:
                row['state'] = 'added_to_empty'
                reasons.append('unconfirmed_voice')
            elif row['repeat_period']:
                row['state'] = 'repeat_check'
            elif reasons:
                row['state'] = 'conflict'
            else:
                row['state'] = 'proposal'
                reasons.append('pending_listen')
        return row,None

    info,claim = _locate(src,dst)
    row['mapping'] = info
    if claim is None:
        row['state'] = 'ambiguous'
        reasons.append('no_unique_path' if info['ways'] is not None else 'unmapped')
        return row,None
    lo,hi = claim
    old = src[lo:hi]
    _comparison(old,dst,row)
    if old==dst:
        row['state'] = 'same'
        return row,claim
    row['state'] = 'sample_disagreement'
    ops = Levenshtein.opcodes(old,dst)
    left,right = ops[0],ops[-1]
    if (left.tag!='equal' or right.tag!='equal' or left.src_end < MIN_ANCHOR or
            len(old)-right.src_start < MIN_ANCHOR):
        reasons.append('missing_flank')
        return row,None
    flank_counts = [[len(_hits(s,f)) for s in (src,dst)]
                    for f in (old[:left.src_end],old[right.src_start:])]
    row['anchor_counts'] = flank_counts
    if flank_counts != [[1,1],[1,1]]:
        reasons.append('repeated_flank')
        return row,None
    if src_spans is None or dst_spans is None:
        reasons.append('unicode_ambiguous')
        return row,None
    if reasons:
        return row,None
    # An independent consistency check is required even with unique flanks.
    row['state'] = 'anchored_difference'
    row['reasons'].append('awaiting_support')
    row['_chars'] = [_units_to_chars(src_spans,lo+left.src_end,lo+right.src_start),
                     _units_to_chars(dst_spans,left.dest_end,right.dest_start)]
    return row,claim


def assess_many(data,pairs):
    """Veto non-monotone claims, re-used source positions and opposing readings.

    Neighbour matches can only corroborate location. They do not verify sung words.
    Never apply text or turn a character span into a timestamp.
    """
    pairs = list(pairs)
    assessments = [_pair(data,w,text) for w,text in pairs]
    veto, supporters = set(),defaultdict(set)
    for i,(row,claim) in enumerate(assessments):
        if claim is None:
            continue
        a = pairs[i][0]
        for j in range(i):
            r,prior = assessments[j]
            if prior is None:
                continue
            b = pairs[j][0]
            if a['end'] <= b['start']:
                early,late = i,j
            elif b['end'] <= a['start']:
                early,late = j,i
            else:
                # Repeated queries over the same audio are not independent by default.
                if ((a['start'],a['end'])==(b['start'],b['end']) and
                        claim==prior and tokens(pairs[i][1])==tokens(pairs[j][1])):
                    if a.get('model') and b.get('model') and a['model']!=b['model']:
                        supporters[i].add(j)
                        supporters[j].add(i)
                    continue
                veto.update((i,j))
                continue
            if assessments[early][1][1] > assessments[late][1][0]:
                veto.update((i,j))
            elif (pairs[early][0]['end']==pairs[late][0]['start'] and
                  assessments[early][1][1]==assessments[late][1][0]):
                if r['state']=='same' and not r['reasons'] and r['units']>=MIN_ANCHOR:
                    supporters[i].add(j)
                if row['state']=='same' and not row['reasons'] and row['units']>=MIN_ANCHOR:
                    supporters[j].add(i)
    for i,(row,_) in enumerate(assessments):
        spans = row.pop('_chars',None)
        if i in veto:
            row.update(state='position_conflict',localized=False)
            row['reasons'].append('crossed_or_reused')
        # An apparently matching neighbour may itself be vetoed by a third
        # sample. Only use support surviving the complete order check.
        elif supporters[i] - veto and spans is not None:
            row.update(localized=True,original_chars=spans[0],probe_chars=spans[1],
                       reasons=['pending_listen'])
    return [r for r,_ in assessments]


def assess(data,window,text):
    return assess_many(data,[(window,text)])[0]
