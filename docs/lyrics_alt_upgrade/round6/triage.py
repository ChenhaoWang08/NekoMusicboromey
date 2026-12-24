"""Separate hard gaps, local relative drops and non-localised screening signals."""
from statistics import median
from guard import tokens, SR

POLICY = 'relative-v1'


def triage(data,screen):
    trace = data['trace']
    rates = {}
    for i in trace['leaves']:
        a = trace['attempts'][i]
        duration = (a['end']-a['start'])/SR
        if duration>=4 and data['records'][i]['text']:
            rates[i] = len(tokens(data['records'][i]['text']))/duration
    # A uniform, slow track should not be reported as missing from start to finish.
    # Broad repeat or density concerns without local evidence remain in 'watch'.
    alerts, watch = [], []
    for r in screen['items']:
        i = r['index']
        peers = [v for j,v in rates.items() if i!=j]
        rate = rates.get(i)
        base = median(peers) if len(peers)>=3 else None
        relative = base and rate is not None and rate < base/2
        if r['localized'] and {'cycle','budget','empty','no_units'}.intersection(r['signals']):
            category = 'decoder_gap'
        elif r['localized'] and 'sparse' in r['signals'] and relative:
            category = 'local_drop'
        else:
            category = 'watch'
        (watch if category=='watch' else alerts).append(
            dict(**r,category=category,rate=rate,peer_median=base))
    # A solitary unit is compatible with music-only audio and real interjections.
    # Flag at track level, never turn it into a missing interval or delete it.
    isolated = trace['samples']>=4*SR and len(tokens(data['pred']['text']))==1
    return dict(policy=POLICY,alerts=alerts,watch=watch,isolated_unit=isolated,
                status='needs_review' if alerts else 'watch' if watch or isolated else 'unflagged',
                samples=sum(r['end']-r['start'] for r in alerts))


def conflicts(items):
    """A sample cannot establish where any particular word belongs."""
    result = []
    for item in items:
        if 'sample' not in item['signals']:
            continue
        if item['state'] not in ('sample_disagreement','repeat_check','budget_or_cycle','cycle','budget'):
            continue
        result.append(dict(start=item['start'],end=item['end'],reason=item['state'],
                           extra=item.get('extra'),action='listen_only'))
    return result
