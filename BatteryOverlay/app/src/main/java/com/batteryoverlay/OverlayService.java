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

public class OverlayService extends Service {
    WindowManager wm;
    LinearLayout overlay;
    TextView[] cells;
    Handler h=new Handler(Looper.getMainLooper());
    Runnable tick;
    android.content.SharedPreferences p;
    long lastTotal=-1,lastIdle=-1,lastDiagnostic=0;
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
        overlay=new LinearLayout(this);
        overlay.setOrientation(LinearLayout.HORIZONTAL);
        overlay.setGravity(Gravity.CENTER_VERTICAL);
        // Keep the background tightly fitted to the text; avoid the large empty bands.
        overlay.setPadding(dp(2),dp(1),dp(2),dp(1));
        cells=new TextView[4];
        String[] labels={"CPU --","RAM --","电流 -- mA","FPS --"};
        for(int i=0;i<4;i++){
            TextView t=new TextView(this);
            t.setText(labels[i]);t.setTextColor(Color.WHITE);t.setTextSize(12);
            t.setIncludeFontPadding(false);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(dp(2),0,dp(2),0);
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
        // Real metrics include the status/navigation-bar areas, unlike app content metrics.
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels,dm.heightPixels};
    }

    void apply(){
        if(overlay==null||overlay.getLayoutParams()==null)return;
        int preset=p.getInt("preset",0),color=p.getInt("color",0xff20242b);
        if(preset==5){
            float hue=p.getInt("hue",210),sat=p.getInt("sat",20)/100f,val=p.getInt("val",15)/100f;
            color=Color.HSVToColor(new float[]{hue,sat,val});
        }
        GradientDrawable bg=new GradientDrawable();bg.setColor(color);bg.setCornerRadius(dp(5));
        overlay.setBackground(bg);
        overlay.setAlpha(p.getInt("alpha",95)/100f);

        float scale=Math.max(0.3f,Math.min(1.5f,p.getInt("size",100)/100f));
        // Compensate text size for the view transform so the text remains legible
        // when the user shrinks the background container.
        for(TextView cell:cells)cell.setTextSize(12f/scale);
        overlay.setScaleX(scale);overlay.setScaleY(scale);
        overlay.measure(View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        int[] screen=realScreenSize();
        int viewW=Math.max(1,Math.round(overlay.getMeasuredWidth()*scale));
        int viewH=Math.max(1,Math.round(overlay.getMeasuredHeight()*scale));

        // Slider endpoints intentionally extend one complete overlay-size beyond
        // each display edge: 0 = fully beyond left/top, 100 = fully beyond right/bottom.
        int px=Math.max(0,Math.min(100,p.getInt("x",50)));
        int py=Math.max(0,Math.min(100,p.getInt("y",50)));
        int x=Math.round((screen[0]+viewW)*px/100f)-viewW;
        int y=Math.round((screen[1]+viewH)*py/100f)-viewH;

        WindowManager.LayoutParams lp=(WindowManager.LayoutParams)overlay.getLayoutParams();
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
            overlay.addView(cells[order[i]]);
            if(i<3){View sep=new View(this);sep.setBackgroundColor(0xff777777);overlay.addView(sep,new LinearLayout.LayoutParams(dp(1),dp(14)));}
        }
    }

    int readCpu(){
        try(BufferedReader r=new BufferedReader(new FileReader("/proc/stat"))){
            String s=r.readLine();
            if(s==null||!s.startsWith("cpu "))throw new IOException("unexpected /proc/stat content");
            String[] a=s.trim().split("\\s+");
            long total=0;for(int i=1;i<a.length;i++)total+=Long.parseLong(a[i]);
            long idle=Long.parseLong(a[4])+(a.length>5?Long.parseLong(a[5]):0);
            if(lastTotal<0){lastTotal=total;lastIdle=idle;return -1;}
            long dt=total-lastTotal,di=idle-lastIdle;lastTotal=total;lastIdle=idle;
            return dt>0?(int)Math.max(0,Math.min(100,100*(dt-di)/dt)):-1;
        }catch(Exception e){log("CPU source /proc/stat failed: "+e.getClass().getSimpleName()+": "+e.getMessage());return -1;}
    }

    long readLongFile(String path){
        try(BufferedReader r=new BufferedReader(new FileReader(path))){
            String s=r.readLine();if(s==null)return Long.MIN_VALUE;
            return Long.parseLong(s.trim());
        }catch(Exception e){return Long.MIN_VALUE;}
    }

    long readCurrentMicroamps(BatteryManager bm){
        int apiValue=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        if(apiValue!=Integer.MIN_VALUE && apiValue!=0)return apiValue;
        String[] candidates={
            "/sys/class/power_supply/battery/current_now",
            "/sys/class/power_supply/Battery/current_now",
            "/sys/class/power_supply/bms/current_now",
            "/sys/class/power_supply/battery/current_avg",
            "/sys/class/power_supply/Battery/current_avg"
        };
        for(String path:candidates){
            long v=readLongFile(path);
            if(v!=Long.MIN_VALUE && v!=0)return v;
        }
        File dir=new File("/sys/class/power_supply");
        File[] supplies=dir.listFiles();
        if(supplies!=null)for(File supply:supplies){
            String n=supply.getName().toLowerCase();
            if(n.contains("battery")||n.equals("bms")){
                for(String file:new String[]{"current_now","current_avg"}){
                    long v=readLongFile(new File(supply,file).getAbsolutePath());
                    if(v!=Long.MIN_VALUE && v!=0)return v;
                }
            }
        }
        return apiValue==0?0:Long.MIN_VALUE;
    }

    void updateData(){
        int cpu=readCpu();
        ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();
        ((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
        long total=mi.totalMem,used=total-mi.availMem;
        int mem=total>0?(int)(used*100/total):0;
        BatteryManager bm=(BatteryManager)getSystemService(BATTERY_SERVICE);
        long current=readCurrentMicroamps(bm);
        Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int state=battery==null?-1:battery.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
        String currentText="--";
        if(current!=Long.MIN_VALUE){
            long magnitude=Math.abs(current)/1000L;
            boolean charging=state==BatteryManager.BATTERY_STATUS_CHARGING||state==BatteryManager.BATTERY_STATUS_FULL;
            currentText=(charging?"+":"-")+magnitude;
        }
        cells[0].setText("CPU "+(cpu<0?"--":cpu+"%"));
        cells[1].setText("RAM "+mem+"%");
        cells[2].setText("电流 "+currentText+" mA");
        // A third-party app cannot label display refresh rate as real application FPS.
        // Keep unavailable explicit until a permitted SurfaceFlinger frame source exists.
        cells[3].setText("FPS --");
        long now=System.currentTimeMillis();
        if(now-lastDiagnostic>10000){
            log("sample cpu="+cpu+" mem="+mem+" current_uA="+current+" battery_status="+state+" fps=unavailable; refresh="+interval()+"ms");
            lastDiagnostic=now;
        }
    }

    void log(String s){
        String old=p.getString("logs","");
        String line=System.currentTimeMillis()+" "+s+"\n";
        String all=old+line;if(all.length()>12000)all=all.substring(all.length()-12000);
        p.edit().putString("logs",all).apply();
    }

    @Override public int onStartCommand(Intent i,int f,int id){return START_STICKY;}
    @Override public void onDestroy(){
        h.removeCallbacksAndMessages(null);
        try{unregisterReceiver(receiver);}catch(Exception ignored){}
        if(overlay!=null)try{wm.removeView(overlay);}catch(Exception ignored){}
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}