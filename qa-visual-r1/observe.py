"""Observe one immutable CI APK on a fresh, offline Android 36 emulator."""
from pathlib import Path
from time import monotonic, sleep
import hashlib, json, os, re, subprocess as sp, sys, traceback, zipfile
import xml.etree.ElementTree as ET

OUT=Path("out")
VIDEO=Path("video")
VIDEO.mkdir(exist_ok=True)
CASE=OUT/'screens'
CASE.mkdir(parents=True,exist_ok=True)
PKG="com.yujian.ai.uiv2"
TEST=PKG+".test/androidx.test.runner.AndroidJUnitRunner"
SHA=os.environ["SOURCE_SHA"]
start=monotonic()
assert os.environ['ANDROID_SERIAL']=='emulator-5554'
def emit(tag,**data):
    item={"time":round(monotonic()-start,2),"tag":tag,**data}
    with (OUT/"steps.jsonl").open("a") as f: print(json.dumps(item,ensure_ascii=False),file=f)
    print(item["time"],tag,str(data.get("status","")),flush=True)
def adb(*args,limit=16,strict=False,binary=False):
    try:
        r=sp.run(["adb",*map(str,args)],stdout=sp.PIPE,stderr=sp.PIPE,timeout=limit,check=strict)
        return r.stdout if binary else r.stdout.decode("utf8","replace").strip()
    except (sp.CalledProcessError,sp.TimeoutExpired):
        if strict: raise
        return b"" if binary else ""
def sh(*a,**kw):return adb("shell",*a,**kw)
def photo(name):
    b=adb("exec-out","screencap","-p",binary=True,limit=24)
    if b.startswith(b"\x89PNG") and b.find(b"IEND")>0:
        (CASE/(name+".png")).write_bytes(b)
        emit(name,status="captured")
    else:
        if adb('get-state',limit=5)!='device':
            emit(name,status="device lost")
            raise SystemExit(3)
        emit(name,status="no screenshot")
def nodes():
    raw=adb("exec-out","uiautomator","dump","/dev/tty",limit=10)
    if '<?xml' not in raw or '</hierarchy>' not in raw:
        sh('rm','-f','/data/local/tmp/r1-screen.xml')
        sh('uiautomator','dump','/data/local/tmp/r1-screen.xml',limit=8)
        raw=adb('exec-out','cat','/data/local/tmp/r1-screen.xml')
    try:
        xml=raw[raw.index("<?xml"):raw.index("</hierarchy>")+12]
        return [n.attrib for n in ET.fromstring(xml).iter("node")]
    except (ValueError,ET.ParseError):
        return []
def attrs(n):
    return [n.get(k,"").strip() for k in ["text","content-desc","resource-id"]]
def match(ns,pat):
    if isinstance(pat,str):pat=[pat]
    for p in pat:
        for n in ns:
            if re.search(p,"\n".join(attrs(n)),re.M) and n.get("enabled","true")=="true" and xy(n):return n
def xy(n):
    b=list(map(int,re.findall(r'-?\d+',n.get("bounds",""))))
    if len(b)==4 and b[2]>b[0] and b[3]>b[1]:
        x,y=(b[0]+b[2])//2,(b[1]+b[3])//2
        if 0<x<720 and 0<y<1600:return x,y
def inspect(name,wait=0.0):
    sleep(wait)
    photo(name)
    ns=nodes()
    fields=[dict(a=n.get('text','')[:75],d=n.get('content-desc','')[:85],r=n.get('resource-id','')[:90],b=n.get('bounds'),p=n.get('package'),c=n.get('clickable')) for n in ns if any(attrs(n))]
    (CASE/(name+'.json')).write_text(json.dumps(fields,ensure_ascii=False))
    return ns
def tap(ns,pats,action,fallback=None):
    n=match(ns,pats)
    if n:point=xy(n)
    elif fallback:point=tuple(round(v*2/3) for v in fallback)
    else:
        emit(action,status='target not found')
        return False
    emit(action,status='named control' if n else 'screen coordinate',pt=point,match=attrs(n)[:2] if n else [])
    sh('input','tap',*point)
    return True
def back():sh('input','keyevent',4)
def restart():
    sh('am','force-stop',PKG)
    result=sh('am','start','-W','-n',PKG+'/com.yujian.ai.MainActivity',limit=40)
    emit('launch',status=result[:350])
    sleep(3.3)
