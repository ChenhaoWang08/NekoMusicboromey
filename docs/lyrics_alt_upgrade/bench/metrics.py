"""不依赖产品的文本、结构与边界评分。"""
from collections import Counter
from rapidfuzz.distance import Levenshtein as L
import numpy as np
import regex as re
import unicodedata as u
import math
import hashlib

def nfc(x):return u.normalize("NFC",x)
def tokens(s):
    s=u.normalize("NFKC",s).casefold().replace('’',"'")
    return re.findall(r"\p{Han}|[\p{L}\p{N}--\p{Han}]+(?:'[\p{L}\p{N}--\p{Han}]+)*",s,re.V1)
def han(s):return re.findall(r"\p{Han}",''.join(tokens(s)))
def en(s):return [v for v in tokens(s) if re.search(r'\p{Latin}',v)]
def chars(s):return list(''.join(tokens(s)))
def units(s,lang):return chars(s) if lang=='zh' else tokens(s)
def dist(a,b):
    return L.distance(a,b)/max(1,len(a),len(b))
def medoid(d):
    seq={k:tokens(d[k]['text']) for k in ['B','A','C']}
    return min(seq,key=lambda k:sum(dist(seq[k],seq[a]) for a in seq if a!=k))
def mapping(a,b):
    op=L.editops(a,b)
    count=Counter(z.tag for z in op)
    matches={x+i:y+i for tag,x,end,y,_ in op.as_opcodes() if tag=='equal' for i in range(end-x)}
    return count,matches,op
def breaks(text,lang):
    lines=[units(s,lang) for s in text.splitlines() if units(s,lang)]
    return set(np.cumsum([len(l) for l in lines]).tolist()[:-1])
def repeats(b,edits):
    ins={z.dest_pos for z in edits if z.tag=='insert'}
    repeated=set()
    for i in sorted(ins):
        for k in range(1,min(32,i,len(b)-i)+1):
            if b[i-k:i]==b[i:i+k]:
                repeated.update(j for j in range(i,i+k) if j in ins)
    return len(repeated)
def error_summary(c,p):
    r=c['ref'];h=p['text'];lang=c['lang']
    x=units(r,lang);y=units(h,lang)
    counts,m,op=mapping(x,y)
    rb=breaks(r,lang);hb=breaks(h,lang)
    tp=sum(k-1 in m and k in m and m[k-1]+1==m[k] and m[k] in hb for k in rb)
    o=dict(n=len(x),pred_n=len(y),s=counts['replace'],d=counts['delete'],i=counts['insert'],err=len(op),
           repeats=repeats(y,op),line_tp=tp,line_ref=len(rb),line_pred=len(hb),false_text=int(bool(y) and not x))
    for label,fn in [('cer',chars),('wer',lambda s:' '.join(tokens(s)).split() if lang!='zh' else [t for w in s.split() if (t:=''.join(tokens(w)))]),
                     ('mer',tokens),('raw_cer',nfc),('raw_wer',lambda s:nfc(s).split()),('han',han),('latin',en)]:
        a=fn(r);b=fn(h)
        o[label+'_n']=len(a)
        o[label+'_e']=L.distance(a,b)
    return o
