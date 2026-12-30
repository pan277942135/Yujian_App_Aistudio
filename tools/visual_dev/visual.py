#!/usr/bin/env python3
"""Local single-operator timing and comparison viewer. Python 3.10+, Linux."""
import argparse,csv,fcntl,hashlib,http.server,json,math,os,pathlib,re,secrets,statistics,subprocess,sys,time
from datetime import datetime,timezone
P=pathlib.Path
os.umask(0o077)
root=P(os.environ.get('PILOT_DATA','~/.local/state/yujian-visual')).expanduser().resolve()
view=P(__file__).resolve().with_name('index.html')
imgs=['reference.png','before.png','current.png','diff.png']
valid=re.compile(r'[a-zA-Z0-9_-]{1,70}')
now=time.monotonic_ns
def write(p,d):
    tmp=p.with_suffix('.'+secrets.token_hex(6)+'.tmp')
    tmp.write_text(json.dumps(d,ensure_ascii=False,indent=2))
    tmp.replace(p)
def read(p):return json.loads(p.read_text())
def stamp():return datetime.now(timezone.utc).isoformat()
def serve(port):
    class Handler(http.server.BaseHTTPRequestHandler):
        def log_message(self,*args):pass
        def send(self,b,m):
            self.send_response(200)
            self.send_header("Content-Type",m)
            self.send_header("Content-Length",str(len(b)))
            self.send_header("Cache-Control","no-store")
            self.send_header("X-Content-Type-Options","nosniff")
            self.end_headers()
            self.wfile.write(b)
        def allowed(self):
            host=self.headers.get('Host')
            origin=self.headers.get('Origin')
            ok=(host in ('127.0.0.1:'+str(port),'localhost:'+str(port))
                and origin in (None,'http://'+host)
                and self.headers.get('Sec-Fetch-Site') in (None,'same-origin','none'))
            if not ok:self.send_error(403)
            return ok
        def do_GET(self):
            if not self.allowed():return
            if self.path=='/':return self.send(view.read_bytes(),'text/html; charset=utf-8')
            if self.path=='/latest':
                f=root/'latest.json'
                return self.send(f.read_bytes() if f.exists() else b'{}','application/json')
            p=self.path.split('/')
            if len(p)==3 and valid.fullmatch(p[1]) and p[2] in imgs:
                f=root/p[1]/p[2]
                if f.is_file() and not f.is_symlink():return self.send(f.read_bytes(),'image/png')
            self.send_error(404)
        def do_POST(self):
            if not self.allowed():return
            p=self.path.split('/')
            f=root/'latest.json'
            if len(p)==4 and p[1]=='visible' and f.exists():
                j=read(f)
                if j.get('state')=='ready' and p[2:]==[j['id'],j['nonce']]:
                    ack=root/j['id']/'visible.ns'
                    try:
                        with ack.open('x') as out:out.write(str(now()))
                    except FileExistsError:pass
                    return self.send(b'ok','text/plain')
            self.send_error(404)
    print('http://127.0.0.1:'+str(port),flush=True)
    http.server.HTTPServer(('127.0.0.1',port),Handler).serve_forever()
def mark(stage):
    t=now()
    if not valid.fullmatch(stage):raise ValueError('invalid stage')
    with (P(os.environ['PILOT_OUT'])/'stages.jsonl').open('a') as out:
        print(json.dumps(dict(stage=stage,ns=t)),file=out)