def instrument(key,selector,seconds=50):
    cmd=['adb','shell','am','instrument','-w','-e','class','com.yujian.ai.'+selector,'-e','source_sha',SHA,TEST]
    try:
        log=sp.run(cmd,timeout=seconds,stdout=sp.PIPE,stderr=sp.STDOUT,text=True).stdout
        ok=bool(re.search(r'OK \(\d+ tests?\)',log))
        status='pass' if ok else 'test failed or no result'
    except sp.TimeoutExpired:
        sh('am','force-stop',PKG)
        log='timeout '+str(seconds);status='timeout'
    # Isolated fixture tests never stand in for navigation through the app.
    emit(key,status=status,selector=selector,tail=log[-1250:])
    return status
rec=None
def record(name,seconds):
    global rec
    stop()
    path='/sdcard/qa_'+name+'.mp4'
    cmd=['adb','shell','screenrecord','--size','720x1600','--bit-rate','1900000','--time-limit',str(seconds),path]
    rec=(sp.Popen(cmd,stdout=sp.DEVNULL,stderr=sp.DEVNULL),name,path)
    emit("record_"+name,limit=seconds)
    sleep(.6)
def stop():
    global rec
    if rec is None:return
    p,name,path=rec
    if p.poll() is None:
        sh('pkill','-2','-x','screenrecord')
        try:p.wait(timeout=5)
        except sp.TimeoutExpired:
            p.terminate()
    file=VIDEO/(name+'.mp4')
    adb('pull',path,file,limit=35)
    emit('end_'+name,bytes=file.stat().st_size if file.exists() else 0)
    rec=None
def setup():
    assert sh('getprop','ro.kernel.qemu')=='1' and sh('getprop','ro.build.version.sdk')=='36'
    assert PKG not in sh('pm','list','packages',PKG)
    sh('input','keyevent','KEYCODE_WAKEUP')
    sh('wm','dismiss-keyguard')
    sh('input','keyevent',82)
    sh('settings','put','secure','show_ime_with_hard_keyboard','1')
    sh('svc','wifi','disable')
    sh('svc','data','disable')
    sh('cmd','connectivity','airplane-mode','enable')
    sh('wm','size','720x1600')
    sh('wm','density','280')
    sh('settings','put','system','font_scale','1.0')
    for key in ['window_animation_scale','transition_animation_scale','animator_duration_scale']:
        sh('settings','put','global',key,'1.0')
    emit('device',source=SHA,api=sh('getprop','ro.build.version.sdk'),size=sh('wm','size'),density=sh('wm','density'),model=sh('getprop','ro.product.model'),abi=sh('getprop','ro.product.cpu.abi'),locale=sh('getprop','persist.sys.locale'))
    for fn in ['app-debug.apk','app-debug-androidTest.apk']:
        result=adb("install","-t","pair/"+fn,limit=160,strict=True)
        assert 'Success' in result,result
        installed=sh('pm','path',PKG+('.test' if 'androidTest' in fn else '')).splitlines()[0].removeprefix('package:')
        assert installed.startswith('/data/app/') and installed.endswith('/base.apk')
        check=sh('sha256sum',installed,limit=40)
        if re.match(r'^[0-9a-f]{64}\s',check):
            digest=check.split()[0]
            assert digest==hashlib.sha256(Path('pair',fn).read_bytes()).hexdigest()
            emit('installed_'+fn,sha256=digest)
        else:emit('installed_'+fn,status='installed copy not readable for secondary comparison')
        emit(fn,status=result)
    assert TEST in sh('pm','list','instrumentation')
    data=zipfile.ZipFile("pair/app-debug-androidTest.apk").read("assets/detector_case_b_night_flash.jpg")
    digest=hashlib.sha256(data).hexdigest()
    assert digest=='a7ed3bb0410c191364f6d853b4078aebdc2f3b9baa4da34b7b3f6e8e0e93a56b'
    f=Path('r1fixture.jpg'); f.write_bytes(data)
    sh('mkdir','-p','/sdcard/DCIM/Camera')
    adb('push',f,'/sdcard/DCIM/Camera/r1fixture.jpg',strict=True)
    sh('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file:///sdcard/DCIM/Camera/r1fixture.jpg')
    emit('fixture',sha256=digest)
    sh('pm','grant',PKG,'android.permission.CAMERA')
    sh('cmd','appops','get',PKG,'CAMERA')
    sleep(1.5)

