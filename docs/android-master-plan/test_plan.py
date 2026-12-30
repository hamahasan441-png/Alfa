"""Small synthetic ledger tests. None of these are Alfa device results."""
from pathlib import Path
import tempfile, hashlib, subprocess, sys, json, unittest
base=Path(__file__).resolve().parent
class PlanTests(unittest.TestCase):
    def setUp(self):
        temp=tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.d=Path(temp.name)
        self.ledger=json.loads((base/'progress.json').read_text())
        self.ledger['records']={}
        self.ledger['profile']='offline-pilot'
        self.ledger['features']=[]
    def record(self,i):
        path=self.d/(i+'.txt')
        path.write_text('Synthetic fixture '+i)
        x={'owner':'writer','next':'handoff','revision':'0'*40,'unmet':[],'reviewer':'reviewer','decision':'ACCEPT','status':'PASSED','proof':[{'path':path.name,'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}]}
        self.ledger['records'][i]=x
        return x
    def check(self,txt,fail=True):
        f=self.d/'progress.json'
        f.write_text(json.dumps(self.ledger))
        r=subprocess.run([sys.executable,str(base/'check.py'),str(f)],text=True,capture_output=True)
        self.assertEqual(r.returncode!=0,fail,r.stdout+r.stderr)
        self.assertIn(txt,r.stdout+r.stderr)
    def test_initial(self):self.check('Ready to start: A01',False)
    def test_slice(self):
        self.ledger['profile']='slice'
        self.check('of 16',False)
    def test_premature(self):
        self.record('B01')
        self.check('missing')
    def test_eligible(self):
        self.record('A01')
        self.check('Ready to start: A02, A03, A04, A05, B01',False)
    def test_missing(self):
        self.record('A01')
        (self.d/'A01.txt').unlink()
        self.check('missing local proof')
    def test_changed(self):
        self.record('A01')
        (self.d/'A01.txt').write_text('changed')
        self.check('changed proof')
    def test_no_review(self):
        self.record('A01')['reviewer']='WRITER'
        self.check('independent reviewer')
    def test_issue(self):
        self.record('A01')['unmet']=['skip']
        self.check('unresolved gate')
    def test_unsupported(self):
        self.ledger['features']=['Q12']
        self.check('feature IDs')
    def test_release(self):
        self.ledger.update(profile='release',features=['H02'])
        for t in json.loads((base/'work.json').read_text()):
            self.record(t['id'])
            if t['id']=='D04': break
        self.record('H03')['features']=['H02']
        self.check('H03 missing')
    def test_all(self):
        keys=[i['id'] for i in json.loads((base/'work.json').read_text())]
        self.ledger.update(profile='release',features=keys[20:-1])
        for i in keys:self.record(i)
        self.ledger['records']['H03']['features']=keys[20:-1]
        self.check('38 of 38',False)
if __name__=='__main__':unittest.main()