def run(a):
    if not valid.fullmatch(a.id) or not a.command:raise ValueError('use a unique ASCII run ID and adapter command')
    with (root/'lock').open('w') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
        if a.id in ('lock','sessions'):raise ValueError('reserved id')
        d=root/a.id
        d.mkdir()
        j=dict(id=a.id,mode=a.mode,scene=a.scene,start_utc=stamp(),status='INCOMPLETE')
        write(d/'result.json',j)
        write(root/'latest.json',dict(state='busy',id=a.id))
        env=dict(os.environ,PILOT_OUT=str(d),PILOT_MODE=a.mode,PILOT_ID=a.id,PILOT_SCENE=a.scene)
        t=now()
        j['start_ns']=t
        write(d/'result.json',j)
        try:
            with (d/'adapter.log').open('wb') as out:
                subprocess.run(a.command,env=env,stdout=out,stderr=subprocess.STDOUT,check=True)
            m=read(d/'meta.json')
            if m['id']!=a.id or m['scene']!=a.scene or m['verified'] is not True:
                raise ValueError('adapter did not verify the intended frame')
            if not all(m.get(k) for k in ('source','profile','path','sample','frame','metrics','params')):
                raise ValueError('metadata incomplete')
            sizes=set()
            for name in imgs:
                f=d/name
                if f.is_symlink():raise ValueError('copy images into the run directory')
                b=f.read_bytes()
                from PIL import Image
                with Image.open(f) as im:
                    if im.format!='PNG':raise ValueError(name)
                    im.load()
                if not b.startswith(b'\x89PNG\r\n\x1a\n') or len(b)<44:raise ValueError(name)
                sizes.add(b[16:24])
                j[name]=hashlib.sha256(b).hexdigest()
            if len(sizes)!=1:raise ValueError('panels require common geometry')
            j['cohort']=m.get('cohort','legacy')
            j.update(profile=m['profile'],path=m['path'],sample=m['sample'],source=m['source'])
            nonce=secrets.token_hex(12)
            info=dict(m,state='ready',mode=a.mode,nonce=nonce)
            write(root/'latest.json',info)
            pub=now()
            j['published_ms']=round((pub-t)/1e6,3)
            while now()-pub<15_000_000_000:
                f=d/'visible.ns'
                if f.exists() and (s:=f.read_text()).strip():
                    j['visible_ms']=round((int(s)-t)/1e6,3)
                    j['status']='OK'
                    break
                time.sleep(.025)
            else:j['status']='NO_ACK'
        except Exception as e:
            j.update(status='FAILED',error=str(e)[:400])
            write(root/'latest.json',dict(state='failed',id=a.id))
        finally:
            j.update(end_utc=stamp(),wall_ms=round((now()-t)/1e6,3))
            write(d/'result.json',j)
            if j['status']=='OK':
                info['visible_ms']=j['visible_ms']
                write(root/'latest.json',info)
            print(json.dumps(j,ensure_ascii=False))
        return 0 if j['status']=='OK' else 1
def summarize():
    rows=sorted((read(p) for p in root.glob('*/result.json')),key=lambda j:j['start_utc'])
    names='id mode scene start_utc status profile path sample source published_ms visible_ms wall_ms error'.split()
    with (root/'timing.csv').open('w',newline='') as f:
        w=csv.DictWriter(f,fieldnames=names,extrasaction='ignore')
        w.writeheader()
        w.writerows(rows)
    reports=[]
    for mode,scene in sorted({(r['mode'],r['scene']) for r in rows}):
        z=[r for r in rows if (r['mode'],r['scene'])==(mode,scene)]
        good=[r for r in z if r['status']=='OK']
        x=sorted(r['visible_ms'] for r in good)
        settings={(r['profile'],r['path'],r['sample'],r.get('cohort')) for r in good}
        o=dict(mode=mode,scene=scene,attempts=len(z),valid=len(x),other=len(z)-len(x),decision='DESCRIPTIVE')
        if x:
            o.update(p50_ms=statistics.median(x),p95_ms=x[math.ceil(.95*len(x))-1],max_ms=max(x))
        if mode in ('hot','code'):
            n,lim=(10,5000) if mode=='hot' else (5,120000)
            o.update(required=n,limit_ms=lim)
            if len(settings)>1:o['decision']='MIXED'
            elif len(z)<n:o['decision']='PENDING'
            elif len(x)!=len(z) or o['p95_ms']>lim:o['decision']='MISS'
            else:o['decision']='TIME_ONLY_OK'
        reports.append(o)
    write(root/'summary.json',reports)
    print(json.dumps(reports,ensure_ascii=False,indent=2))
if __name__=='__main__':
    parser=argparse.ArgumentParser()
    sub=parser.add_subparsers(dest='op',required=True)
    sub.add_parser('serve').add_argument('--port',type=int,default=8765)
    sub.add_parser('mark').add_argument('stage')
    sub.add_parser('summary')
    r=sub.add_parser('run')
    r.add_argument('mode',choices=['warmup','baseline','code','hot','confirm','cold','trial'])
    r.add_argument('id')
    r.add_argument('scene')
    r.add_argument('command',nargs=argparse.REMAINDER)
    a=parser.parse_args()
    if any((p/'.git').exists() for p in [root,*root.parents]):
        parser.error('PILOT_DATA must be outside Git')
    root.mkdir(parents=True,exist_ok=True)
    if root.stat().st_mode & 0o077:parser.error('use a private directory (0700)')
    if a.op=='serve':serve(a.port)
    if a.op=='mark':mark(a.stage)
    if a.op=='summary':summarize()
    if a.op=='run':sys.exit(run(a))