def guest():
    restart()
    ns=inspect("01_home_empty",2)
    if match(ns,'同意并继续|同意并使用|^同意$'):
        tap(ns,'同意并继续|同意并使用|^同意$',"guest_start")
        ns=inspect("01b_home",2.5)
    if not match(ns,'从相册|拍照识鱼|开始识鱼'):
        ns=inspect("01c_home_ready",4)
    if not any(n.get('package')==PKG for n in ns) and ns:
        emit('empty_home',status='not reached');return
    if not tap(ns,['^从相册选择照片$','^从相册选择$','相册选择|相册导入|^相册$'],'open_picker',(540,2210)):return
    ns=inspect("02_picker",3)
    if match(ns,'跳过首次拍照教学'):
        tap(ns,'跳过首次拍照教学','skip_guide')
        ns=inspect("02b_camera",1.5)
        tap(ns,'从相册选择','from_camera')
        ns=inspect("02c_picker",2.5)
    pickernodes=[n for n in ns if re.search(r'providers.media|photopicker|photos|documentsui',n.get('package',''),re.I)]
    if not pickernodes:
        focus=sh('dumpsys','window','displays')
        active=next((v for v in focus.splitlines() if "mCurrentFocus" in v),"")
        if not re.search('providers.media|photopicker|photos|documentsui',active,re.I):
            emit('photo_picker',status='not reached');return
    record('gallery',125)
    target=match(pickernodes,[':id/icon_thumbnail',':id/thumbnail',':id/image_thumbnail','r1fixture','Photo taken|拍摄的照片|照片拍摄|Photo,'])
    if not target:
        cells=[]
        for n in pickernodes:
            if n.get('clickable')!='true' or not xy(n):continue
            l,t,r,b=map(int,re.findall(r'-?\d+',n['bounds']))
            if 120<=r-l<=450 and 120<=b-t<=450:cells.append((t,l,n))
        if cells:target=min(cells,key=lambda c:c[:2])[-1]
    if not target:
        emit('photo_picker',status='no selectable image')
        stop();return
    pt=xy(target)
    emit("select_fixture",pt=pt,status='picker cell',match=attrs(target)[:2])
    sh('input','tap',*pt)
    sleep(1.8)
    photo('03_start')
    end=monotonic()+90
    i=0;ns=[]
    while monotonic()<end:
        sleep(1.6);i+=1
        ns=nodes()
        picker_open=any(re.search('providers.media|photopicker|documentsui',n.get('package',''),re.I) for n in ns)
        if match(ns,r'^添加.*1|^Add.*1|^选择\s*\(1\)|^Select$') and picker_open:
            tap(ns,r'^添加.*1|^Add.*1|^选择\s*\(1\)|^Select$','select_confirm')
            continue
        if i in (1,3,6,12,17):photo(f'04_live_{i:02d}')
        if match(ns,r'保存本次鱼获|保存鱼获|保存并|保存到|钓获地点|未发现鱼|未识别到|未检测到|重拍|重新拍摄|换张照片|重新识别|保存这条|^保存$|帮我确认一下|无法确认是什么鱼|手动选择鱼种'):break
        if i>=3 and (not sh('pidof',PKG) or picker_open):break
    ns=inspect("05_result_or_stop",1.0)
    stop()
    if not match(ns,r'保存|钓获地点|鱼获手记|收录鱼获|加入鱼获|编辑鱼种|钓获时间'):return
    if match(ns,'暂不使用|^暂不记录$|^先不记录$'):
        tap(ns,'暂不使用|^暂不记录$|^先不记录$','skip_position')
        ns=inspect('05b_result',.9)
    if tap(ns,['^编辑钓获时间$','^钓获时间$'],'open_date'):
        when=inspect('05c_date',.8)
        if match(when,'android:id/datePicker|android:id/date_picker|android:id/button2|^Cancel$|^取消$'):
            back()
            ns=inspect('05d_close_date',.7)
        else:ns=when
    if tap(ns,['^编辑钓获地点$','添加地点|未记录地点|选择地点|添加钓获地点|记录地点','钓获地点|修改地点|钓点|^地点$'],'edit_position'):
        sub=inspect("06_places",1.2)
        if match(sub,'暂不使用'):tap(sub,'暂不使用','skip_purpose')
        elif match(sub,'^鱼获地点$|搜索地点|输入地点名称|^修改地点$'):back()
        ns=inspect('06b_close',1.2)
    record('firstsave',32)
    if tap(ns,['^保存鱼获$|^保存本次鱼获$|^保存到首页$|^保存$|^保存到鱼获$|^保存这条鱼获$','^保存鱼获.*|^保存本次.*|^保存至.*|保存.*首页|保存.*返回'],'guest_save'):
        ns=inspect("07_firstsave",2.0)
        if not match(ns,'去注册|立即注册|注册账号|确认鱼种|选择鱼种|确认是它'):
            ns=inspect('07b_landing',2.4)
        if match(ns,'去注册|立即注册|注册账号'):
            tap(ns,'去注册|立即注册|^注册账号$','firstsave_register')
            ns=inspect('08_target',1.6)
        elif match(ns,'确认鱼种|选择鱼种|确认是它|^黄颡鱼$'):
            emit('first_save_needs_confirmation',status='selection required, no automatic species substitution')
        stop()
        if match(ns,'登录|注册|，重量|，长度|记录天数|累计鱼获|鱼获记忆'):
            restart()
            ns=inspect('08b_saved_home',1.4)
            if match(ns,'^稍后$|^暂不注册$'):
                tap(ns,'^稍后$|^暂不注册$','dismiss_prompt')
                ns=inspect('08c_saved_home',1)
            if match(ns,'，重量|，长度|记录天数|累计鱼获'):
                record('saved',38)
                tap(ns,['，重量|，长度|鱼获详情','^黄颡鱼$'],'open_saved_record',(540,1085))
                ns=inspect('08d_saved_detail',3)
                if tap(ns,'查看水下鱼境|切回鱼获照片|翻面','flip_saved'):
                    ns=inspect('08e_saved_flip',1.7)
                    if tap(ns,'查看水下鱼境|切回鱼获照片|翻面','flip_back'):
                        inspect('08f_saved_return',1.7)
    stop()

