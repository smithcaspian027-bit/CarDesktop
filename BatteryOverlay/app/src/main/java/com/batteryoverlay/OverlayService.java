package com.batteryoverlay;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.util.DisplayMetrics;
import java.io.*;
import java.util.concurrent.*;
import java.util.regex.*;

public class OverlayService extends Service {
    WindowManager wm;
    LinearLayout overlay;
    TextView[] cells;
    Handler h=new Handler(Looper.getMainLooper());
    Runnable tick;
    android.content.SharedPreferences p;
    long lastTotal=-1,lastIdle=-1,lastDiagnostic=0;
    long lastAppCpuMs=-1,lastAppWallMs=-1;
    String cpuSource="system",currentSource="unknown";
    ExecutorService perfExecutor=Executors.newSingleThreadExecutor();
    java.util.concurrent.atomic.AtomicBoolean perfBusy=new java.util.concurrent.atomic.AtomicBoolean(false);
    volatile String smartCurrentText="--",smartFpsText="--",smartPerfStatus="not tested";
    long lastSmartPerfAttempt=0;
    BroadcastReceiver receiver;

    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}

    @Override public void onCreate(){
        super.onCreate();
        p=getSharedPreferences("overlay",0);
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        createNotification();
        createOverlay();
        receiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){apply();}};
        IntentFilter updateFilter=new IntentFilter("com.batteryoverlay.UPDATE");
        if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,updateFilter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,updateFilter);
        tick=new Runnable(){public void run(){updateData();apply();h.postDelayed(this,interval());}};
        h.post(tick);
    }

    int interval(){int[] ms={500,750,1000,1500,2000,3000,4000,5000};return ms[Math.max(0,Math.min(7,p.getInt("refresh",2)))];}

    void createNotification(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel ch=new NotificationChannel("monitor","BatteryOverlay",NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"monitor"):new Notification.Builder(this);
        startForeground(41,builder.setContentTitle("BatteryOverlay 正在运行").setSmallIcon(android.R.drawable.ic_menu_info_details).build());
    }

    void createOverlay(){
        // The WindowManager window itself is the floating overlay. There is no
        // enclosing panel/frame: each metric is an independent compact chip.
        overlay=new LinearLayout(this);
        overlay.setOrientation(LinearLayout.HORIZONTAL);
        overlay.setGravity(Gravity.CENTER_VERTICAL);
        overlay.setPadding(0,0,0,0);
        overlay.setClipChildren(false);
        overlay.setClipToPadding(false);
        cells=new TextView[4];
        String[] labels={"CPU --","RAM --","mA --","FPS --"};
        for(int i=0;i<4;i++){
            TextView t=new TextView(this);
            t.setText(labels[i]);t.setTextColor(Color.WHITE);t.setTextSize(12f);
            t.setIncludeFontPadding(false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(1),dp(1),dp(1),dp(1));
            cells[i]=t;
        }
        rebuildOrder();
        try{wm.addView(overlay,params());overlay.post(this::apply);}
        catch(Exception e){log("addView failed: "+e);}
    }

    WindowManager.LayoutParams params(){
        int type=Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;
        int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        if(p.getBoolean("locked",false))flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-2,-2,type,flags,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.START;
        if(Build.VERSION.SDK_INT>=28)lp.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        lp.x=0;lp.y=0;
        return lp;
    }

    int[] realScreenSize(){
        DisplayMetrics dm=new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels,dm.heightPixels};
    }

    int selectedColor(){
        int preset=p.getInt("preset",0),color=p.getInt("color",0xff20242b);
        if(preset==5){
            float hue=p.getInt("hue",210),sat=p.getInt("sat",20)/100f,val=p.getInt("val",15)/100f;
            color=Color.HSVToColor(new float[]{hue,sat,val});
        }
        return color;
    }

    void apply(){
        if(overlay==null||overlay.getLayoutParams()==null)return;
        float size=Math.max(0.3f,Math.min(1.5f,p.getInt("size",100)/100f));
        int color=selectedColor();
        int alpha=Math.max(20,Math.min(100,p.getInt("alpha",95)));
        for(TextView cell:cells){
            // Change real text/padding dimensions. Do not use View scaleX/scaleY:
            // transforms leave the WindowManager's measured bounds unchanged and
            // cause the size slider to behave backwards and the position to drift.
            cell.setTextSize(10f*size);
            int horizontal=Math.max(0,Math.round(1f*size));
            int vertical=Math.max(0,Math.round(1f*size));
            cell.setPadding(dp(horizontal),dp(vertical),dp(horizontal),dp(vertical));
            GradientDrawable chip=new GradientDrawable();
            chip.setColor(color);
            chip.setCornerRadius(dp(4f*size));
            cell.setBackground(chip);
            cell.setAlpha(alpha/100f);
            LinearLayout.LayoutParams child=(LinearLayout.LayoutParams)cell.getLayoutParams();
            if(child!=null){child.leftMargin=1;child.rightMargin=1;cell.setLayoutParams(child);}
        }

        // Measure the actual, untransformed window after applying the selected size.
        overlay.measure(View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        int[] screen=realScreenSize();
        int viewW=Math.max(1,overlay.getMeasuredWidth());
        int viewH=Math.max(1,overlay.getMeasuredHeight());
        // Migrate the previous percentage position once, preserving its approximate location.
        if(!p.contains("x_px")||!p.contains("y_px")){
            int oldX=Math.max(0,Math.min(100,p.getInt("x",50)));
            int oldY=Math.max(0,Math.min(100,p.getInt("y",50)));
            p.edit()
                .putInt("x_px",Math.round((screen[0]+viewW)*oldX/100f)-viewW)
                .putInt("y_px",Math.round((screen[1]+viewH)*oldY/100f)-viewH)
                .apply();
        }
        // Keep the complete overlay inside the real screen bounds.
        int maxX=Math.max(0,screen[0]-viewW);
        int maxY=Math.max(0,screen[1]-viewH);
        int x=Math.max(0,Math.min(maxX,p.getInt("x_px",0)));
        int y=Math.max(0,Math.min(maxY,p.getInt("y_px",0)));
        p.edit().putInt("x_px",x).putInt("y_px",y)
            .putInt("overlay_width_px",viewW).putInt("overlay_height_px",viewH)
            .putInt("screen_width_px",screen[0]).putInt("screen_height_px",screen[1]).apply();

        WindowManager.LayoutParams lp=(WindowManager.LayoutParams)overlay.getLayoutParams();
        lp.width=WindowManager.LayoutParams.WRAP_CONTENT;
        lp.height=WindowManager.LayoutParams.WRAP_CONTENT;
        lp.x=x;lp.y=y;
        lp.flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        if(p.getBoolean("locked",false))lp.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        try{wm.updateViewLayout(overlay,lp);}catch(Exception e){log("updateViewLayout failed: "+e);}
    }

    void rebuildOrder(){
        if(overlay==null)return;
        int[][] orders={{0,1,2,3},{0,2,1,3},{0,1,3,2},{0,2,3,1},{1,0,2,3},{1,2,0,3},{1,0,3,2},{1,2,3,0},{2,0,1,3},{2,1,0,3},{2,0,3,1},{2,1,3,0},{3,0,1,2},{3,1,0,2},{3,0,2,1},{3,1,2,0},{0,3,1,2},{0,3,2,1},{1,3,0,2},{1,3,2,0},{2,3,0,1},{2,3,1,0},{3,2,0,1},{3,2,1,0}};
        int[] order=orders[Math.max(0,Math.min(23,p.getInt("order",0)))];
        overlay.removeAllViews();
        for(int i=0;i<4;i++){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
            lp.leftMargin=1;lp.rightMargin=1;
            overlay.addView(cells[order[i]],lp);
        }
    }

    int readCpu(){
        try(BufferedReader r=new BufferedReader(new FileReader("/proc/stat"))){
            String line=r.readLine();
            if(line==null||!line.startsWith("cpu "))throw new IOException("unexpected /proc/stat content");
            String[] a=line.trim().split("\\s+");
            long total=0;for(int i=1;i<a.length;i++)total+=Long.parseLong(a[i]);
            long idle=Long.parseLong(a[4])+(a.length>5?Long.parseLong(a[5]):0);
            if(lastTotal<0){lastTotal=total;lastIdle=idle;}
            else {
                long dt=total-lastTotal,di=idle-lastIdle;lastTotal=total;lastIdle=idle;
                if(dt>0){cpuSource="system";return (int)Math.max(0,Math.min(100,100*(dt-di)/dt));}
            }
        }catch(Exception e){log("CPU total /proc/stat unavailable: "+e.getClass().getSimpleName()+": "+e.getMessage());}
        long wall=SystemClock.elapsedRealtime(),cpu=android.os.Process.getElapsedCpuTime();
        if(lastAppCpuMs<0){lastAppCpuMs=cpu;lastAppWallMs=wall;return -1;}
        long dc=cpu-lastAppCpuMs,dw=wall-lastAppWallMs;lastAppCpuMs=cpu;lastAppWallMs=wall;
        cpuSource="app";
        if(dw<=0)return -1;
        int cores=Math.max(1,Runtime.getRuntime().availableProcessors());
        return (int)Math.max(0,Math.min(100,Math.round(100.0*dc/(dw*cores))));
    }

    long readLongFile(String path){
        try(BufferedReader r=new BufferedReader(new FileReader(path))){
            String s=r.readLine();if(s==null)return Long.MIN_VALUE;
            return Long.parseLong(s.trim());
        }catch(Exception e){return Long.MIN_VALUE;}
    }

    // Returns mA. Some Android-compatible OEM layers expose CURRENT_NOW in mA,
    // while AOSP specifies microamps. Follow the adaptive unit detection used
    // by established battery-monitor apps instead of blindly dividing by 1000.
    long normalizeCurrentToMa(long raw){
        if(raw==Long.MIN_VALUE)return Long.MIN_VALUE;
        return Math.abs(raw)>=20000L?raw/1000L:raw;
    }

    long readUeventCurrent(File file){
        try(BufferedReader r=new BufferedReader(new FileReader(file))){
            String line;
            while((line=r.readLine())!=null){
                if(line.startsWith("POWER_SUPPLY_CURRENT_NOW=")||line.startsWith("POWER_SUPPLY_CURRENT_AVG=")){
                    String value=line.substring(line.indexOf('=')+1).trim();
                    return Long.parseLong(value);
                }
            }
        }catch(Exception ignored){}
        return Long.MIN_VALUE;
    }

    long readCurrentMilliAmps(BatteryManager bm){
        int apiValue=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        if(apiValue!=Integer.MIN_VALUE){
            currentSource="BatteryManager.CURRENT_NOW raw="+apiValue;
            return normalizeCurrentToMa(apiValue);
        }
        int average=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
        if(average!=Integer.MIN_VALUE){
            currentSource="BatteryManager.CURRENT_AVERAGE raw="+average;
            return normalizeCurrentToMa(average);
        }
        File root=new File("/sys/class/power_supply");
        File[] supplies=root.listFiles();
        if(supplies!=null){
            for(File supply:supplies){
                String n=supply.getName().toLowerCase();
                if(n.contains("battery")||n.equals("bms")||n.contains("fuel")){
                    for(String node:new String[]{"current_now","current_avg"}){
                        File f=new File(supply,node);
                        long v=readLongFile(f.getAbsolutePath());
                        if(v!=Long.MIN_VALUE){currentSource=f.getAbsolutePath()+" raw="+v;return normalizeCurrentToMa(v);}
                    }
                    File uevent=new File(supply,"uevent");
                    long v=readUeventCurrent(uevent);
                    if(v!=Long.MIN_VALUE){currentSource=uevent.getAbsolutePath()+" raw="+v;return normalizeCurrentToMa(v);}
                }
            }
        }
        // Huawei and other OEM kernels sometimes expose the current only in uevent.
        for(String path:new String[]{
            "/sys/class/power_supply/Battery/uevent",
            "/sys/class/power_supply/battery/uevent",
            "/sys/class/power_supply/bms/uevent"
        }){
            long v=readUeventCurrent(new File(path));
            if(v!=Long.MIN_VALUE){currentSource=path+" raw="+v;return normalizeCurrentToMa(v);}
        }
        currentSource="unavailable (BatteryManager unsupported; power_supply nodes denied or absent)";
        return Long.MIN_VALUE;
    }

    String runSmartPerf(String arguments,long timeoutMs){
        File out=null;
        try{
            out=File.createTempFile("spmon",".txt",getCacheDir());
            // Probe app PATH and common system locations. This does not elevate
            // the APK UID; it only detects whether the ROM exposes SmartPerf.
            String script="if command -v SP_daemon >/dev/null 2>&1; then exec SP_daemon "+arguments+"; fi; "+
                "for p in /system/bin/SP_daemon /system_ext/bin/SP_daemon /vendor/bin/SP_daemon /bin/SP_daemon; do "+
                "if [ -x \"$p\" ]; then exec \"$p\" "+arguments+"; fi; done; "+
                "echo 'SP_daemon executable is not visible to this app UID'; exit 127";
            ProcessBuilder pb=new ProcessBuilder("/system/bin/sh","-c",script);
            pb.redirectErrorStream(true);
            pb.redirectOutput(out);
            java.lang.Process proc=pb.start();
            boolean done=proc.waitFor(timeoutMs,TimeUnit.MILLISECONDS);
            if(!done){proc.destroyForcibly();smartPerfStatus="SmartPerf timeout: "+arguments;return "";}
            StringBuilder b=new StringBuilder();
            try(BufferedReader r=new BufferedReader(new FileReader(out))){
                String line;while((line=r.readLine())!=null&&b.length()<12000)b.append(line).append('\n');
            }
            String result=b.toString();
            smartPerfStatus="SmartPerf exit "+proc.exitValue()+": "+(result.trim().isEmpty()?"empty output":result.trim().replace('\n',' '));
            if(smartPerfStatus.length()>700)smartPerfStatus=smartPerfStatus.substring(0,700);
            return result;
        }catch(Exception e){
            smartPerfStatus="SmartPerf launch failed: "+e.getClass().getSimpleName()+": "+e.getMessage();
            return "";
        }finally{if(out!=null)try{out.delete();}catch(Exception ignored){}}
    }

    String parseFps(String output){
        Matcher fm=Pattern.compile("(?:^|\\s)fps\\s*[:=]\\s*(\\d+(?:\\.\\d+)?)",Pattern.CASE_INSENSITIVE|Pattern.MULTILINE).matcher(output==null?"":output);
        String last=null;
        while(fm.find())last=fm.group(1);
        return last;
    }

    void sampleSmartPerf(){
        long now=SystemClock.elapsedRealtime();
        if(now-lastSmartPerfAttempt<Math.max(8000,interval()*2)||!perfBusy.compareAndSet(false,true))return;
        lastSmartPerfAttempt=now;
        perfExecutor.execute(()->{
            try{
                // Current is a device-wide power metric. FPS uses Huawei's
                // current-page profiler mode, not the Android package name
                // passed to the app-specific -PKG/-f interface.
                String currentOut=runSmartPerf("-N 1 -p",5000);
                Matcher cm=Pattern.compile("currentNow\\s*[:=]\\s*(-?\\d+)",Pattern.CASE_INSENSITIVE).matcher(currentOut);
                if(cm.find()){
                    long raw=Long.parseLong(cm.group(1));
                    long ma=normalizeCurrentToMa(raw);
                    smartCurrentText=(ma>0?"+":"")+ma;
                    currentSource="SmartPerf currentNow raw="+raw;
                }
                // Try both documented HarmonyOS FPS collectors.
                String fpsOut=runSmartPerf("-profilerfps 3",5500);
                String lastFps=parseFps(fpsOut);
                if(lastFps==null){
                    String alternateOut=runSmartPerf("-ohtestfps 3",5500);
                    String alternateFps=parseFps(alternateOut);
                    if(alternateFps!=null){lastFps=alternateFps;fpsOut=alternateOut;}
                    else fpsOut=fpsOut+"\n[alternate -ohtestfps] "+alternateOut;
                }
                if(lastFps!=null)smartFpsText=lastFps;
                if(smartCurrentText.equals("--")&&smartFpsText.equals("--"))
                    log("SmartPerf probe: "+smartPerfStatus+"; current output="+currentOut+"; fps output="+fpsOut);
                else log("SmartPerf data: current="+smartCurrentText+" mA; fps="+smartFpsText+"; "+smartPerfStatus);
            }catch(Exception e){smartPerfStatus="SmartPerf parse error: "+e.getMessage();log(smartPerfStatus);}
            finally{perfBusy.set(false);}
        });
    }

    void updateData(){
        sampleSmartPerf();
        int cpu=readCpu();
        ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();
        ((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
        long total=mi.totalMem,used=total-mi.availMem;
        int mem=total>0?(int)(used*100/total):0;
        BatteryManager bm=(BatteryManager)getSystemService(BATTERY_SERVICE);
        long current=readCurrentMilliAmps(bm);
        Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int state=battery==null?-1:battery.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
        String currentText="--";
        if(current!=Long.MIN_VALUE){
            currentText=(current>0?"+":current<0?"-":"")+Math.abs(current);
        }
        cells[0].setText("CPU "+(cpu<0?"--":cpu+"%"));
        cells[1].setText("RAM "+mem+"%");
        String shownCurrent=!smartCurrentText.equals("--")?smartCurrentText:currentText;
        cells[2].setText("mA "+shownCurrent);
        cells[3].setText("FPS "+smartFpsText);
        long now=System.currentTimeMillis();
        if(now-lastDiagnostic>10000){
            log("sample cpu="+cpu+" cpu_source="+cpuSource+" mem="+mem+
                " current_uA="+current+" current_source="+currentSource+
                " battery_status="+state+" fps="+smartFpsText+" smartperf_status="+smartPerfStatus+"; refresh="+interval()+"ms");
            lastDiagnostic=now;
        }
    }

    void log(String s){
        String old=p.getString("logs","");
        String all=old+System.currentTimeMillis()+" "+s+"\\n";
        if(all.length()>12000)all=all.substring(all.length()-12000);
        p.edit().putString("logs",all).apply();
    }

    @Override public int onStartCommand(Intent i,int f,int id){return START_STICKY;}
    @Override public void onDestroy(){
        h.removeCallbacksAndMessages(null);
        try{perfExecutor.shutdownNow();}catch(Exception ignored){}
        try{unregisterReceiver(receiver);}catch(Exception ignored){}
        if(overlay!=null)try{wm.removeView(overlay);}catch(Exception ignored){}
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}