from pathlib import Path
import shutil
app = Path("app/src/main/java/com/yujian/ai")
v3 = Path("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3")
dest = Path(str(v3).replace("/main/", "/debug/"))
dest.mkdir(parents=True, exist_ok=True)
shutil.copyfile("preqa-ci/PreQa.kt",dest/"PreQa.kt")
def patch(path, old, new):
    f=Path(path)
    src=f.read_text()
    assert src.count(old)==1,(path,old)
    f.write_text(src.replace(old,new))
def before(path, line, extra):
    patch(path,line,extra+"\n"+line)
def after(path, line, extra):
    patch(path,line,line+"\n"+extra)
after("app/build.gradle.kts","        debug {",'            applicationIdSuffix = ".preqa"')
patch("app/src/main/res/values/strings.xml",">渔见 AI<",">渔见·全效验收<")
m=app/"MainActivity.kt"
after(m,"class MainActivity : ComponentActivity() {",'''    private var qaVolAt=0L
    override fun onKeyDown(keyCode:Int, event:android.view.KeyEvent):Boolean {
        if (keyCode==android.view.KeyEvent.KEYCODE_VOLUME_UP && event.repeatCount==0) {
            val t=android.os.SystemClock.uptimeMillis()
            if (qaVolAt>0L && t-qaVolAt<500) {
                qaVolAt=0L
                com.yujian.ai.ui.recognition.v3.PreQa.show(this)
                return true
            }
            qaVolAt=t
        }
        return super.onKeyDown(keyCode,event)
    }''')
after(m,'        decor.viewTreeObserver.addOnPreDrawListener(firstFrameListener)',
    '        decor.post { if (!isFinishing && !isDestroyed) com.yujian.ai.ui.recognition.v3.PreQa.first(this@MainActivity) }')
before(app/"ui/screens/AccountPrivacyScreens.kt",'                    SettingsRow("用户协议", onClick = onUserAgreement)',
    '                    SettingsRow("效果验收", onClick = { com.yujian.ai.ui.recognition.v3.PreQa.show(context) })')
s=v3/"FishScanRevealScene.kt"
before(s,"        var sceneReadyAtMs = -1L","        PreQa.start(appContext,attemptKey)")
before(s,"            FishRealmRuntime.recordIntegrityForAttempt(attemptKey, integrity)",
    '            PreQa.mark(attemptKey,"鱼体",integrity.status.toString()+" · "+integrity.reason)')
before(s,'            Log.i(V3_TAG, "V91_RECEIPTS','            publishedAt?.let { PreQa.done(attemptKey,it-controller.sAtMs) }')
r=v3/"RealmMaster.kt"
before(r,'        Log.i("FishV10","scene=$'+'{spec.scene} attempt=', '''        PreQa.mark(spec.owner.attempt,"鱼境",spec.scene+" · "+duration+" ms")
        PreQa.mark(spec.owner.attempt,"路线 / 材质",(swim?.route ?: "STATIC_REALM")+" / "+(if (trim==null) "A" else spec.material)+" · "+refusal)''')
before(r,'        val heading = decision.axis','        PreQa.mark(spec.owner.attempt,"方向",decision.axis.toString()+" · "+decision.reason)')
before(r,'            Log.i("FishV9","ready=', '            PreQa.mark(spec.owner.attempt,"准备",(ns/1000000).toString()+" ms · "+reason)')
after(r,'        c.drawBitmapMesh(bitmap,path.columns,path.rows,vertices,0,null,0,pen())',
    '        if (pad==0f) PreQa.mesh(spec.owner.attempt,time,pose.center.x,pose.center.y)')
after(r,'        c.drawBitmap(layer,null,dst,pen(weight))','        if (weight>0f) PreQa.mark(spec.owner.attempt,"闪光层","已调用绘制")')
after(r,'            c.drawBitmap(if (wetAlpha == 255) wet else raw,null,dst,pen())',
    '            if (wetAlpha==255 && wet!==this.wet) PreQa.mark(spec.owner.attempt,"增强层","已绘制")')
u=v3/"UnderwaterFinish.kt"
before(u,'            Log.i("FishV9","v=', '''            PreQa.mark(spec.owner.attempt,"候选 / 原像素 / 纹理",listOf(changes.regions.size,changes.source,changes.texture).joinToString(" / "))
            PreQa.mark(spec.owner.attempt,"决策",changes.regions.take(6).joinToString { it.action.toString() }.ifEmpty { "无候选" })''')
before(u,'            val highlights = if (BuildConfig.R22_GLINT','            var qaRim=0')
after(u,'                    if (BuildConfig.R22_RIM && -sdf < rim) {','                        qaRim++')
before(u,'            val image=Bitmap.createBitmap(out,w,h,Bitmap.Config.ARGB_8888)',
    '            PreQa.mark(spec.owner.attempt,"描边候选像素",qaRim.toString())')