def camera():
    restart()
    ns=inspect("09_camera_entry",.8)
    record('camera',30)
    if tap(ns,['^开始识鱼$','^拍照识鱼$','^拍照$|去识鱼|记录鱼获'],'camera_open',(540,2040)):
        ns=inspect('10_camera',4.5)
        if match(ns,'跳过首次拍照教学'):
            tap(ns,'跳过首次拍照教学','tutorial')
            ns=inspect('10b_camera_ready',3.5)
        if tap(ns,['^拍摄$|^快门$|^拍摄照片$'],'camera_shutter'):
            sleep(.85);photo('11_capture')
            inspect('12_post_camera',5)
    stop()

def home():
    sh('am','force-stop',PKG)
    instrument('controlled_seed','HomeVisualEvidenceSeedTest#seedGeminiReferenceGuestHome',55)
    restart()
    ns=inspect('13_home_populated',2.1)
    if match(ns,'^稍后$|^暂不注册$'):
        tap(ns,'^稍后$|^暂不注册$','later');ns=inspect('13b_populated',1)
    record('card',42)
    sh('input','swipe',542,728,143,728,485); sleep(.8);photo("14_slide")
    sh('input','swipe',137,728,572,728,495);sleep(1.1)
    ns=nodes()
    if match(ns,'鱼获|草鱼|登录或注册|累计|最近钓获') or (not ns and sh('pidof',PKG)):
        tap(ns,['^草鱼，','^草鱼$','，重量 |，长度 |鱼获详情'],'detail',(540,1085))
        ns=inspect('15_detail',2)
        if match(ns,'查看水下鱼境|切回鱼获照片|翻面'):
            tap(ns,'查看水下鱼境|切回鱼获照片|翻面','flip')
            ns=inspect('16_flip',1.8)
        if tap(ns,['编辑鱼获信息','修改信息|编辑信息|^修改$|^编辑$'],'edit_detail'):
            inspect('17_edit',1.1);back();sleep(.8)
        stop()
        sh('input','swipe',465,1307,465,519,590)
        inspect("18_memory",1.1)
    stop()
    restart()
    ns=nodes()
    if tap(ns,['登录或注册|个人中心|访客头像|游客头像','^我的$|^未登录$|^登录$'],'profile',(983,143)):
        ns=inspect('19_guest_profile',1.9)
        if match(ns,'^我的鱼获$') and tap(ns,'登录或注册|个人中心|访客头像|游客头像','avatar_named'):
            ns=inspect('19b_guest_profile',1.6)
        register=['^创建账号$','^去注册$|^立即注册$|^注册账号$|^注册$']
        if match(ns,register):
            tap(ns,register,'register')
            inspect('20_register',1.4)
    for name,pat in [('21_archive',['^全部$|全部鱼获|全部记录|全部 >|查看全部','^累计鱼获$|^鱼获$']),('22_journal','出钓天数|记录天数|鱼获日历|出钓日|记录日|钓鱼天数|记录.*天'),('23_guide','点亮鱼种|解锁鱼种|已钓鱼种|鱼种数|^累计鱼种$|^鱼种$|^鱼鉴$')]:
        restart()
        ns=nodes()
        if tap(ns,pat,name):
            page=inspect(name,1.8)
            if name=='22_journal' and match(page,'鱼获日历'):
                if tap(page,[r'^\d{1,2}月\d{1,2}日.*，\d+条鱼获','条鱼获，点击查看'],'day_with_records'):
                    inspect('22b_journal_day',1.5)

