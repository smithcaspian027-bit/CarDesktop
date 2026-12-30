package com.batteryoverlay;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    LinearLayout root; TextView status; android.content.SharedPreferences p;
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    @Override public void onCreate(Bundle b){super.onCreate(b); p=getSharedPreferences("overlay",0); build();}
    TextView text(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(15);t.setTextColor(Color.BLACK);t.setPadding(dp(8),dp(7),dp(8),dp(7));return t;}
    void build(){
        ScrollView sc=new ScrollView(this); root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(14),dp(16),dp(24));sc.addView(root);
        TextView title=text("BatteryOverlay / 电流与性能悬浮窗");title.setTextSize(22);root.addView(title);
        root.addView(text("Android 10–17 · 鸿蒙卓易通适配测试版 / Compatibility test build"));
        status=text("悬浮权限："+(Settings.canDrawOverlays(this)?"已授权":"未授权"));root.addView(status);
        button("授予悬浮窗权限 / Overlay permission",()->{Intent i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+getPackageName()));startActivity(i);});
        button("开启悬浮窗 / Start overlay",()->{if(!Settings.canDrawOverlays(this)){toast("请先授予悬浮窗权限");return;}startService(new Intent(this,OverlayService.class));toast("已请求启动悬浮窗");});
        button("关闭悬浮窗 / Stop overlay",()->stopService(new Intent(this,OverlayService.class)));
        button("锁定/解锁点击穿透 / Toggle click-through lock",()->{p.edit().putBoolean("locked",!p.getBoolean("locked",false)).apply();sendUpdate();});
        button("复位位置 / Reset position",()->{p.edit().putInt("x_px",0).putInt("y_px",0).apply();sendUpdate();});
        button("切换数据排列顺序 / Cycle data order",()->{p.edit().putInt("order",(p.getInt("order",0)+1)%24).apply();sendUpdate();});
        section("悬浮窗外观 / Appearance");
        seek("大小 / Size","size",30,150,100,"%"); seek("透明度 / Opacity","alpha",20,100,95,"%");
        pixelSeek("X 轴 / X position（像素；0=左边缘）","x_px",true);
        pixelSeek("Y 轴 / Y position（像素；0=顶部边缘）","y_px",false);
        section("底色 / Background");
        String[] names={"深灰 / Dark","黑色 / Black","蓝色 / Blue","绿色 / Green","紫色 / Purple","自定义 / Custom HSV"};
        int[] colors={0xff20242b,Color.BLACK,0xff173b66,0xff174b38,0xff49305e,0xff20242b};
        Spinner sp=new Spinner(this);sp.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));sp.setSelection(p.getInt("preset",0));root.addView(sp);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){} public void onItemSelected(android.widget.AdapterView<?> a,View v,int pos,long id){p.edit().putInt("preset",pos).putInt("color",colors[pos]).apply();sendUpdate();}});
        seek("色相 / Hue","hue",0,360,210,"°");seek("鲜艳度 / Saturation","sat",0,100,20,"%");seek("亮度 / Value","val",0,100,15,"%");
        section("刷新频率 / Refresh interval");
        String[] rates={"0.5 秒","0.75 秒","1 秒","1.5 秒","2 秒","3 秒","4 秒","5 秒"};
        Spinner rs=new Spinner(this);rs.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,rates));rs.setSelection(p.getInt("refresh",2));root.addView(rs);
        rs.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){}public void onItemSelected(android.widget.AdapterView<?> a,View v,int pos,long id){p.edit().putInt("refresh",pos).apply();sendUpdate();}});
        CheckBox fixed=new CheckBox(this);fixed.setText("固定以上的设置锁定 / Lock settings");fixed.setChecked(p.getBoolean("fixed",false));root.addView(fixed);fixed.setOnCheckedChangeListener((v,c)->p.edit().putBoolean("fixed",c).apply());
        section("日志 / Diagnostics");
        button("查看并复制日志 / View & copy logs",()->{String saved=p.getString("logs","");final String logText=saved.isEmpty()?"暂无日志 / No logs yet":saved;new AlertDialog.Builder(this).setTitle("运行日志 / Logs").setMessage(logText).setPositiveButton("复制 / Copy",(d,w)->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("BatteryOverlay logs",logText));toast("已复制");}).setNegativeButton("关闭",null).show();});
        button("刷新日志 / Refresh logs",()->{status.setText("悬浮权限："+(Settings.canDrawOverlays(this)?"已授权":"未授权")+" · 日志已刷新");});
        button("清空日志 / Clear logs",()->p.edit().putString("logs","").apply());
        root.addView(text("说明：优先尝试鸿蒙 SmartPerf SP_daemon 读取电流和 FPS；若系统未开放该命令或权限不足，日志会记录原因。不会用屏幕刷新率冒充 FPS。/ Probes Huawei SmartPerf; unavailable access is logged."));
        setContentView(sc);
    }
    void section(String s){TextView t=text(s);t.setTextSize(18);t.setBackgroundColor(0xffeeeeee);root.addView(t);}
    void button(String s,Runnable r){Button b=new Button(this);b.setText(s);root.addView(b);b.setOnClickListener(v->r.run());}
    void seek(String label,String key,int min,int max,int def,String suffix){TextView t=text(label+"："+p.getInt(key,def)+suffix);root.addView(t);SeekBar bar=new SeekBar(this);bar.setMax(max-min);bar.setProgress(p.getInt(key,def)-min);root.addView(bar);bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int n,boolean u){int val=n+min;t.setText(label+"："+val+suffix);if(u){p.edit().putInt(key,val).apply();sendUpdate();}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});}
    void pixelSeek(String label,String key,boolean horizontal){
        android.util.DisplayMetrics dm=new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        final int extent=horizontal?dm.widthPixels:dm.heightPixels;
        int overlayExtent=p.getInt(horizontal?"overlay_width_px":"overlay_height_px",1);
        final int min=0,max=Math.max(0,extent-overlayExtent);
        String oldKey=horizontal?"x":"y";
        int fallback=Math.max(0,Math.min(max,Math.round((p.getInt(oldKey,0)/100f)*max)));
        int value=Math.max(min,Math.min(max,p.getInt(key,fallback)));
        TextView t=text(label+"："+value+" px");root.addView(t);
        SeekBar bar=new SeekBar(this);bar.setMax(max-min);
        bar.setProgress(Math.max(0,Math.min(max-min,value-min)));root.addView(bar);
        LinearLayout precise=new LinearLayout(this);
        precise.setOrientation(LinearLayout.HORIZONTAL);
        EditText entry=new EditText(this);
        entry.setSingleLine(true);
        entry.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        entry.setText(String.valueOf(value));
        entry.setSelectAllOnFocus(true);
        precise.addView(entry,new LinearLayout.LayoutParams(0,-2,1));
        Button minus10=new Button(this);minus10.setText("-10");
        Button minus1=new Button(this);minus1.setText("-1");
        Button plus1=new Button(this);plus1.setText("+1");
        Button plus10=new Button(this);plus10.setText("+10");
        precise.addView(minus10);precise.addView(minus1);precise.addView(plus1);precise.addView(plus10);
        root.addView(precise);
        final int[] current={value};
        Runnable save=()->{
            try{
                int px=Integer.parseInt(entry.getText().toString().trim());
                current[0]=Math.max(min,Math.min(max,px));
                p.edit().putInt(key,current[0]).apply();
                t.setText(label+"："+current[0]+" px");
                bar.setProgress(current[0]-min);
                if(!entry.getText().toString().equals(String.valueOf(current[0])))entry.setText(String.valueOf(current[0]));
                sendUpdate();
            }catch(Exception ignored){}
        };
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user){
                if(user){current[0]=n+min;entry.setText(String.valueOf(current[0]));t.setText(label+"："+current[0]+" px");p.edit().putInt(key,current[0]).apply();sendUpdate();}
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        entry.setOnEditorActionListener((v,action,event)->{save.run();entry.clearFocus();return true;});
        entry.setOnFocusChangeListener((v,focused)->{if(!focused)save.run();});
        View.OnClickListener adjust=v->{
            int delta=v==minus10?-10:v==minus1?-1:v==plus1?1:10;
            current[0]=Math.max(min,Math.min(max,current[0]+delta));
            entry.setText(String.valueOf(current[0]));
            t.setText(label+"："+current[0]+" px");
            p.edit().putInt(key,current[0]).apply();
            bar.setProgress(current[0]-min);
            sendUpdate();
        };
        minus10.setOnClickListener(adjust);minus1.setOnClickListener(adjust);
        plus1.setOnClickListener(adjust);plus10.setOnClickListener(adjust);
    }
    void sendUpdate(){sendBroadcast(new Intent("com.batteryoverlay.UPDATE"));}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override protected void onResume(){super.onResume();if(status!=null)status.setText("悬浮权限："+(Settings.canDrawOverlays(this)?"已授权":"未授权"));}
}