def alignment(c,p,duration):
    # 对齐可比较的原生片段。词含多个文本单位时只取整体两端，不拆造内部时间。
    left=c['words'];right=p.get('words',[])
    def pack(words,offset):
        seq=[];spans=[]
        for word,s,e in words:
            v=tokens(word)
            if v:spans.append((len(seq),len(seq)+len(v),s-offset,e-offset))
            seq.extend(v)
        return seq,spans
    x,r=pack(left,c['start']);y,h=pack(right,0)
    counts,m,op=mapping(x,y)
    def valid(s,e):return math.isfinite(s) and math.isfinite(e) and 0<=s<e<=duration+0.001
    starts={i:(j,s) for i,j,s,e in h if valid(s,e)}
    ends={j:(i,e) for i,j,s,e in h if valid(s,e)}
    # 输出中无戳但识别到的单位不计漏词。
    textual=mapping(x,tokens(p['text']))[0]
    pairs=[]
    for i,j,s,e in r:
        k=m.get(i)
        if k is None or not all(m.get(i+d)==k+d for d in range(j-i)):continue
        if k not in starts or k+j-i not in ends:continue
        z=k;ss=starts[z][1]
        while z<k+j-i and z in starts:z=starts[z][0]
        if z!=k+j-i:continue
        ee=ends[z][1]
        if ee<=ss:continue
        pairs.append([round(1000*abs(ss-s),4),round(1000*abs(ee-e),4)])
    return dict(ref=len(r),pred=len(h),valid=len(starts),match=len(pairs),ref_tokens=len(x),
                omitted=textual['delete'],unmatched=len(r)-len(pairs),
                reverse=sum(1 for l,q in zip(h,h[1:]) if q[2]<l[2] or q[3]<l[3]),
                pairs_ms=pairs)
def divide(a,b):return a/b if b else None
def aggregate(items):
    n=lambda k:sum(x[k] for x in items)
    o=dict(cases=len(items),references=n('n'),errors=n('err'),micro=divide(n('err'),n('n')))
    rates=[x['err']/x['n'] for x in items if x['n']]
    o.update(macro=sum(rates)/len(rates) if rates else None,err_p50=float(np.median(rates)) if rates else None,
             err_p95=float(np.percentile(rates,95)) if rates else None)
    for k in ('s','d','i','repeats'):o[k]=divide(n(k),n('n'))
    for k in ('cer','wer','mer','raw_cer','raw_wer','han','latin'):o[k]=divide(n(k+'_e'),n(k+'_n'))
    o.update(line_f1=divide(2*n('line_tp'),n('line_pred')+n('line_ref')),empty_fp=divide(n('false_text'),sum(x['n']==0 for x in items)))
    return o
def timing(items):
    n=lambda k:sum(x[k] for x in items)
    o=dict(ref=n('ref'),pred=n('pred'),valid=n('valid'),matched=n('match'),missed=n('unmatched'),
           coverage=divide(n('match'),n('ref')),validity=divide(n('valid'),n('pred')),
           backwards=n('reverse') if n('pred') else None,deletion=divide(n('omitted'),n('ref_tokens')))
    b=np.array([p for x in items for p in x['pairs_ms']])
    if len(b):o.update(mae_ms=float(b.mean()),p50_ms=float(np.median(b)),p95_ms=float(np.percentile(b,95)),start_ms=float(b[:,0].mean()),end_ms=float(b[:,1].mean()))
    return o
def bootstrap(a,b):
    # 每个主测试样本来自一首独立歌曲。
    assert [x['id'] for x in a]==[x['id'] for x in b]
    d=np.array([[x['n'],x['err'],y['err']] for x,y in zip(a,b)])
    n=len(d);point=d.sum(axis=0)
    out={'relative_drop':divide(int(point[1]-point[2]),int(point[1])),'n_songs':n}
    if n>1 and point[0]:
        u=np.random.default_rng(20261224).integers(n,size=(2000,n))
        r,p,q=d[u].sum(axis=1).T
        out.update(absolute_drop_CI95=np.percentile((p-q)/r,[2.5,97.5]).tolist(),
                   relative_drop_CI95=np.percentile((p-q)[p>0]/p[p>0],[2.5,97.5]).tolist() if np.any(p>0) else None)
    return out
def calibrate(dev):
    # A 的片段均值仅作为排序变量，优先少调用。边界设在每种观测值刚上方。
    options=[-1e10]+sorted({math.nextafter(float(r[0]),math.inf) for r in dev})
    def key(cut):
        return sum(b if q<cut else a for q,a,b in dev),sum(q<cut for q,_,_ in dev),cut
    return min(key(cut) for cut in options if key(cut)[1]*2<=len(dev))