def components():
    for key,sel,lim in [
      ('login','LoginV2RuntimeTest#idle_matchesFrozenStructure',40),('registration','LoginV2RuntimeTest#register_idle_matchesFrozenStructure',40),
      ('privacy','AccountPrivacyRuntimeTest#editProfileShowsReadOnlyAccountAndValidatesUnicodeNickname',42),
      ('settings','AccountR2LocalRuntimeTest#profileBothEditTargetsStatsAndSettings',42),
      ('journal','ui.recorddate.JournalRuntimeTest#journalFlow',65),
      ('detail','ui.recorddetail.FishRecordDetailRuntimeTest#readyBsideAutoRevealsOnceAfterRealImageLoadsThenLaterEntryStartsOnA',46),
      ('guide','FishGuideR2RuntimeTest#ringRotationAndTap',38)]:
        if monotonic()-start>600:emit(key,status='not reached within time budget');continue
        instrument(key,sel,lim)
    for root in ['files/qa_login_v2','cache/samples','cache/captures','files/journal','cache/journal','files/qa_account_v2']:
        files=sh('run-as',PKG,'find',root,'-type','f')
        for f in files.splitlines()[:20]:
            if not re.fullmatch(r'[a-zA-Z0-9/_.-]+\.png',f) or '..' in f or not f.startswith(root+'/'):continue
            b=adb('exec-out','run-as',PKG,'cat',f,binary=True)
            if b.startswith(b'\x89PNG'):(CASE/('component_'+Path(f).name)).write_bytes(b)
    for f in ['login_v2_idle.png','register_v2_idle.png','account_profile_idle.png','account_avatar_source_sheet.png']:
        b=adb('exec-out','cat','/sdcard/Android/data/'+PKG+'/files/login_v2/'+f,binary=True)
        if b.startswith(b'\x89PNG'):(CASE/('component_'+f)).write_bytes(b)

setup()
osinfo=adb('exec-out','screencap','-p',binary=True,limit=25)
if osinfo.startswith(b'\x89PNG'): (OUT/'emulator-before.png').write_bytes(osinfo)
for task in (guest,camera,home,components):
    if adb('get-state',limit=6)!='device':raise SystemExit(3)
    try:task()
    except Exception as e:
        emit(task.__name__,status='incomplete',reason=type(e).__name__)
        traceback.print_exc()
    finally:stop()
logs=adb('logcat','-d','-v','threadtime','-s','YujianV3Reveal:I','AndroidRuntime:E','SlimSamTiming:I','RecognitionCameraCapture:I')
def safe(s):
    return re.sub(r'(?i)(?:https?://|/(?:storage|data|sdcard)/|[a-z_]*(?:token|photoid|attempt|session|uri)\w*=)\S+','[redacted]',s)[:560]
(OUT/'events.txt').write_text('\n'.join(safe(s) for s in logs.splitlines() if re.search('V32_|V101_|V3_DEBUG|FATAL EXCEPTION|Caused by:|Exception:|Error:|event=|CameraCapture',s))[-150000:])
emit('done',screens=len(list(CASE.glob('*.png'))),clips=len(list(VIDEO.glob('*.mp4'))))
