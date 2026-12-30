"""Plan consistency and evidence-reference check. Does not execute any product code."""
import sys, json, hashlib, re
from pathlib import Path
base=Path(__file__).resolve().parent
def require(value, message):
    if not value: raise ValueError(message)
def unique(pairs):
    out={}
    for k,v in pairs:
        require(k not in out, 'duplicate key '+k)
        out[k]=v
    return out
def read(p):
    return json.loads(p.read_text(encoding="utf-8"), object_pairs_hook=unique)
def file_digest(p):
    h=hashlib.sha256()
    with p.open('rb') as f:
        for chunk in iter(lambda: f.read(65536), b''): h.update(chunk)
    return h.hexdigest()
def main(path):
    tasks=read(base/'work.json')
    cases=read(base/'spec/cases.json')
    require([c['id'] for c in cases]==['K%02d'%i for i in range(1,31)],'case IDs')
    for c in cases: require(all(c[k].strip() for k in ('ckb','en','intent','oracle')),c['id'])
    order={}
    for t in tasks:
        i=t['id']
        require(i not in order and re.fullmatch('[A-H][0-9]{2}',i),'task ID '+i)
        require(all(t[k].strip() for k in ('title','owner','scope','change','evidence','acceptance','rollback')),i)
        d=t['needs']
        require(isinstance(d,list) and len(d)==len(set(d)) and set(d)<=set(order) and bool(d)==(i!='A01'),'dependency order '+i)
        order[i]=set(d)
    require(len(order)==38,'work package count')
    doc=read(path)
    require(doc['plan']=='1.0','version')
    features=doc['features']
    require(isinstance(features,list) and set(features)<=set(order)-{'H03'},'feature IDs')
    require(doc['profile'] in ('slice','offline-pilot','extended','release'),'profile')
    profile=doc['profile']
    require(not features or profile in ('extended','release'),'choose extended or release')
    require(profile!='extended' or features,'select at least one capability')
    order['H03'].update(features)
    targets={'slice':['C05'],'offline-pilot':['D04'],'extended':['D04']+features,'release':['H03']}[profile]
    required=set()
    def include(i):
        if i not in required:
            required.add(i)
            for dep in order[i]: include(dep)
    for i in targets: include(i)
    rec=doc['records']
    require(isinstance(rec,dict) and set(rec)<=set(order),'unknown task')
    passed=set()
    for i in order:
        if i not in rec: continue
        r=rec[i]
        st=r['status']
        require(st in ('ACTIVE','BLOCKED','REVIEW','PASSED'),i+' status')
        require(r['owner'].strip() and r['next'].strip(),i+' handoff')
        if st=='BLOCKED':
            require(r['reason'].strip(),i+' reason')
            continue
        require(order[i]<=passed,i+' missing '+str(sorted(order[i]-passed)))
        if st in ('REVIEW','PASSED'):
            require(re.fullmatch('[0-9a-f]{40}|[0-9a-f]{64}',r['revision']),i+' revision')
            require(isinstance(r['proof'],list) and r['proof'],i+' proof')
            for item in r['proof']:
                f=(path.parent/item['path']).resolve()
                require(path.parent in f.parents and f.is_file() and f.stat().st_size>0,i+' missing local proof')
                require(file_digest(f)==item['sha256'],i+' changed proof')
        if st=='PASSED':
            require(r['reviewer'].strip() and r['reviewer'].strip().casefold()!=r['owner'].strip().casefold(),i+' independent reviewer')
            require(r['decision']=='ACCEPT' and r['unmet']==[], i+' unresolved gate')
            if i=='H03':
                require(profile=='release' and r['features']==features,i+' release scope')
            passed.add(i)
    ready=[i for i in order if i in required and i not in rec and order[i]<=passed]
    print('Structure OK. 38 work packages, 30 bilingual cases. Profile:',profile)
    print('Recorded passes:',len(passed&required),'of',len(required))
    print('Ready to start:',', '.join(ready) or 'none')
    print('Open records:',', '.join(i+' '+r['status'] for i,r in rec.items() if i in required and i not in passed) or 'none')
    print('This check cannot certify correctness, reviewer identity, release rights or a tested APK.')
if __name__=='__main__':
    try:
        require(len(sys.argv)<=2,'usage: python3 check.py [progress.json]')
        main(Path(sys.argv[1]).resolve() if len(sys.argv)>1 else base/'progress.json')
    except (OSError,ValueError,TypeError,KeyError,AttributeError) as err:
        sys.exit('STOP: '+str(err))
