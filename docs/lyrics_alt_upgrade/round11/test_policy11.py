"""Deterministic control-flow tests only. No recognition claims from fixtures."""
import copy
from hashlib import sha256
import unittest
from unittest.mock import patch
import numpy as np
import policy11 as p
from alt11 import code

SR=p.SR
def fixture(seconds=60,leaf=6,ngap=0,words=None):
    x=np.sin(np.arange(SR*seconds,dtype=np.float64)*440*2*np.pi/SR).astype(np.float32)*.2
    bounds=[i*leaf*SR for i in range(ngap+1)]+[len(x)]
    attempts=[]
    records=[]
    for i,(a,b) in enumerate(zip(bounds,bounds[1:])):
        isgap=i<ngap
        text='' if isgap else words if words is not None else ' '.join(map(str,range(seconds*2)))
        attempts.append(dict(start=a,end=b,reason='cycle' if isgap else 'ok',tokens=64,budget=200))
        records.append(dict(text=text,header='English'))
    trace=dict(leaves=list(range(len(attempts))),attempts=attempts,sample_rate=SR,samples=len(x),
               route='bounded' if ngap else 'full',status='needs_review' if ngap else 'complete',
               pending=list(range(ngap)),empty=[])
    return x,dict(trace=trace,records=records,pred=dict(text=records[-1]['text'],words=[],language='English'),
                  mono=sha256(x.tobytes()).hexdigest())

def voice(wave,x,a,b,budget,threads):
    return x[a:b]*.8,dict(p.vocals11.plan(len(x),a,b,budget),status='ok',attempted=True)

def fake(model,y):
    return dict(reason='ok',text='candidate')

class TestAuto(unittest.TestCase):
    def check_run(self,x,d,**options):
        before=copy.deepcopy(d)
        audit,r=p.evaluate(None,None,x,d,**options)
        self.assertEqual(d,before)
        self.assertFalse(r['applied'])
        self.assertTrue(0<=r['asr']<=r['limit'] and 0<=r['separation']<=r['limit'])
        self.assertLessEqual(len(r['windows']),4)
        self.assertEqual(r['calls'],sum(len(w['reads']) for w in r['windows']))
        return audit,r

    def test_clear(self):
        with patch.object(p,'listen',side_effect=AssertionError):
            a,r=self.check_run(*fixture())
        self.assertEqual((a['status'],r['calls'],r['stop']),('unflagged',0,None))

    def test_repeat_is_not_a_gap(self):
        a,r=self.check_run(*fixture(words='hey you '*60))
        self.assertEqual((a['status'],r['calls']),('watch',0))
        self.assertIn('repeat_check',a['items'][0]['signals'])

    def test_no_duplicate_read_of_failed_mix(self):
        with patch.object(p.vocals11,'separate',voice),patch.object(p,'listen',fake):
            a,r=self.check_run(*fixture(ngap=1))
        self.assertEqual((a['status'],r['calls'],r['asr'],r['separation']),('needs_review',1,6*SR,7*SR))
        self.assertEqual(r['windows'][0]['reads'][0]['source'],'vocals')

    def test_cumulative_budget(self):
        with patch.object(p.vocals11,'separate',voice),patch.object(p,'listen',fake):
            a,r=self.check_run(*fixture(seconds=90,ngap=7))
        self.assertEqual((len(r['windows']),r['calls'],r['separation']),(4,1,7*SR))
        self.assertEqual(r['windows'][1]['skip'],'budget')

    def test_failed_mix_admits_at_most_one_stem(self):
        with patch.object(p.vocals11,'separate',voice),patch.object(p,'listen',return_value={'reason':'cycle'}):
            a,r=self.check_run(*fixture(seconds=200,leaf=20,ngap=1))
        self.assertEqual((r['calls'],r['asr'],r['separation']),(2,24*SR,14*SR))

    def test_silence(self):
        x,d=fixture(ngap=1)
        x.fill(0)
        d['mono']=sha256(x.tobytes()).hexdigest()
        _,r=self.check_run(x,d)
        self.assertEqual((r['calls'],r['separation']),(0,0))

    def test_fault_retains_charge(self):
        with patch.object(p.vocals11,'separate',side_effect=MemoryError):
            a,r=self.check_run(*fixture(ngap=1))
        self.assertEqual((a['status'],r['stop'],r['separation']),('needs_review','memory',7*SR))

    def test_invalid_length(self):
        with patch.object(p.vocals11,'separate',side_effect=lambda *args,**kw:
                          (np.ones(7),{'charged':7*SR})):
            a,r=self.check_run(*fixture(ngap=1))
        self.assertEqual((r['stop'],r['calls']),('backend_error',0))

    def test_deadline_and_cancel(self):
        x,d=fixture()
        self.assertEqual(self.check_run(x,d,seconds=0)[1]['stop'],'timeout')
        self.assertEqual(self.check_run(x,d,cancelled=lambda:True)[1]['stop'],'cancelled')
        with self.assertRaises(ValueError):
            self.check_run(x,d,seconds=31)

    def test_failed_second_cannot_publish_first(self):
        with patch.object(p.vocals11,'separate',voice),patch.object(p,'listen',
                 side_effect=[dict(reason='ok',text='test'),TimeoutError()]):
            a,r=self.check_run(*fixture(seconds=120,ngap=2))
        self.assertEqual((r['calls'],r['stop']),(2,'timeout'))
        self.assertTrue(all('text' not in v for w in r['windows'] for v in w['reads']))

    def test_off(self):
        a,r=self.check_run(*fixture(ngap=1),mode='off')
        self.assertEqual((a['screened'],r['calls'],r['separation']),(False,0,0))

    def test_invalid_and_mismatch(self):
        x,d=fixture()
        for y in (x[:-1],-x,x.astype(float),np.array([np.nan],dtype=np.float32)):
            with self.assertRaises(ValueError):
                p.evaluate(None,None,y,d)

    def test_full_sparse(self):
        with patch.object(p,'listen',fake):
            a,r=self.check_run(*fixture(words='one two'))
        self.assertEqual((r['calls'],r['windows'][0]['kind'],r['asr']),(1,'tail_sample',9*SR))

    def test_rc(self):
        x,d=fixture()
        d['audit'],d['recheck']=self.check_run(x,d)
        self.assertEqual(code(d),0)
        d['recheck']['stop']='memory'
        self.assertEqual(code(d),2)

if __name__=='__main__':
    unittest.main()
