"""Read-only extraction of physical file sizes, index builds and representative SQLite plans."""
import csv
import math
import re
import sqlite3
import sys
from pathlib import Path

root=Path(sys.argv[1])
out=Path(__file__).resolve().parent.parent/'evidence'
out.mkdir(exist_ok=True)
rows=[]
plans=[]
def build(path):
    result=re.search(r'^BUILD,(\d+),([\d.]+),([\d.]+),(\d+),(\d+)',path.read_text(),re.M)
    if not result: raise ValueError(path.name)
    return result.groups()
def plan(path,sql):
    with sqlite3.connect(path.resolve().as_uri()+'?mode=ro',uri=True) as db:
        for _,_,_,op in db.execute('EXPLAIN QUERY PLAN '+sql):
            plans.append((size,path.name,sql,op))

for size in (3000,100000,1000000):
    a=root/f'a{size}'
    f=root/f'f{size}'
    if not a.is_dir():continue
    n,generate,original,master,full=build(root/f'a{size}.log')
    fn,_,integrated,fmaster,final=build(root/f'f{size}.log')
    assert n==fn==str(size) and master==fmaster
    rows.append((size,'A',generate,master,full,original,'','','',''))
    for arm in 'BC':
        log=(a/f'{arm}.build').read_text()
        t=int(re.search(r'^CANDIDATE\t.\t(\d+)',log,re.M)[1])
        bs=int(re.search(r'^SIZE\t.\t(\d+)',log,re.M)[1])
        data=[int(x) for x in re.findall(r'^UPDATE\t.\t(\d+)',log,re.M)]
        assert len(data)==21
        def quant(p):return sorted(data)[math.ceil(p*len(data))-1]/1e6
        rows.append((size,arm,generate,master,bs,t/1e6,quant(.5),quant(.95),quant(1),' '.join(map(str,data))))
    rows.append((size,'F',generate,master,final,integrated,'','','',''))
    plan(a/'music.sqlite',"SELECT id,title,artist FROM music WHERE lower(title) LIKE '%rage%' OR artist LIKE '%rage%' ORDER BY created_at DESC LIMIT 300")
    plan(a/'music.sqlite',"SELECT id,title,artist FROM music WHERE id IN (2,3,4)")
    for expr in ("raw='Rage Your Dream' ORDER BY music_id","norm='rage your dream' ORDER BY music_id",
                 "norm>='rage' AND norm<'ragf' ORDER BY norm,music_id","initials='ryd' ORDER BY music_id",
                 "doc IN (SELECT rowid FROM title_postings WHERE title_postings MATCH 'u72u61u67' LIMIT 64)"):
        plan(f/'fulltext.sqlite','SELECT music_id,raw,norm,spelling,initials FROM title_lookup WHERE '+expr+' LIMIT 64')

for name,fields,records in [('storage','n,arm,catalog_ms,catalog_bytes,index_bytes,index_ms,standalone_update_p50_ms,standalone_update_p95_ms,standalone_update_max_ms,standalone_update_ns',rows),('plans','n,file,sql,step',plans)]:
    with (out/(name+'.csv')).open('w',newline='') as fp:
        writer=csv.writer(fp,lineterminator='\n')
        writer.writerow(fields.split(','))
        writer.writerows(records)
