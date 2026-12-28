package nz.co.fordwalls.speedometer;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.*;
import android.media.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity implements LocationListener {
    private static final int PERMISSION=41,NOTIFICATION_PERMISSION=42;
    private static final long STALE=5000;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private LocationManager lm;
    private android.content.SharedPreferences prefs;
    private Dashboard dash;
    private RoadLimitBadge roadBadge;
    private AppUpdater updater;
    private LinearLayout controls;
    private Button modeBtn, lockBtn, settingsBtn, vehicleBtn, performanceBtn, runBtn, floatBtn, historyBtn, moreBtn;
    private String testId;
    private boolean handingOff=false;
    private static java.lang.ref.WeakReference<MainActivity> current=new java.lang.ref.WeakReference<>(null);
    static boolean isTracking(){MainActivity a=current.get();return a!=null&&a.running&&!a.handingOff&&!a.isFinishing();}
    static void closeForWidget(){MainActivity a=current.get();if(a==null||a.isDestroyed()||a.isFinishing())return;if(a.running&&!a.handingOff){a.running=false;a.handler.removeCallbacks(a.tick);a.clearSpeedNotice();if(a.lm!=null)a.lm.removeUpdates(a);a.save();}a.handingOff=true;a.finishAndRemoveTask();}
    private static java.lang.ref.WeakReference<MainActivity> pendingOverlay=new java.lang.ref.WeakReference<>(null);
    private boolean performance=false;
    private final PerformanceRun run=new PerformanceRun();
    private static final String ALL_TIME="all-time";
    private String vehicleId="default",vehicleName="General";
    private DrivingStats lifetime=new DrivingStats(),otherLifetime=new DrivingStats();
    private double otherTotal;
    private static final int SAVED=0,SESSION=1,DAILY=2;
    private int statView=SESSION;
    private DailyStats daily;
    private DrivingStats savedAverageMoving=new DrivingStats();
    private boolean movingAverage(){return prefs.getBoolean("averageMovingOnly",false);}
    private String statViewName(){return statView==SESSION?"SESSION":statView==DAILY?"DAILY":ALL_TIME.equals(vehicleId)?"LIFETIME":"SAVED";}
    private boolean miles=false, mph=false;
    private double totalMetres=0;
    private long lastSave=0;
    private JSONArray vehicles=new JSONArray();
    private int mode, theme, range, limit;
    private boolean awake, night, locked, alerts, autoUpdate, running, checking, colourBands;
    private long trackingSinceMs,noticeAt;
    private String noticeKey="";
    private SpeedBands bands=SpeedBands.defaults();
    private double speed=Double.NaN, max=0, metres=0, averageMetres=0, validSeconds=0, prevSpeed=Double.NaN;
    private long tripResetMs,avgResetMs,maxResetMs;
    private long fixMs=0, prevMs=0, lastBeep=0;
    private float accuracy=Float.NaN, bearing=Float.NaN;
    private double altitude=Double.NaN;
    private ToneGenerator tone;
    private String gps="Waiting for GPS";
    private final Runnable tick=new Runnable(){public void run(){
        if(!running)return;
        if(fixMs>0 && SystemClock.elapsedRealtime()-fixMs>STALE){invalidateFix("GPS signal lost");}
        dash.invalidate();if(roadBadge!=null)roadBadge.invalidate();publishSpeedNotice();
        handler.postDelayed(this,250);
    }};
    private final Runnable dailyRefresh=new Runnable(){public void run(){
        if(daily!=null&&daily.ensure(System.currentTimeMillis())&&dash!=null)dash.invalidate();
        scheduleDailyRefresh();
    }};
    private void scheduleDailyRefresh(){
        handler.removeCallbacks(dailyRefresh);
        long now=System.currentTimeMillis();
        long next=DailyWindow.next(now,java.time.ZoneId.systemDefault(),DailyStats.resetMinute(prefs));
        handler.postDelayed(dailyRefresh,Math.max(1,Math.min(60000,next-now)));
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        current=new java.lang.ref.WeakReference<>(this);
        prefs=getSharedPreferences("settings",MODE_PRIVATE);
        updater=new AppUpdater(this,this::preUpdateBackup);
        mph=prefs.getBoolean("speedMph",false);
        mode=prefs.getInt("mode",0); theme=prefs.getInt("theme",0); range=normaliseRange(prefs.getInt("range",200));
        limit=prefs.getInt("limit",90); awake=prefs.getBoolean("awake",true); night=prefs.getBoolean("night",false);
        alerts=prefs.getBoolean("alerts",false); autoUpdate=prefs.getBoolean("autoUpdate",true);
        colourBands=prefs.getBoolean("colourBands",true); bands=SpeedBands.decode(prefs.getString("bands",""));
        metres=prefs.getFloat("metres",0); averageMetres=metres; validSeconds=prefs.getFloat("seconds",0); max=prefs.getFloat("max",0);
        loadVehicles();
        if(!FloatingSpeedService.isActive())SessionHistory.restart(prefs,SystemClock.elapsedRealtime());
        lm=(LocationManager)getSystemService(LOCATION_SERVICE);
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.BLACK);
        roadBadge=new RoadLimitBadge(this,prefs,()->vehicleId);root.addView(roadBadge,new LinearLayout.LayoutParams(-1,dp(48)));
        dash=new Dashboard(); root.addView(dash,new LinearLayout.LayoutParams(-1,0,1));
        controls=new LinearLayout(this); controls.setGravity(Gravity.CENTER); controls.setPadding(dp(6),dp(3),dp(6),dp(8));
        modeBtn=button("MODE"); lockBtn=button("LOCK"); settingsBtn=button("SETTINGS");
        vehicleBtn=button("VEHICLE");performanceBtn=button("TESTS");runBtn=button("ARM");floatBtn=button("FLOAT");historyBtn=button("HISTORY");moreBtn=button("MORE");
        for(Button b:new Button[]{vehicleBtn,floatBtn,performanceBtn,runBtn,historyBtn,lockBtn,moreBtn}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(49),1);lp.setMargins(dp(2),0,dp(2),0);controls.addView(b,lp);}
        root.addView(controls,new LinearLayout.LayoutParams(-1,-2)); setContentView(root);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=28 && insets.getDisplayCutout()!=null){
                DisplayCutout cut=insets.getDisplayCutout();
                v.setPadding(cut.getSafeInsetLeft(),cut.getSafeInsetTop(),cut.getSafeInsetRight(),cut.getSafeInsetBottom());
            }else v.setPadding(0,0,0,0);
            return insets;
        });root.requestApplyInsets();
        modeBtn.setOnClickListener(v->cycle());
        moreBtn.setOnClickListener(v->showMoreControls());
        lockBtn.setOnClickListener(v->{if(!locked){locked=true;refreshControls();}else Toast.makeText(this,"Hold to unlock",Toast.LENGTH_SHORT).show();});
        lockBtn.setOnLongClickListener(v->{locked=false;refreshControls();return true;});
        settingsBtn.setOnClickListener(v->settings());
        // Dashboard handles horizontal gestures and individual statistic taps itself.
        vehicleBtn.setOnClickListener(v->chooseVehicle());
        floatBtn.setOnClickListener(v->overlaySettings());
        historyBtn.setOnClickListener(v->{if(performance)showTestHistory();else showSessionHistory();});
        performanceBtn.setOnClickListener(v->{
            if(locked)return;
            if(performance){run.finish("Test ended");archiveTest();performance=false;refreshControls();}
            else new AlertDialog.Builder(this).setTitle("Performance tests").setMessage("Closed course only. Secure your phone and set up while stationary. GPS results are estimates, not certified timing.").setNegativeButton("Cancel",null).setPositiveButton("Open tests",(d,w)->{performance=true;refreshControls();}).show();
        });
        runBtn.setOnClickListener(v->{
            if(locked||!performance)return;
            if(run.active()){run.finish("Test ended");archiveTest();}
            else if(!Double.isFinite(speed)||speed>1.6||SystemClock.elapsedRealtime()-fixMs>2000)Toast.makeText(this,"Stop and wait for fresh GPS before arming.",Toast.LENGTH_LONG).show();
            else{archiveTest();testId=PerformanceHistory.newId();run.arm();}
            refreshControls();
        });
        applyScreen();refreshControls();
        if(!SpeedWidget.paused(this)&&!precise())requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},PERMISSION);
        handler.postDelayed(()->{if(!isFinishing()&&!isDestroyed())updater.startup();},1200);
    }
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private Button button(String s){Button b=new Button(this); b.setText(s);b.setTextSize(12);return b;}
    private int accent(){return theme==1?0xff48baff:theme==2?0xffeff3f7:0xffffa51c;}
    private double displayedKmh(){return DemoSession.active()?DemoSession.speed():speed;}
    private int speedColour(){
        double value=displayedKmh();if(!Double.isFinite(value))return 0xffa7b5c7;
        int mapped=RoadLimits.effective(prefs,vehicleId);if(mapped>0&&prefs.getBoolean("roadAutoColour",false))return RoadLimitBadge.speedColour(value,mapped);
        return colourBands?bands.displayColour(value,mph):accent();
    }
    private double displaySpeed(double kmh){return SpeedBands.display(kmh,mph);}
    private String speedUnit(){return SpeedBands.unit(mph);}
    private int secondary(){return theme==0?0xffff6262:0xffa7b5c7;}
    private boolean minimalMode(){return !performance&&(mode==2||mode==3);}
    private void refreshControls(){
        // GONE returns the toolbar space to the speed display; swipe navigates modes.
        controls.setVisibility(minimalMode()?View.GONE:View.VISIBLE);
        if(roadBadge!=null){roadBadge.setVisibility(RoadLimits.enabled(prefs)&&!performance&&!DemoSession.active()?View.VISIBLE:View.GONE);roadBadge.invalidate();}
        modeBtn.setText(mode==0?"DIGITAL":mode==1?"ANALOGUE":mode==2?"MIN\nDIGITAL":"MIN\nANALOGUE");
        lockBtn.setText(locked?"HOLD TO UNLOCK":"LOCK");
        floatBtn.setText(FloatingSpeedService.hasOverlay()?"FLOAT ON":"FLOAT");
        modeBtn.setEnabled(!locked); settingsBtn.setEnabled(!locked&&!DemoSession.active());vehicleBtn.setEnabled(!locked&&!DemoSession.active());performanceBtn.setEnabled(!locked&&!DemoSession.active());runBtn.setEnabled(!locked&&!SpeedWidget.paused(this));floatBtn.setEnabled(!locked&&!handingOff&&!SpeedWidget.paused(this)&&!DemoSession.active());
        floatBtn.setVisibility(performance?View.GONE:View.VISIBLE);vehicleBtn.setVisibility(performance?View.GONE:View.VISIBLE);
        moreBtn.setVisibility(performance?View.GONE:View.VISIBLE);moreBtn.setEnabled(!locked);
        historyBtn.setVisibility(performance?View.VISIBLE:View.GONE);historyBtn.setEnabled(!locked&&!run.active()&&!DemoSession.active());
        performanceBtn.setVisibility(performance?View.VISIBLE:View.GONE);
        runBtn.setVisibility(performance?View.VISIBLE:View.GONE);performanceBtn.setText(performance?"BACK":"TESTS");runBtn.setText(run.active()?"STOP":"ARM");
        for(Button b:new Button[]{modeBtn,lockBtn,settingsBtn,vehicleBtn,performanceBtn,runBtn,floatBtn,historyBtn,moreBtn}){
            b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(2),0,dp(2),0);b.setTextSize(12);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setLetterSpacing(.025f);b.setTextColor(b.isEnabled()?accent():0xff65707c);b.setBackgroundTintList(null);b.setBackground(controlBackground(b==modeBtn||b==lockBtn&&locked||b==floatBtn&&FloatingSpeedService.hasOverlay()));
        }
        if(running&&!handingOff)FloatingSpeedService.showDashboardReading(speed,mph,speedColour());
        dash.invalidate();
    }
    // Shared, responsive FW panels: fixed actions, bounded scrolling content, no platform grey shell.
    private TextView panelText(LinearLayout parent,String value,int size,int colour,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(colour);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));parent.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;
    }
    private LinearLayout panelColumn(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    private GradientDrawable roundedPanel(int colour,int stroke,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(colour);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;
    }
    private LinearLayout panelCard(LinearLayout parent){
        LinearLayout card=panelColumn();card.setPadding(dp(14),dp(10),dp(14),dp(10));
        card.setBackground(roundedPanel(Color.BLACK,0xff28343f,16));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(5));parent.addView(card,lp);return card;
    }
    private final class FwPanel {
        final Dialog dialog=new Dialog(MainActivity.this);
        final LinearLayout root=panelColumn(),body=panelColumn(),actions=panelColumn();
        FwPanel(String title,String subtitle,boolean sheet){
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            root.setPadding(dp(18),dp(16),dp(18),dp(12));
            root.setBackground(roundedPanel(Color.BLACK,0xff28343f,24));
            if(sheet){View handle=new View(MainActivity.this);handle.setBackground(roundedPanel(0xff4d5e6c,0,3));LinearLayout.LayoutParams h=new LinearLayout.LayoutParams(dp(36),dp(4));h.gravity=Gravity.CENTER_HORIZONTAL;h.bottomMargin=dp(12);root.addView(handle,h);}
            panelText(root,title,21,0xffedf3f8,true);
            if(subtitle!=null){TextView t=panelText(root,subtitle,13,0xffaebdca,false);t.setPadding(0,dp(4),0,dp(8));}
            else root.setPadding(dp(18),dp(18),dp(18),dp(12));
            ScrollView sc=new ScrollView(MainActivity.this){
                @Override protected void onMeasure(int w,int h){
                    int screen=getResources().getDisplayMetrics().heightPixels;
                    int limit=Math.max(dp(100),Math.min(dp(570),screen-dp(200)));
                    int available=View.MeasureSpec.getMode(h)==View.MeasureSpec.UNSPECIFIED?limit:Math.min(limit,View.MeasureSpec.getSize(h));
                    super.onMeasure(w,View.MeasureSpec.makeMeasureSpec(available,View.MeasureSpec.AT_MOST));
                }
            };
            sc.setFillViewport(false);sc.setVerticalScrollBarEnabled(false);sc.addView(body,new ScrollView.LayoutParams(-1,-2));root.addView(sc,new LinearLayout.LayoutParams(-1,-2));
            root.addView(actions,new LinearLayout.LayoutParams(-1,-2));dialog.setContentView(root);
            dialog.setCanceledOnTouchOutside(true);
            Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.58f);w.setGravity(sheet?Gravity.BOTTOM:Gravity.CENTER);}
        }
        void show(){
            dialog.show();Window w=dialog.getWindow();
            if(w!=null){int width=Math.min(dp(520),getResources().getDisplayMetrics().widthPixels-dp(24));w.setLayout(width,-2);}
        }
        void close(){dialog.dismiss();}
    }
    private Button panelButton(LinearLayout parent,String label,boolean primary,Runnable action){
        Button b=button(label);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(primary?0xff071018:0xffe3edf4);
        b.setBackgroundTintList(null);b.setBackground(primary?roundedPanel(accent(),0,14):controlBackground(false));
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(10),dp(8),dp(10),dp(8));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(parent.getOrientation()==LinearLayout.HORIZONTAL?0:-1,-2,parent.getOrientation()==LinearLayout.HORIZONTAL?1:0);
        lp.setMargins(dp(3),dp(5),dp(3),dp(2));parent.addView(b,lp);b.setOnClickListener(v->action.run());return b;
    }
    private void menuRow(FwPanel panel,String symbol,String title,String subtitle,Button action){
        if(!action.isEnabled())return;
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(11),dp(12),dp(11));
        row.setBackground(controlBackground(false));row.setMinimumHeight(dp(62));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(4),0,dp(4));panel.body.addView(row,lp);
        TextView icon=new TextView(this);icon.setText(symbol);icon.setTextSize(23);icon.setTextColor(accent());icon.setGravity(Gravity.CENTER);
        row.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(40)));
        LinearLayout words=panelColumn();words.setPadding(dp(10),0,dp(6),0);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        panelText(words,title,16,0xffedf3f8,true);panelText(words,subtitle,12,0xffaebdca,false);
        TextView chevron=new TextView(this);chevron.setText("›");chevron.setTextSize(24);chevron.setTextColor(0xffaebdca);row.addView(chevron);
        row.setContentDescription(title+". "+subtitle);row.setFocusable(true);row.setOnClickListener(v->{panel.close();if(!locked&&action.isEnabled())action.performClick();});
    }
    private void showMoreControls(){
        if(locked||performance)return;
        FwPanel panel=new FwPanel("Controls","Choose a function",true);
        menuRow(panel,"◉","Display mode","Current: "+(mode==0?"Digital":"Analogue"),modeBtn);
        menuRow(panel,"↶","Session history","Recent driving sessions",historyBtn);
        if(!DemoSession.active())menuRow(panel,"⏱","Performance tests","Closed-course timing",performanceBtn);
        menuRow(panel,"⚙","Settings","Display, tracking and widgets",settingsBtn);
        panelButton(panel.actions,"Close",false,panel::close);panel.show();
    }
    private GradientDrawable controlFace(int fill,int stroke){
        return roundedPanel(fill,stroke,17);
    }
    private StateListDrawable controlBackground(boolean selected){
        StateListDrawable d=new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed},controlFace(0xff101010,accent()));
        d.addState(new int[]{-android.R.attr.state_enabled},controlFace(Color.BLACK,0xff202831));
        d.addState(new int[]{},controlFace(Color.BLACK,selected?accent():0xff222c35));return d;
    }
    private void applyScreen(){
        if(awake&&(!SpeedWidget.paused(this)||DemoSession.active()))getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams p=getWindow().getAttributes(); p.screenBrightness=night?0.18f:-1f; getWindow().setAttributes(p);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration configuration){
        super.onConfigurationChanged(configuration);
        applyScreen();dash.requestLayout();dash.invalidate();
    }
    @Override public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f)applyScreen();}
    private static int normaliseRange(int value){return value==120||value==220?value:200;}
    private void cycle(){cycle(1);}
    private void cycle(int direction){if(locked||performance)return;mode=StatWindow.nextMode(mode,direction);if(!DemoSession.active())save();refreshControls();}
    private void resetStatistic(int stat){resetStatistic(stat,false);}
    private void resetStatistic(int stat,boolean savedOnly){
        if(locked||performance||DemoSession.active())return;
        if(stat==3){statView=(statView+1)%3;prefs.edit().putInt(vk("statView"),statView).apply();dash.invalidate();return;}
        if(statView==DAILY&&!savedOnly){Toast.makeText(this,"Daily resets at "+DailyStats.resetLabel(DailyStats.resetMinute(prefs)),Toast.LENGTH_SHORT).show();return;}
        if((statView==SESSION&&!savedOnly)||ALL_TIME.equals(vehicleId)){
            if(statView==SESSION&&!savedOnly)new AlertDialog.Builder(this).setTitle("Reset session statistics?").setMessage("Reset this session's trip, maximum and average. Saved vehicle and All Time statistics stay unchanged.").setNegativeButton("Cancel",null).setPositiveButton("Reset",(d,w)->{save();SessionHistory.restart(prefs,SystemClock.elapsedRealtime());dash.invalidate();}).show();
            return;
        }
        String name=stat==0?"trip distance":stat==1?"maximum speed":"average speed";
        new AlertDialog.Builder(this).setTitle("Reset "+name+"?").setMessage("Only "+name+" for "+vehicleName+" will reset. Your other statistics and total distance stay unchanged.").setNegativeButton("Cancel",null).setPositiveButton("Reset",(d,w)->{
            long now=SystemClock.elapsedRealtime();
            if(stat==0){metres=0;tripResetMs=now;}else if(stat==1){max=0;maxResetMs=now;}else{averageMetres=0;validSeconds=0;savedAverageMoving=new DrivingStats();avgResetMs=now;}
            save();dash.invalidate();
        }).show();
    }
    static void pauseFromNotification(Context c){
        MainActivity a=current.get();
        if(a!=null&&a.running&&!a.handingOff&&!a.isDestroyed())a.pauseTracking();
        else{SpeedWidget.setPaused(c,true);SpeedWidget.setEnabled(c,false);FloatingSpeedService.stopWidgetSession(c);c.stopService(new Intent(c,FloatingSpeedService.class));SessionHistory.finish(c.getSharedPreferences("settings",0));SpeedNotice.clear(c);}
    }
    private void publishSpeedNotice(){
        if(!running||handingOff||SpeedWidget.paused(this)||FloatingSpeedService.hasOverlay()||!SpeedNotice.enabled(this)||!SpeedNotice.allowed(this))return;
        String key=SpeedNotice.reading(speed,mph)+speedUnit();long now=SystemClock.elapsedRealtime();
        if(key.equals(noticeKey)||(Double.isFinite(speed)&&now-noticeAt<1000))return;
        noticeKey=key;noticeAt=now;SpeedNotice.showDashboard(this,speed,mph);
    }
    private void clearSpeedNotice(){noticeKey="";noticeAt=0;SpeedNotice.clear(this);}
    private void pauseTracking(){
        SpeedWidget.setPaused(this,true);running=false;handler.removeCallbacks(tick);
        if(lm!=null)lm.removeUpdates(this);if(tone!=null){tone.release();tone=null;}
        save();SessionHistory.finish(prefs);invalidateFix("Tracking paused · double tap to resume");clearSpeedNotice();
        SpeedWidget.setEnabled(this,false);FloatingSpeedService.stopWidgetSession(this);stopService(new Intent(this,FloatingSpeedService.class));
        applyScreen();refreshControls();
    }
    private void toggleTracking(){
        if(DemoSession.active()){TrackingSwitch.stop(this,false);return;}
        if(locked||performance||handingOff)return;
        boolean paused=SpeedWidget.paused(this);
        if(!paused){
            TrackingSwitch.stop(this,false);
        }else{
            if(!precise()){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},PERMISSION);return;}
            SessionHistory.restart(prefs,SystemClock.elapsedRealtime());
            SpeedWidget.setPaused(this,false);
            SpeedWidget.setEnabled(this,SpeedWidget.present(this));
            running=true;startGPS();handler.removeCallbacks(tick);handler.post(tick);
        }
        applyScreen();refreshControls();
        TrackingTile.refresh(this);
        Toast.makeText(this,paused?"Tracking resumed":"Tracking paused",Toast.LENGTH_SHORT).show();
    }
    private boolean precise(){return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    @Override protected void onResume(){
        super.onResume();scheduleDailyRefresh();
        if(DemoSession.active()){running=false;handingOff=false;refreshControls();applyScreen();return;}
        boolean keepingOverlay=!SpeedWidget.paused(this)&&FloatingSpeedService.takeTrackingForDashboard();
        if(keepingOverlay||handingOff||FloatingSpeedService.isActive()){
            if(!keepingOverlay){FloatingSpeedService.stopForActivity();stopService(new Intent(this,FloatingSpeedService.class));}
            handingOff=false;loadVehicles();refreshControls();
        }
        clearSpeedNotice();running=!SpeedWidget.paused(this);handler.removeCallbacks(tick);
        if(running){if(SessionHistory.ended())SessionHistory.restart(prefs,SystemClock.elapsedRealtime());SpeedWidget.setEnabled(this,SpeedWidget.present(this));startGPS();handler.post(tick);}else{SpeedWidget.setEnabled(this,false);if(lm!=null)lm.removeUpdates(this);invalidateFix("Tracking paused · double tap to resume");}
        applyScreen();refreshControls();TrackingTile.refresh(this);
    }
    @Override protected void onPause(){
        handler.removeCallbacks(dailyRefresh);
        if(DemoSession.active()){super.onPause();return;}
        running=false;handler.removeCallbacks(tick);if(lm!=null)lm.removeUpdates(this);clearSpeedNotice();invalidateFix("GPS paused");
        if(!handingOff){
            save();
            if(!SpeedWidget.paused(this)&&precise()&&FloatingSpeedService.returnTrackingToOverlay()){
                handingOff=true;
            }else if(!SpeedWidget.paused(this)&&!isFinishing()&&precise()&&SpeedNotice.allowed(this)&&(SpeedWidget.enabled||SpeedNotice.enabled(this))){
                handingOff=true;
                try{startForegroundService(new Intent(this,FloatingSpeedService.class).setAction(SpeedWidget.enabled?FloatingSpeedService.HOME_WIDGET:FloatingSpeedService.STATUS_ONLY));}
                catch(RuntimeException e){handingOff=false;SpeedWidget.setEnabled(this,false);}
            }else if(isFinishing()&&SpeedWidget.enabled)SpeedWidget.setEnabled(this,false);
        }
        super.onPause();TrackingTile.refresh(this);
    }
    @Override protected void onDestroy(){if(isFinishing()&&!handingOff&&!FloatingSpeedService.isActive()&&!DemoSession.active())SessionHistory.finish(prefs);handler.removeCallbacks(dailyRefresh);if(tone!=null)tone.release();if(pendingOverlay.get()==this)pendingOverlay.clear();if(current.get()==this)current.clear();super.onDestroy();}
    @Override public void onRequestPermissionsResult(int req,String[] permissions,int[] results){super.onRequestPermissionsResult(req,permissions,results);if(req==PERMISSION && running)startGPS();}
    private void startGPS(){
        if(!running||SpeedWidget.paused(this))return;
        trackingSinceMs=SystemClock.elapsedRealtime();
        if(!precise()){invalidateFix("Precise location required");return;}
        try{
            lm.removeUpdates(this);
            if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)){invalidateFix("Enable GPS / location");return;}
            invalidateFix("Acquiring GPS");
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,500,0,this,Looper.getMainLooper());
        }catch(SecurityException|IllegalArgumentException e){invalidateFix("GPS unavailable");}
    }
    private void invalidateFix(String status){RoadLimits.clear();if(roadBadge!=null)roadBadge.invalidate();if(run.active()){run.invalidate(status);if(runBtn!=null)refreshControls();}speed=Double.NaN;prevSpeed=Double.NaN;prevMs=0;fixMs=0;accuracy=Float.NaN;altitude=Double.NaN;bearing=Float.NaN;gps=status;SpeedWidget.clearFix(this);if(dash!=null)dash.invalidate();if(running&&!handingOff){FloatingSpeedService.showDashboardReading(Double.NaN,mph,0xffa7b5c7);publishSpeedNotice();}}
    @Override public void onProviderEnabled(String provider){if(running)startGPS();}
    @Override public void onProviderDisabled(String provider){invalidateFix("GPS disabled");}
    @Override public void onStatusChanged(String provider,int status,Bundle extras){}
    @Override public void onLocationChanged(Location l){
        if(DemoSession.active()||!running||handingOff||SpeedWidget.paused(this))return;
        long now=SystemClock.elapsedRealtime(), stamp=l.getElapsedRealtimeNanos()/1000000;
        if(stamp<trackingSinceMs)return;
        if(now-stamp>STALE || stamp>now+1000 || !l.hasSpeed() || !l.hasAccuracy() || l.getAccuracy()>40 || (l.hasSpeedAccuracy() && l.getSpeedAccuracyMetersPerSecond()>2.5f) || !Float.isFinite(l.getSpeed()) || l.getSpeed()<0){
            invalidateFix("GPS speed uncertain");return;
        }
        RoadLimits.sample(this,prefs,l);
        double s=l.getSpeed();if(s<0.45)s=0;
        if(performance&&run.active()){
            if(!l.hasSpeedAccuracy()||l.getSpeedAccuracyMetersPerSecond()>1.5f||l.getAccuracy()>20){run.invalidate("GPS accuracy insufficient");refreshControls();}
            else{boolean before=run.active();run.sample(stamp,s);if(before!=run.active()){archiveTest();refreshControls();}}
        }
        if(prevMs>0 && stamp>prevMs && stamp-prevMs<=STALE && Double.isFinite(prevSpeed)){
            double distance=StatWindow.metres(prevMs,stamp,prevSpeed,s,0),duration=StatWindow.seconds(prevMs,stamp,0);
            totalMetres+=distance;lifetime.addInterval(prevMs,stamp,prevSpeed,s,0);DrivingStats.sessionInterval(prevMs,stamp,prevSpeed,s);
            metres+=StatWindow.metres(prevMs,stamp,prevSpeed,s,tripResetMs);
            averageMetres+=StatWindow.metres(prevMs,stamp,prevSpeed,s,avgResetMs);
            validSeconds+=StatWindow.seconds(prevMs,stamp,avgResetMs);
            savedAverageMoving.addInterval(prevMs,stamp,prevSpeed,s,avgResetMs);
        }
        if(daily!=null)daily.sample(System.currentTimeMillis(),now,prevMs,stamp,prevSpeed,s);
        prevMs=stamp;prevSpeed=s;fixMs=stamp;speed=s*3.6;lifetime.add(0,0,speed);DrivingStats.sessionSpeed(stamp,speed);SessionHistory.note(vehicleId,System.currentTimeMillis()-(now-stamp));if(stamp>maxResetMs)max=Math.max(max,speed);accuracy=l.getAccuracy();
        bearing=l.hasBearing()&&speed>4?l.getBearing():Float.NaN;altitude=l.hasAltitude()?l.getAltitude():Double.NaN;
        gps=l.hasSpeedAccuracy()?"GPS available":"GPS speed · accuracy unknown";
        int mappedWarning=RoadLimits.effective(prefs,vehicleId);
        if(((alerts&&speed>limit)||(prefs.getBoolean("roadAutoWarning",false)&&mappedWarning>0&&speed>mappedWarning))&&now-lastBeep>3500){
            lastBeep=now;try{if(tone==null)tone=new ToneGenerator(AudioManager.STREAM_MUSIC,55);tone.startTone(ToneGenerator.TONE_PROP_BEEP,180);}catch(RuntimeException ignored){}
        }
        if(now-lastSave>10000){lastSave=now;save();}
        SpeedWidget.sample(this,speed,speedColour());FloatingSpeedService.showDashboardReading(speed,mph,speedColour());publishSpeedNotice();dash.invalidate();
    }
    private void archiveTest(){
        if(testId==null||!run.recordable()||DemoSession.active())return;
        if(PerformanceHistory.append(prefs,vehicleId,run,testId,System.currentTimeMillis()))testId=null;
        else Toast.makeText(this,"Could not save performance result",Toast.LENGTH_SHORT).show();
    }
    private String sessionProfiles(JSONObject row){
        JSONArray ids=row.optJSONArray("profiles");if(ids==null||ids.length()==0)return "Unknown profile";
        ArrayList<String> names=new ArrayList<>();
        for(int i=0;i<ids.length();i++){
            String id=ids.optString(i),name="Vehicle";
            for(int j=0;j<vehicles.length();j++){JSONObject v=vehicles.optJSONObject(j);if(v!=null&&id.equals(v.optString("id"))){name=v.optString("name","Vehicle");break;}}
            names.add(name);
        }
        return android.text.TextUtils.join(" / ",names);
    }
    private String sessionDuration(double seconds){
        long n=Math.max(0,Math.round(seconds));
        return String.format(Locale.getDefault(),"%d h %02d min %02d s",n/3600,n/60%60,n%60);
    }
    private String sessionSummary(JSONObject row){
        DrivingStats s=new DrivingStats(row.optDouble("metres",0),row.optDouble("seconds",0),row.optDouble("max",0),row.optDouble("movingMetres",0),row.optDouble("movingSeconds",0));
        double avg=s.average(movingAverage());
        String average=Double.isFinite(avg)?String.format(Locale.getDefault(),"%.1f %s",displaySpeed(avg),speedUnit()):"—";
        return distanceText(s.metres,miles)+" · "+sessionDuration(s.seconds)+"\nMax "+Math.round(displaySpeed(s.max))+" "+speedUnit()+(movingAverage()?" · Moving avg ":" · Avg ")+average;
    }
    private void sessionMetric(LinearLayout row,String label,String value){
        LinearLayout cell=panelColumn();cell.setPadding(dp(5),dp(6),dp(5),dp(6));
        row.addView(cell,new LinearLayout.LayoutParams(0,-2,1));
        panelText(cell,label,11,0xff9fb0bf,false);
        panelText(cell,value,16,0xffedf3f8,true);
    }
    private void showSessionHistory(){
        JSONArray rows=SessionHistory.read(prefs);
        FwPanel panel=new FwPanel("Session history",rows.length()+" of "+SessionHistory.LIMIT+" recent sessions · newest first",false);
        java.text.DateFormat format=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT);
        if(rows.length()==0){LinearLayout card=panelCard(panel.body);panelText(card,"No saved sessions yet",16,0xffedf3f8,true);panelText(card,"Completed GPS sessions appear here once they meet the minimum duration.",13,0xffaebdca,false);}
        for(int i=0;i<rows.length();i++){
            JSONObject record=rows.optJSONObject(i);if(record==null)continue;
            LinearLayout card=panelCard(panel.body);card.setBackground(controlBackground(false));
            panelText(card,format.format(new Date(record.optLong("start"))),15,accent(),true);
            panelText(card,sessionProfiles(record),13,0xffaebdca,false);
            DrivingStats st=new DrivingStats(record.optDouble("metres",0),record.optDouble("seconds",0),record.optDouble("max",0),record.optDouble("movingMetres",0),record.optDouble("movingSeconds",0));
            TextView distance=panelText(card,distanceText(st.metres,miles),25,0xffedf3f8,true);distance.setPadding(0,dp(6),0,0);
            panelText(card,sessionDuration(st.seconds),12,0xffaebdca,false);
            LinearLayout metrics=new LinearLayout(this);metrics.setOrientation(LinearLayout.HORIZONTAL);card.addView(metrics);
            double avg=st.average(movingAverage());
            sessionMetric(metrics,"MAX · "+speedUnit(),Long.toString(Math.round(displaySpeed(st.max))));
            sessionMetric(metrics,(movingAverage()?"MOV AVG":"AVG")+" · "+speedUnit(),Double.isFinite(avg)?String.format(Locale.getDefault(),"%.1f",displaySpeed(avg)):"—");
            TextView hint=panelText(card,"View details  ›",12,accent(),false);hint.setGravity(Gravity.END);
            card.setFocusable(true);card.setOnClickListener(v->{panel.close();showSessionDetails(record);});
        }
        panelButton(panel.actions,"Close",false,panel::close);panel.show();
    }
    private void showSessionDetails(JSONObject record){
        FwPanel panel=new FwPanel("Session details",sessionProfiles(record),false);
        java.text.DateFormat format=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT);
        LinearLayout card=panelCard(panel.body);
        panelText(card,"First GPS fix",12,0xffaebdca,false);panelText(card,format.format(new Date(record.optLong("start"))),16,0xffedf3f8,true);
        panelText(card,"Last GPS fix",12,0xffaebdca,false);panelText(card,format.format(new Date(record.optLong("end"))),16,0xffedf3f8,true);
        LinearLayout stats=panelCard(panel.body);panelText(stats,sessionSummary(record),16,0xffedf3f8,true);
        panelText(stats,"Duration includes stationary GPS time. Moving average is unavailable for older sessions without moving-time data.",12,0xffaebdca,false);
        LinearLayout footer=new LinearLayout(this);footer.setOrientation(LinearLayout.HORIZONTAL);panel.actions.addView(footer);
        panelButton(footer,"Back",false,()->{panel.close();showSessionHistory();});panelButton(footer,"Close",false,panel::close);panel.show();
    }
    private void showTestHistory(){
        archiveTest();JSONArray rows=PerformanceHistory.read(prefs,vehicleId);
        if(rows.length()==0){new AlertDialog.Builder(this).setTitle("Test history · "+vehicleName).setMessage("No saved runs yet. Completed or manually stopped valid performance runs are saved automatically. Function demonstrations are not recorded.").setPositiveButton("Close",null).show();return;}
        String[] entries=new String[rows.length()];java.text.DateFormat date=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT);
        for(int i=0;i<entries.length;i++){JSONObject row=rows.optJSONObject(i);entries[i]=row==null?"Unavailable":date.format(new Date(row.optLong("date")))+" · "+row.optString("status")+"\n0–100 km/h: "+testSeconds(row.optDouble("hundred",Double.NaN));}
        new AlertDialog.Builder(this).setTitle("Test history · "+vehicleName).setItems(entries,(d,i)->{JSONObject row=rows.optJSONObject(i);if(row!=null)showTestResult(row);}).setNegativeButton("Close",null).show();
    }
    private String testSeconds(double value){return Double.isFinite(value)?String.format(Locale.US,"%.2f s",value):"Not reached";}
    private void showTestResult(JSONObject row){
        String[] labels={"0–60 km/h","0–100 km/h","0–60 mph","⅛ mile","¼ mile"};String[] keys={"sixty","hundred","sixtyMph","eighth","quarter"};
        StringBuilder result=new StringBuilder(row.optString("status")).append("\n\n");
        for(int i=0;i<keys.length;i++)result.append(labels[i]).append(": ").append(testSeconds(row.optDouble(keys[i],Double.NaN))).append("\n");
        double trap=row.optDouble("trap",Double.NaN);result.append("¼ mile finish speed: ").append(Double.isFinite(trap)?String.format(Locale.US,"%.1f %s",displaySpeed(trap*3.6),speedUnit()):"Not reached").append("\n");
        result.append(String.format(Locale.US,"Distance: %.1f m\nElapsed: %.2f s",row.optDouble("metres",0),row.optDouble("elapsed",0)));
        new AlertDialog.Builder(this).setTitle("Saved performance result").setMessage(result.toString()).setNegativeButton("Back",(d,w)->showTestHistory()).setPositiveButton("Close",null).show();
    }
    private void save(){
        saveVehicle();
        prefs.edit().putInt("mode",mode).putInt("theme",theme).putInt("range",range).putInt("limit",limit)
            .putBoolean("colourBands",colourBands).putString("bands",bands.encode())
            .putBoolean("speedMph",mph).putBoolean("awake",awake).putBoolean("night",night).putBoolean("alerts",alerts).putBoolean("autoUpdate",autoUpdate)
            .putFloat("metres",(float)metres).putFloat("seconds",(float)validSeconds).putFloat("max",(float)max).apply();
    }
    // Android owns this channel, not FW Speedometer. Only navigate to the user's settings.
    private void openOverlayWarningSettings(){
        if(!FloatingSpeedService.hasOverlay()){
            new AlertDialog.Builder(this).setTitle("Android overlay warning")
                .setMessage("While parked, turn on the floating widget first. Android may only create this notification category while the widget is visible. Then open FLOAT and choose Android overlay warning settings.")
                .setPositiveButton("Close",null).show();return;
        }
        new AlertDialog.Builder(this).setTitle("Android overlay warning")
            .setMessage("Android controls the separate 'displaying over other apps' notification. If your phone allows it, turn off only the FW Speedometer overlay-warning category. Keep Appear on top permission and the app's own Unlock / Stop notification enabled. If the page closes or the category is missing, long-press the Android System warning and open its notification settings. On Samsung, enable Manage notification categories for each app in Notifications > Advanced settings.")
            .setNegativeButton("Cancel",null)
            .setNeutralButton("System categories",(d,w)->openAndroidSystemNotificationSettings())
            .setPositiveButton("Open specific category",(d,w)->{
                Intent intent=new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,"android")
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,"com.android.server.wm.AlertWindowNotification - "+getPackageName());
                try{startActivity(intent);}catch(ActivityNotFoundException|SecurityException e){openAndroidSystemNotificationSettings();}
            }).show();
    }
    private void openAndroidSystemNotificationSettings(){
        try{startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,"android"));}
        catch(ActivityNotFoundException|SecurityException e){
            new AlertDialog.Builder(this).setTitle("Notification settings unavailable")
                .setMessage("Long-press the Android System overlay notification and open its category settings if offered. Your device may not allow this warning to be disabled.")
                .setPositiveButton("Close",null).show();
        }
    }
    private void tapTransparencySettings(){
        final int min=Math.min(80,100-FloatingSpeedService.maximumOpacityPercent(this));
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(20),dp(10),dp(20),dp(8));
        addLabel(body,"Only used during the temporary tap-through period. Normal transparency is restored automatically. Android requires a minimum level of transparency to allow touches through.");
        TextView label=new TextView(this);label.setTextColor(0xffe3eaf0);body.addView(label);
        SeekBar slider=new SeekBar(this);slider.setMax(80-min);
        slider.setProgress(Math.max(0,Math.min(80-min,100-prefs.getInt("overlayTapAlpha",prefs.getInt("overlayAlpha",85))-min)));body.addView(slider);
        Runnable update=()->label.setText("Tap-through transparency: "+(min+slider.getProgress())+"%");
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int value,boolean user){update.run();}});update.run();
        new AlertDialog.Builder(this).setTitle("Tap-through transparency").setView(body).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
            prefs.edit().putInt("overlayTapAlpha",100-min-slider.getProgress()).apply();FloatingSpeedService.refreshTapOpacity();
        }).show();
    }
    private void overlaySettings(){
        if(locked||handingOff||SpeedWidget.paused(this))return;
        if(FloatingSpeedService.hasOverlay()){
            FwPanel activePanel=new FwPanel("Floating speedometer","The widget stays visible over the dashboard and other apps. Drag it while unlocked; use its notification to lock or unlock it.",false);
            panelButton(activePanel.body,"Tap-through transparency",false,()->{activePanel.close();tapTransparencySettings();});
            panelButton(activePanel.body,"Android overlay warning settings",false,()->{activePanel.close();openOverlayWarningSettings();});
            panelButton(activePanel.actions,"Hide floating widget",false,()->{activePanel.close();FloatingSpeedService.hideOverlayForDashboard();refreshControls();publishSpeedNotice();});
            panelButton(activePanel.actions,"Keep visible",true,activePanel::close);activePanel.show();return;
        }
        FwPanel panel=new FwPanel("Floating speedometer","Set up while parked. Drag and lock using the notification.",false);
        LinearLayout behaviour=panelCard(panel.body);panelText(behaviour,"Behaviour",14,accent(),true);
        CheckBox startLocked=check(behaviour,"Start locked",prefs.getBoolean("overlayLocked",false));
        CheckBox touchThrough=check(behaviour,"Always touch-through when locked",prefs.getBoolean("overlayTouchThrough",false));
        CheckBox tapThrough=check(behaviour,"Tap for 5-second touch-through",prefs.getBoolean("overlayTapThrough",true));
        ColorStateList checkColours=new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xff46515b,accent(),0xff80909d});
        for(CheckBox b:new CheckBox[]{startLocked,touchThrough,tapThrough}){b.setTextSize(14);b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xff77828c,0xffedf3f8}));b.setButtonTintList(checkColours);b.setMinHeight(dp(44));}
        panelText(behaviour,"Temporary mode: tap the widget, then the app underneath.",12,0xffaebdca,false);
        panelButton(behaviour,"Tap-through transparency",false,()->tapTransparencySettings());
        LinearLayout body=panelCard(panel.body);panelText(body,"Appearance",14,accent(),true);
        tapThrough.setEnabled(!touchThrough.isChecked());
        TextView sizeText=panelText(body,"",13,0xffd9e4ed,true);
        SeekBar size=new SeekBar(this);size.setMax(160);size.setProgress(prefs.getInt("overlaySize",112)-64);body.addView(size);
        TextView alphaText=panelText(body,"",13,0xffd9e4ed,true);
        final int safeMinimum=100-FloatingSpeedService.maximumOpacityPercent(this);
        final int[] minimumTransparency={touchThrough.isChecked()?safeMinimum:0};
        SeekBar alpha=new SeekBar(this);alpha.setMax(Math.max(0,80-minimumTransparency[0]));alpha.setProgress(Math.max(0,Math.min(alpha.getMax(),100-prefs.getInt("overlayAlpha",85)-minimumTransparency[0])));body.addView(alpha);
        TextView preview=new TextView(this);preview.setGravity(Gravity.CENTER);preview.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);preview.setText(Math.round(displaySpeed(83))+" "+speedUnit());preview.setTextColor(colourBands?bands.displayColour(83,mph):accent());preview.setBackground(roundedPanel(Color.BLACK,0xff28343f,12));panelText(body,"Preview",12,0xffaebdca,false);body.addView(preview,new LinearLayout.LayoutParams(-1,dp(58)));size.setProgressTintList(ColorStateList.valueOf(accent()));size.setThumbTintList(ColorStateList.valueOf(accent()));alpha.setProgressTintList(ColorStateList.valueOf(accent()));alpha.setThumbTintList(ColorStateList.valueOf(accent()));
        Runnable update=()->{sizeText.setText("Size: "+(64+size.getProgress())+" dp");alphaText.setText("Transparency: "+(minimumTransparency[0]+alpha.getProgress())+"%");preview.setTextSize(Math.min(36,(64+size.getProgress())*.19f));preview.setAlpha((100-minimumTransparency[0]-alpha.getProgress())/100f);};
        SeekBar.OnSeekBarChangeListener listener=new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int p,boolean u){update.run();}};
        size.setOnSeekBarChangeListener(listener);alpha.setOnSeekBarChangeListener(listener);
        touchThrough.setOnCheckedChangeListener((button,checked)->{tapThrough.setEnabled(!checked);int old=minimumTransparency[0]+alpha.getProgress();minimumTransparency[0]=checked?safeMinimum:0;alpha.setMax(Math.max(0,80-minimumTransparency[0]));alpha.setProgress(Math.max(0,Math.min(alpha.getMax(),old-minimumTransparency[0])));update.run();});update.run();
        panelButton(panel.actions,"Start overlay",true,()->{panel.close();
            prefs.edit().putInt("overlaySize",64+size.getProgress()).putInt("overlayAlpha",100-minimumTransparency[0]-alpha.getProgress()).putBoolean("overlayLocked",startLocked.isChecked()).putBoolean("overlayTouchThrough",touchThrough.isChecked()).putBoolean("overlayTapThrough",tapThrough.isChecked()).apply();
            if(!android.provider.Settings.canDrawOverlays(this)){
                new AlertDialog.Builder(this).setTitle("Display over other apps").setMessage("Enable the permission for FW Speedometer, then return and tap FLOAT again.").setNegativeButton("Cancel",null).setPositiveButton("Open settings",(a,b)->startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())))).show();return;
            }
            if(!precise()){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},PERMISSION);return;}
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)){
                new AlertDialog.Builder(this).setTitle("Notifications needed").setMessage("The floating widget uses the notification to unlock and stop. Allow notifications, then tap FLOAT again.").setNegativeButton("Cancel",null).setPositiveButton("Allow",(a,b)->requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIFICATION_PERMISSION)).show();return;
            }
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!prefs.getBoolean("askedOverlayNotifications",false)){
                prefs.edit().putBoolean("askedOverlayNotifications",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIFICATION_PERMISSION);return;
            }
            NotificationManager nm=getSystemService(NotificationManager.class);NotificationChannel channel=nm.getNotificationChannel(FloatingSpeedService.CHANNEL);
            if(!nm.areNotificationsEnabled()||(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE)){
                new AlertDialog.Builder(this).setTitle("Enable floating notifications").setMessage("The overlay requires a visible notification so you can always unlock or stop it. Enable notifications, then start the overlay again.").setNegativeButton("Cancel",null).setPositiveButton("Settings",(a,b)->startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()))).show();return;
            }
            if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)){Toast.makeText(this,"Enable GPS first",Toast.LENGTH_LONG).show();return;}
            save();running=false;handler.removeCallbacks(tick);clearSpeedNotice();lm.removeUpdates(this);invalidateFix("Handing over GPS");handingOff=true;pendingOverlay=new java.lang.ref.WeakReference<>(this);refreshControls();
            try{startForegroundService(new Intent(this,FloatingSpeedService.class));}
            catch(RuntimeException ex){overlayReady(false);}
        });
        LinearLayout footer=new LinearLayout(this);footer.setOrientation(LinearLayout.HORIZONTAL);panel.actions.addView(footer);
        panelButton(footer,"Reset position",false,()->{prefs.edit().remove("overlayX").remove("overlayY").apply();Toast.makeText(this,"Position reset",Toast.LENGTH_SHORT).show();});
        panelButton(footer,"Cancel",false,panel::close);panel.show();
    }
    static void overlayEnded(){
        MainActivity a=current.get();if(a!=null&&!a.isFinishing()&&!a.isDestroyed()&&a.running&&!a.handingOff){a.refreshControls();a.publishSpeedNotice();}
    }
    static void overlayReady(boolean success){
        MainActivity a=pendingOverlay.get();pendingOverlay.clear();
        if(a==null||a.isFinishing()||a.isDestroyed())return;
        if(success){a.moveTaskToBack(true);}
        else{a.handingOff=false;a.running=!SpeedWidget.paused(a);a.handler.removeCallbacks(a.tick);if(a.running){a.startGPS();a.handler.post(a.tick);}a.refreshControls();Toast.makeText(a,"Unable to start floating speedometer",Toast.LENGTH_LONG).show();}
    }
    private JSONObject newVehicle(String id,String name,boolean useMiles){
        JSONObject o=new JSONObject();try{o.put("id",id);o.put("name",name);o.put("miles",useMiles);}catch(JSONException e){throw new IllegalStateException(e);}return o;
    }
    private void loadVehicles(){
        try{vehicles=new JSONArray(prefs.getString("vehicles","[]"));}catch(JSONException e){vehicles=new JSONArray();}
        if(vehicles.length()==0){
            vehicles.put(newVehicle("default","General",false));
            vehicleId="default";totalMetres=metres;lifetime=new DrivingStats(averageMetres,validSeconds,max);saveVehicle();
            prefs.edit().putString("vehicles",vehicles.toString()).putString("activeVehicle",vehicleId).apply();
        }
        boolean hasAllTime=false;
        for(int i=0;i<vehicles.length();i++){JSONObject o=vehicles.optJSONObject(i);if(o!=null&&ALL_TIME.equals(o.optString("id")))hasAllTime=true;}
        if(!hasAllTime){vehicles.put(newVehicle(ALL_TIME,"All Time",false));prefs.edit().putString("vehicles",vehicles.toString()).apply();}
        vehicleId=prefs.getString("activeVehicle","default");
        JSONObject chosen=vehicles.optJSONObject(0);
        for(int i=0;i<vehicles.length();i++){JSONObject o=vehicles.optJSONObject(i);if(o!=null&&vehicleId.equals(o.optString("id"))){chosen=o;break;}}
        if(chosen!=null)activateVehicle(chosen);
    }
    private String vk(String key){return "vehicle."+vehicleId+"."+key;}
    private double readDouble(String key){try{return Double.parseDouble(prefs.getString(vk(key),"0"));}catch(Exception e){return 0;}}
    private void saveVehicle(){
        SharedPreferences.Editor e=prefs.edit();
        if(daily!=null)daily.write(e,System.currentTimeMillis());
        SessionHistory.checkpoint(e);
        LifetimeStats.write(e,vehicleId,lifetime).putString(vk("avgMovingDistance"),Double.toString(savedAverageMoving.movingMetres)).putString(vk("avgMovingSeconds"),Double.toString(savedAverageMoving.movingSeconds)).putString(vk("trip"),Double.toString(metres)).putString(vk("avgDistance"),Double.toString(averageMetres)).putString(vk("total"),Double.toString(totalMetres)).putString(vk("seconds"),Double.toString(validSeconds)).putString(vk("max"),Double.toString(max))
          .putInt(vk("mode"),mode).putInt(vk("theme"),theme).putInt(vk("range"),range).putInt(vk("limit"),limit)
          .putBoolean(vk("alerts"),alerts).putBoolean(vk("colourBands"),colourBands).putString(vk("bands"),bands.encode()).apply();
    }
    private void activateVehicle(JSONObject o){
        vehicleId=o.optString("id","default");vehicleName=o.optString("name","General");miles=o.optBoolean("miles",false);
        metres=readDouble("trip");averageMetres=prefs.contains(vk("avgDistance"))?readDouble("avgDistance"):metres;totalMetres=readDouble("total");validSeconds=readDouble("seconds");max=readDouble("max");
        lifetime=LifetimeStats.read(prefs,vehicleId);daily=new DailyStats(prefs,vehicleId);
        savedAverageMoving=new DrivingStats(0,0,0,readDouble("avgMovingDistance"),readDouble("avgMovingSeconds"));
        statView=Math.max(SAVED,Math.min(DAILY,prefs.getInt(vk("statView"),prefs.getBoolean(vk("sessionStats"),!ALL_TIME.equals(vehicleId))?SESSION:SAVED)));
        otherLifetime=new DrivingStats();otherTotal=0;
        if(ALL_TIME.equals(vehicleId)){
            Set<String> seen=new HashSet<>();seen.add(vehicleId);
            for(int i=0;i<vehicles.length();i++){JSONObject row=vehicles.optJSONObject(i);if(row==null)continue;String id=row.optString("id");if(id.isEmpty()||!seen.add(id))continue;otherLifetime.merge(LifetimeStats.read(prefs,id));otherTotal+=LifetimeStats.total(prefs,id);}
        }
        tripResetMs=avgResetMs=maxResetMs=0;
        mode=prefs.getInt(vk("mode"),0);theme=prefs.getInt(vk("theme"),0);range=normaliseRange(prefs.getInt(vk("range"),200));limit=prefs.getInt(vk("limit"),90);
        alerts=prefs.getBoolean(vk("alerts"),false);colourBands=prefs.getBoolean(vk("colourBands"),true);bands=SpeedBands.decode(prefs.getString(vk("bands"),""));
        prevMs=0;prevSpeed=Double.NaN;testId=null;PerformanceHistory.restore(run,PerformanceHistory.read(prefs,vehicleId).optJSONObject(0));
        prefs.edit().putString("activeVehicle",vehicleId).apply();
    }
    private double shownTotal(){return totalMetres+(ALL_TIME.equals(vehicleId)?otherTotal:0);}
    private DrivingStats dailyForDisplay(){
        if(daily==null)return new DrivingStats();
        DrivingStats own=daily.current(System.currentTimeMillis());
        if(!ALL_TIME.equals(vehicleId))return own;
        DrivingStats combined=new DrivingStats();combined.merge(own);
        Set<String> seen=new HashSet<>();seen.add(vehicleId);
        for(int i=0;i<vehicles.length();i++){JSONObject row=vehicles.optJSONObject(i);if(row==null)continue;String id=row.optString("id");if(!id.isEmpty()&&seen.add(id))combined.merge(daily.other(id));}
        return combined;
    }
    private double shownTrip(DrivingStats day){return statView==DAILY?day.metres:statView==SESSION||ALL_TIME.equals(vehicleId)?DrivingStats.session.metres:metres;}
    private double shownMax(DrivingStats day){return statView==DAILY?day.max:statView==SESSION?DrivingStats.session.max:ALL_TIME.equals(vehicleId)?Math.max(lifetime.max,otherLifetime.max):max;}
    private double shownAverage(DrivingStats day){
        boolean moving=movingAverage();
        if(statView==DAILY)return day.average(moving);
        if(statView==SESSION)return DrivingStats.session.average(moving);
        if(ALL_TIME.equals(vehicleId)){
            double time=moving?lifetime.movingSeconds+otherLifetime.movingSeconds:lifetime.seconds+otherLifetime.seconds;
            double distance=moving?lifetime.movingMetres+otherLifetime.movingMetres:lifetime.metres+otherLifetime.metres;
            return time>0?distance/time*3.6:Double.NaN;
        }
        if(moving)return savedAverageMoving.average(true);
        return validSeconds>0?averageMetres/validSeconds*3.6:Double.NaN;
    }
    private double combinedTotal(){double sum=0;Set<String> seen=new HashSet<>();for(int i=0;i<vehicles.length();i++){JSONObject o=vehicles.optJSONObject(i);if(o==null)continue;String id=o.optString("id");if(!id.isEmpty()&&seen.add(id))sum+=LifetimeStats.total(prefs,id);}return sum;}
    private String distanceText(double m,boolean useMiles){return String.format(Locale.US,"%.1f %s",m/(useMiles?1609.344:1000),useMiles?"mi":"km");}
    private void chooseVehicle(){
        if(locked)return;save();
        FwPanel panel=new FwPanel("Choose vehicle","Select a profile while parked.",true);
        JSONObject currentProfile=null;
        for(int i=0;i<vehicles.length();i++){
            JSONObject o=vehicles.optJSONObject(i);if(o==null)continue;
            String id=o.optString("id");boolean selected=id.equals(vehicleId),all=ALL_TIME.equals(id);
            if(selected)currentProfile=o;
            double total=all?combinedTotal():LifetimeStats.total(prefs,id);
            LinearLayout card=panelCard(panel.body);
            card.setBackground(roundedPanel(Color.BLACK,selected?accent():0xff28343f,16));
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);card.addView(row,new LinearLayout.LayoutParams(-1,-2));
            LinearLayout words=panelColumn();row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            String heading=o.optString("name");
            String detail=(all?"Combined total: ":"Total: ")+distanceText(total,o.optBoolean("miles"));
            panelText(words,heading,17,selected?accent():0xffedf3f8,true);
            panelText(words,detail,13,0xffaebdca,false);
            if(selected){TextView check=new TextView(this);check.setText("✓");check.setTextSize(22);check.setTextColor(accent());row.addView(check);}
            card.setContentDescription(heading+". "+detail+(selected?". Selected":""));card.setFocusable(true);
            card.setOnClickListener(v->{panel.close();if(!locked){save();activateVehicle(o);refreshControls();}});
        }
        final JSONObject editing=currentProfile;
        LinearLayout buttons=new LinearLayout(this);buttons.setOrientation(LinearLayout.HORIZONTAL);panel.actions.addView(buttons,new LinearLayout.LayoutParams(-1,-2));
        panelButton(buttons,"+ Add vehicle",true,()->{panel.close();if(!locked)editVehicle(null);});
        if(editing!=null)panelButton(buttons,"Edit current",false,()->{panel.close();if(!locked)editVehicle(editing);});
        panelButton(panel.actions,"Close",false,panel::close);panel.show();
    }
    private void editVehicle(JSONObject existing){
        FwPanel panel=new FwPanel(existing==null?"Add vehicle":"Edit vehicle",null,false);
        LinearLayout body=panelCard(panel.body);
        panelText(body,"Vehicle name",13,0xffaebdca,false);
        EditText name=new EditText(this);name.setSingleLine(true);name.setTextColor(0xffedf3f8);name.setHintTextColor(0xffaebdca);name.setHint("Vehicle name");if(existing!=null)name.setText(existing.optString("name"));body.addView(name,new LinearLayout.LayoutParams(-1,-2));
        boolean allTime=existing!=null&&ALL_TIME.equals(existing.optString("id"));
        if(allTime){name.setEnabled(false);panelText(body,"Combines all vehicle profiles and any driving recorded directly under All Time.",13,0xffaebdca,false);}
        CheckBox imperial=check(body,"Show trip and total distance in miles",existing!=null&&existing.optBoolean("miles"));
        imperial.setTextColor(0xffedf3f8);imperial.setButtonTintList(ColorStateList.valueOf(accent()));imperial.setMinHeight(dp(48));
        LinearLayout buttons=new LinearLayout(this);buttons.setOrientation(LinearLayout.HORIZONTAL);panel.actions.addView(buttons,new LinearLayout.LayoutParams(-1,-2));
        panelButton(buttons,"Cancel",false,panel::close);
        panelButton(buttons,"Save",true,()->{
            String label=name.getText().toString().trim();if(label.isEmpty()||label.length()>40){name.setError("Enter 1–40 characters");return;}
            if(locked){panel.close();return;}save();
            JSONObject o=existing;
            if(o==null){o=newVehicle(UUID.randomUUID().toString(),label,imperial.isChecked());vehicles.put(o);}
            else try{o.put("name",label);o.put("miles",imperial.isChecked());}catch(JSONException e){throw new IllegalStateException(e);}
            prefs.edit().putString("vehicles",vehicles.toString()).apply();activateVehicle(o);refreshControls();panel.close();
        });
        panel.root.setFocusableInTouchMode(true);panel.root.requestFocus();panel.show();
        Window window=panel.dialog.getWindow();if(window!=null)window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private LinearLayout settingSection(LinearLayout parent,String title,String detail){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(15),dp(13),dp(15),dp(13));card.setBackground(controlFace(Color.BLACK,0xff28343f));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(8),0,dp(4));parent.addView(card,lp);
        TextView heading=new TextView(this);heading.setText(title);heading.setTextColor(accent());heading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);heading.setTextSize(16);card.addView(heading);
        if(detail!=null){TextView sub=new TextView(this);sub.setText(detail);sub.setTextColor(0xffaebac6);sub.setTextSize(12);sub.setPadding(0,dp(3),0,dp(6));card.addView(sub);}
        return card;
    }
    private Switch settingSwitch(LinearLayout parent,String title,boolean value){
        Switch sw=new Switch(this);sw.setText(title);sw.setTextColor(0xffe3eaf0);sw.setTextSize(14);sw.setChecked(value);sw.setMinHeight(dp(46));sw.setPadding(0,dp(4),0,dp(4));parent.addView(sw,new LinearLayout.LayoutParams(-1,-2));return sw;
    }
    private Button settingButton(LinearLayout parent,String title){
        Button btn=button(title);btn.setAllCaps(false);btn.setTextColor(0xffe3eaf0);btn.setTextSize(14);btn.setBackgroundTintList(null);btn.setBackground(controlBackground(false));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(46));lp.setMargins(0,dp(5),0,dp(3));parent.addView(btn,lp);return btn;
    }
    static void demoReady(boolean floating){MainActivity a=current.get();if(floating&&a!=null&&!a.isDestroyed()&&!a.isFinishing())a.moveTaskToBack(true);}
    static void refreshDemo(Context c){MainActivity a=current.get();if(a!=null&&!a.isDestroyed()){a.dash.invalidate();if(!DemoSession.active()){a.handingOff=false;a.refreshControls();a.applyScreen();}}}
    private void demoOptions(){
        if(DemoSession.active()||handingOff)return;
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(18),dp(8),dp(18),dp(8));
        addLabel(body,"Choose a simulated speed range and total sweep duration. GPS and all driving statistics remain paused. You can leave the app to view your home widgets.");
        addLabel(body,"Countdown (seconds, 0–60)");EditText delay=new EditText(this);delay.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);delay.setSingleLine(true);delay.setText(Integer.toString(prefs.getInt("demoDelay",5)));body.addView(delay);
        final int maxSpeed=mph?186:300;
        final double factor=mph?1.609344:1.0;
        TextView durationLabel=new TextView(this),lowLabel=new TextView(this),highLabel=new TextView(this),summary=new TextView(this);
        SeekBar duration=new SeekBar(this),low=new SeekBar(this),high=new SeekBar(this);
        duration.setMax(50);duration.setProgress(Math.max(0,Math.min(50,prefs.getInt("demoDuration",10)-10)));
        low.setMax(maxSpeed-1);high.setMax(maxSpeed-1);
        int savedHigh=Math.max(1,Math.min(maxSpeed,(int)Math.round(prefs.getFloat("demoHighKmh",200f)/factor)));
        int savedLow=Math.max(0,Math.min(savedHigh-1,(int)Math.round(prefs.getFloat("demoLowKmh",0f)/factor)));
        low.setProgress(savedLow);high.setProgress(savedHigh-1);
        duration.setContentDescription("Total demonstration duration");low.setContentDescription("Starting speed");high.setContentDescription("Peak speed");
        for(TextView label:new TextView[]{durationLabel,lowLabel,highLabel,summary}){label.setTextColor(0xffe3eaf0);label.setTextSize(14);label.setPadding(0,dp(6),0,0);}
        summary.setTextColor(0xff80baff);
        body.addView(durationLabel);body.addView(duration);body.addView(lowLabel);body.addView(low);body.addView(highLabel);body.addView(high);body.addView(summary);
        Runnable updateLabels=()->{
            int seconds=10+duration.getProgress(),from=low.getProgress(),to=1+high.getProgress();
            durationLabel.setText("Total duration · "+seconds+" s");
            lowLabel.setText("Starting speed · "+from+" "+speedUnit());
            highLabel.setText("Peak speed · "+to+" "+speedUnit());
            summary.setText(from+" → "+to+" → "+from+" "+speedUnit()+" · "+seconds+" s");
        };
        SeekBar.OnSeekBarChangeListener listener=new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
            public void onProgressChanged(SeekBar bar,int value,boolean user){
                if(user&&bar==low&&low.getProgress()>=1+high.getProgress())high.setProgress(low.getProgress());
                if(user&&bar==high&&1+high.getProgress()<=low.getProgress())low.setProgress(high.getProgress());
                updateLabels.run();
            }
        };
        duration.setOnSeekBarChangeListener(listener);low.setOnSeekBarChangeListener(listener);high.setOnSeekBarChangeListener(listener);updateLabels.run();
        CheckBox floating=check(body,"Open floating widget for demonstration",false);
        ScrollView demoScroll=new ScrollView(this);demoScroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Function test").setView(demoScroll).setNegativeButton("Cancel",null).setPositiveButton("Start",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int seconds;try{seconds=Integer.parseInt(delay.getText().toString());}catch(NumberFormatException e){seconds=-1;}
            if(seconds<0||seconds>60){delay.setError("Enter 0 to 60");return;}
            if(!SpeedNotice.allowed(this)){Toast.makeText(this,"Allow notifications before running the background demo.",Toast.LENGTH_LONG).show();return;}
            if(floating.isChecked()&&!android.provider.Settings.canDrawOverlays(this)){Toast.makeText(this,"Allow display over other apps first using FLOAT.",Toast.LENGTH_LONG).show();return;}
            int sweepSeconds=10+duration.getProgress();double from=low.getProgress()*factor,to=(1+high.getProgress())*factor;
            prefs.edit().putInt("demoDelay",seconds).putInt("demoDuration",sweepSeconds).putFloat("demoLowKmh",(float)from).putFloat("demoHighKmh",(float)to).apply();
            pauseTracking();DemoSession.begin(seconds,sweepSeconds,from,to);refreshControls();applyScreen();
            try{startForegroundService(new Intent(this,FloatingSpeedService.class).setAction(FloatingSpeedService.DEMO).putExtra("floating",floating.isChecked()));dialog.dismiss();}
            catch(RuntimeException e){DemoSession.end();refreshControls();applyScreen();Toast.makeText(this,"Unable to start demonstration",Toast.LENGTH_LONG).show();}
        }));dialog.show();
    }
    private void settings(){
        if(locked)return;
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(12),dp(4),dp(12),dp(12));body.setBackgroundColor(Color.BLACK);
        LinearLayout display=settingSection(body,"Display","Speed units apply to the dashboard, home widgets and floating display.");
        addLabel(display,"Speed units");Spinner units=new Spinner(this);units.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Kilometres per hour (km/h)","Miles per hour (mph)"}));units.setSelection(mph?1:0);display.addView(units);
        addLabel(display,"Display theme");Spinner colours=new Spinner(this);colours.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Amber / red","Falcon Blue","White"}));colours.setSelection(theme);display.addView(colours);
        addLabel(display,"Analogue dial maximum");Spinner ranges=new Spinner(this);int[] rr={120,200,220};display.addView(ranges);
        int selectedRange=range==120?0:range==220?2:1;
        addLabel(display,"Analogue numbered marks");Spinner tickStyle=new Spinner(this);tickStyle.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"0, 20, 40, 60…","10, 30, 50, 70…"}));tickStyle.setSelection(prefs.getBoolean("offsetTicks",false)?1:0);display.addView(tickStyle);
        Switch keep=settingSwitch(display,"Keep screen awake",awake),dim=settingSwitch(display,"Dim night mode",night);
        LinearLayout colourCard=settingSection(body,"Speed colours","Choose up to ten starting speeds and their colours. Each colour remains active until the next threshold.");
        CheckBox visual=check(colourCard,"Use custom speed colours",colourBands);
        final SpeedBands[] draft={bands};
        Button edit=settingButton(colourCard,"Edit speed colours ("+draft[0].starts.length+")");
        edit.setOnClickListener(v->editBands(draft,visual,units.getSelectedItemPosition()==1,()->edit.setText("Edit speed colours ("+draft[0].starts.length+")")));
        LinearLayout warningCard=settingSection(body,"Speed warnings",null);
        Switch beep=settingSwitch(warningCard,"Audible speed warning",alerts);
        addLabel(warningCard,"Warning speed");EditText warning=new EditText(this);warning.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);warning.setSingleLine(true);warning.setText(Integer.toString(SpeedBands.shown(limit,mph)));warningCard.addView(warning);
        final boolean[] prior={mph};final int[] canonicalWarning={limit};
        Runnable refreshRanges=()->{boolean imperial=units.getSelectedItemPosition()==1;int pos=ranges.getSelectedItemPosition();if(pos<0)pos=selectedRange;String[] labels=new String[rr.length];for(int i=0;i<rr.length;i++)labels[i]=SpeedBands.dialMax(rr[i],imperial)+" "+SpeedBands.unit(imperial);ranges.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));ranges.setSelection(pos);warning.setHint(SpeedBands.unit(imperial));};
        refreshRanges.run();
        units.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> p){}
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){
                boolean imperial=pos==1;if(imperial!=prior[0]){try{int entered=Integer.parseInt(warning.getText().toString());if(entered!=SpeedBands.shown(canonicalWarning[0],prior[0]))canonicalWarning[0]=SpeedBands.canonical(entered,prior[0]);warning.setText(Integer.toString(SpeedBands.shown(canonicalWarning[0],imperial)));}catch(NumberFormatException ignored){}prior[0]=imperial;}refreshRanges.run();
            }
        });
        LinearLayout road=settingSection(body,"NZTA road speed limits","Map estimate only: follow signs, including temporary and variable limits. Enabling sends nearby map tile requests to NZTA/ArcGIS; recent tiles are cached for offline use.");
        Switch roadEnabled=settingSwitch(road,"Show mapped road speed limit",RoadLimits.enabled(prefs));
        Switch roadColour=settingSwitch(road,"Colour speed by mapped limit",prefs.getBoolean("roadAutoColour",false));
        Switch roadBeep=settingSwitch(road,"Audible mapped overspeed warning",prefs.getBoolean("roadAutoWarning",false));
        Switch truckCap=settingSwitch(road,"Heavy vehicle cap (90 km/h) · this profile",RoadLimits.cap(prefs,vehicleId)==90);
        addLabel(road,"Speed limit change ahead · straight-road estimate");Spinner advance=new Spinner(this);advance.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Off","200 metres","500 metres"}));advance.setSelection(RoadLimits.warningRange(prefs)==200?1:RoadLimits.warningRange(prefs)==500?2:0);road.addView(advance);
        addLabel(road,"Orange preview is approximate and may be unavailable on bends, intersections or variable limits. The red-bordered sign shows the matched zone. A grey sign is estimated or last known; it does not set alerts.");
        LinearLayout demo=settingSection(body,"Function test","Show a simulated speed sweep without recording driving data.");
        Button demoBtn=settingButton(demo,"Run function test");
        LinearLayout tracking=settingSection(body,"Tracking & widgets","Double tap the speed display or either home widget to start or stop GPS. Paused tracking stays off when the app is reopened.");
        settingButton(tracking,"Session history · last ten").setOnClickListener(v->showSessionHistory());
        addLabel(tracking,"Minimum session duration to save to history");
        Spinner historyMinimum=new Spinner(this);
        historyMinimum.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"No minimum","15 seconds","30 seconds","1 minute (default)","2 minutes","5 minutes","10 minutes"}));
        historyMinimum.setSelection(SessionHistoryPolicy.selection(SessionHistory.minimumSeconds(prefs)));tracking.addView(historyMinimum);
        addLabel(tracking,"Only completed sessions with at least this much valid GPS tracking time are added to history. Shorter sessions still contribute to daily and lifetime statistics.");
        Switch movingOnly=settingSwitch(tracking,"Exclude stationary time from average speed",movingAverage());
        addLabel(tracking,"Moving average uses only GPS intervals with movement. Older stationary-inclusive records are preserved; moving averages use data collected from this update onwards.");
        addLabel(tracking,"Statistics view · tap TOTAL on the full dashboard to cycle");
        Spinner statsView=new Spinner(this);statsView.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{ALL_TIME.equals(vehicleId)?"All time":"Saved","Session","Daily"}));statsView.setSelection(statView);tracking.addView(statsView);
        addLabel(tracking,"Session resets when tracking restarts. Daily uses local time and survives restarts. All Time includes every profile and direct All Time driving.");
        final int[] dailyReset={DailyStats.resetMinute(prefs)};
        Button resetTime=settingButton(tracking,"Daily reset · "+DailyStats.resetLabel(dailyReset[0]));
        resetTime.setOnClickListener(v->new TimePickerDialog(this,(picker,hour,minute)->{dailyReset[0]=hour*60+minute;resetTime.setText("Daily reset · "+DailyStats.resetLabel(dailyReset[0]));},dailyReset[0]/60,dailyReset[0]%60,android.text.format.DateFormat.is24HourFormat(this)).show());
        addLabel(tracking,"Default is midnight. Saving a different reset time starts a fresh daily total for all profiles; lifetime and session figures stay unchanged.");
        Switch notice=settingSwitch(tracking,"Live speed notification",SpeedNotice.enabled(this));
        Switch aod=settingSwitch(tracking,"Allow speed on lock screen / AOD",SpeedNotice.lockScreen(this));
        addLabel(tracking,"Live speed uses your phone\u2019s standard notification system. Now Bar and Always On Display availability varies by device. On devices supporting native lock-screen widgets, add FW Speedometer Digital or Analogue from the lock-screen widget picker. No developer options required. "+SpeedNotice.liveUpdateStatus(this));
        settingButton(tracking,"Live Update system settings").setOnClickListener(v->SpeedNotice.openLiveSettings(this));
        settingButton(tracking,"Speed notification category").setOnClickListener(v->SpeedNotice.openChannelSettings(this));
        settingButton(tracking,"Check lock screen / AOD compatibility").setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Notification diagnostics").setMessage(SpeedNotice.diagnostics(this)).setNeutralButton("Copy report",(d,w)->{android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(android.content.ClipData.newPlainText("FW Speedometer diagnostics",SpeedNotice.diagnostics(this)));}).setPositiveButton("Close",null).show());
        addLabel(tracking,"Show speed in the status bar where Android supports it. Keeps GPS tracking while you use other apps, until you pause. Add FW Speedometer to Android Quick Settings to start or stop tracking even when the live notification is gone.");
        if(!ALL_TIME.equals(vehicleId))settingButton(tracking,"Reset saved trip distance").setOnClickListener(v->resetStatistic(0,true));
        if(!ALL_TIME.equals(vehicleId))settingButton(tracking,"Reset saved maximum speed").setOnClickListener(v->resetStatistic(1,true));
        if(!ALL_TIME.equals(vehicleId))settingButton(tracking,"Reset saved average speed").setOnClickListener(v->resetStatistic(2,true));
        settingButton(tracking,"Widget notifications").setOnClickListener(v->{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIFICATION_PERMISSION);else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));});
        settingButton(tracking,"Android overlay warning settings").setOnClickListener(v->openOverlayWarningSettings());
        settingButton(tracking,"Location settings").setOnClickListener(v->{if(!precise())requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},PERMISSION);else startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS));});
        LinearLayout software=settingSection(body,"App updates","Installed version "+BuildConfig.VERSION_NAME);
        Switch update=settingSwitch(software,"Automatic update checks",autoUpdate);settingButton(software,"Check for update").setOnClickListener(v->checkUpdate(true));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("FW Speedometer · Settings").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
        demoBtn.setOnClickListener(v->{dialog.dismiss();demoOptions();});
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            boolean imperial=units.getSelectedItemPosition()==1;int value;try{int entered=Integer.parseInt(warning.getText().toString());value=entered==SpeedBands.shown(canonicalWarning[0],imperial)?canonicalWarning[0]:SpeedBands.canonical(entered,imperial);}catch(Exception e){value=0;}
            if(value<10||value>300){warning.setError("Enter "+SpeedBands.shown(10,imperial)+" to "+SpeedBands.shown(300,imperial)+" "+SpeedBands.unit(imperial));return;}
            statView=statsView.getSelectedItemPosition();DailyStats.changeReset(prefs,dailyReset[0]);scheduleDailyRefresh();if(!roadEnabled.isChecked())RoadLimits.reset();else RoadLimits.clear();prefs.edit().putBoolean("roadLimitsEnabled",roadEnabled.isChecked()).putBoolean("roadAutoColour",roadColour.isChecked()).putBoolean("roadAutoWarning",roadBeep.isChecked()).putInt(vk("roadCap"),truckCap.isChecked()?90:0).putInt("roadAdvance",new int[]{0,200,500}[advance.getSelectedItemPosition()]).putInt(vk("statView"),statView).putInt("sessionHistoryMinimumSeconds",SessionHistoryPolicy.OPTIONS[historyMinimum.getSelectedItemPosition()]).putBoolean("averageMovingOnly",movingOnly.isChecked()).putBoolean("speedNotification",notice.isChecked()).putBoolean("speedOnLockScreen",aod.isChecked()).putBoolean("offsetTicks",tickStyle.getSelectedItemPosition()==1).apply();clearSpeedNotice();
            mph=imperial;limit=value;theme=colours.getSelectedItemPosition();range=rr[ranges.getSelectedItemPosition()];
            awake=keep.isChecked();night=dim.isChecked();alerts=beep.isChecked();autoUpdate=update.isChecked();colourBands=visual.isChecked();bands=draft[0];save();applyScreen();refreshControls();SpeedWidget.sample(this,speed,speedColour());SpeedWidget.renderAll(this);publishSpeedNotice();dialog.dismiss();
        }));dialog.show();
    }
    private void editBands(SpeedBands[] draft,CheckBox enabled,boolean imperial,Runnable applied){
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(8),dp(16),dp(8));
        addLabel(body,"Each colour starts at the entered speed ("+SpeedBands.unit(imperial)+"). Start at zero; add up to ten bands. Choose a preset or enter any #RRGGBB colour.");
        LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);body.addView(rows);
        ArrayList<EditText[]> fields=new ArrayList<>();
        for(int i=0;i<draft[0].starts.length;i++)addBandRow(rows,fields,draft[0].starts[i],draft[0].colours[i],imperial);
        Button add=button("ADD COLOUR BAND");body.addView(add);add.setOnClickListener(v->{
            if(fields.size()>=10){Toast.makeText(this,"Maximum ten bands",Toast.LENGTH_SHORT).show();return;}
            addBandRow(rows,fields,-1,0xff48baff,imperial);
        });
        Button defaults=button("RESTORE EXAMPLE");body.addView(defaults);defaults.setOnClickListener(v->{
            rows.removeAllViews();fields.clear();SpeedBands d=SpeedBands.defaults();for(int i=0;i<d.starts.length;i++)addBandRow(rows,fields,d.starts[i],d.colours[i],imperial);
        });
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Speed colour bands").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Apply",null).create();
        d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            try{
                if(fields.size()>10)throw new IllegalArgumentException();
                int[] starts=new int[fields.size()],colours=new int[fields.size()];
                for(int i=0;i<fields.size();i++){EditText[] pair=fields.get(i);int entered=Integer.parseInt(pair[0].getText().toString().trim());int original=(Integer)pair[0].getTag();starts[i]=original>=0&&entered==SpeedBands.shown(original,imperial)?original:SpeedBands.canonical(entered,imperial);colours[i]=SpeedBands.parseColour(pair[1].getText().toString().trim());}
                draft[0]=new SpeedBands(starts,colours);enabled.setChecked(true);applied.run();d.dismiss();
            }catch(IllegalArgumentException ex){Toast.makeText(this,"Use up to ten unique starts including zero (max "+SpeedBands.shown(300,imperial)+" "+SpeedBands.unit(imperial)+") and valid #RRGGBB colours.",Toast.LENGTH_LONG).show();}
        }));d.show();
    }
    private void addBandRow(LinearLayout rows,ArrayList<EditText[]> fields,int start,int colour,boolean imperial){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        EditText threshold=new EditText(this);threshold.setSingleLine(true);threshold.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);threshold.setHint("From");threshold.setTag(start);if(start>=0)threshold.setText(Integer.toString(SpeedBands.shown(start,imperial)));
        EditText hex=new EditText(this);hex.setSingleLine(true);hex.setTextSize(13);hex.setText(String.format(Locale.US,"#%06X",colour&0xffffff));
        Button pick=button("Colour"),remove=button("×");pick.setAllCaps(false);pick.setBackground(controlBackground(false));remove.setBackground(controlBackground(false));
        row.addView(threshold,new LinearLayout.LayoutParams(0,-2,1));row.addView(hex,new LinearLayout.LayoutParams(0,-2,1.6f));row.addView(pick,new LinearLayout.LayoutParams(0,-2,1.2f));row.addView(remove,new LinearLayout.LayoutParams(dp(44),-2));
        EditText[] pair={threshold,hex};fields.add(pair);rows.addView(row);
        String[] names={"Green","Amber","Red","Blue","Cyan","White","Purple","Pink","Orange","Yellow"};
        int[] palette={0xff35df78,0xffffbd28,0xffff4646,0xff48baff,0xff22d3ee,0xffeff3f7,0xffb68cff,0xffff70b7,0xffff8a24,0xffffeb3b};
        pick.setTextColor(colour);
        pick.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Choose a colour").setItems(names,(dialog,i)->{hex.setText(String.format(Locale.US,"#%06X",palette[i]&0xffffff));pick.setTextColor(palette[i]);}).show());
        remove.setOnClickListener(v->{if(fields.size()<=1)return;fields.remove(pair);rows.removeView(row);});
    }
    private void addLabel(LinearLayout l,String s){TextView t=new TextView(this);t.setText(s);t.setPadding(0,dp(10),0,0);l.addView(t);}
    private CheckBox check(LinearLayout l,String s,boolean val){CheckBox b=new CheckBox(this);b.setText(s);b.setChecked(val);l.addView(b);return b;}
    private void checkUpdate(boolean manual){if(updater!=null)updater.check(manual);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==51&&updater!=null)updater.onPermissionResult();
    }
    private void preUpdateBackup(){
        if(!handingOff)save();
        android.util.AtomicFile backup=new android.util.AtomicFile(new File(getFilesDir(),"pre-update-recovery.json"));
        FileOutputStream out=null;
        try{
            JSONObject snapshot=new JSONObject();
            for(Map.Entry<String,?> entry:prefs.getAll().entrySet())snapshot.put(entry.getKey(),entry.getValue());
            out=backup.startWrite();out.write(snapshot.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));backup.finishWrite(out);
        }catch(Exception e){if(out!=null)backup.failWrite(out);throw new IllegalStateException("Recovery snapshot failed; update cancelled",e);}
    }

    private class Dashboard extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final SegmentDisplay segmentDisplay=new SegmentDisplay();
        private float downX,downY,tapX,tapY;private boolean moved,cancelled;private long downTime,lastTap;private int pressedStat=-1;
        Dashboard(){super(MainActivity.this);setContentDescription("GPS speedometer. Swipe left or right to change display. Double tap speed to pause or resume GPS. Tap total distance to switch saved, session and daily statistics; tap a statistic to reset where supported.");setFocusable(true);setClickable(true);}
        private int statisticAt(float x,float y){
            if(performance||minimalMode()||locked)return -1;
            float w=getWidth(),h=getHeight();if(w<=0||h<=0||x<0||x>=w)return -1;
            if(w>h*1.15f){if(x<w*.72f)return -1;int row=(int)Math.floor((y-h*.07f)/(h*.115f));return row>=3&&row<=6?row-3:-1;}
            if(x>=w*.12f&&x<w*.88f&&y>=h*.151f&&y<h*.242f)return 3;
            if(y<h*.80f||y>=h*.905f)return -1;
            return Math.min(2,(int)(x/(w/3)));
        }
        @Override public boolean onTouchEvent(MotionEvent event){
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:downX=event.getX();downY=event.getY();downTime=event.getEventTime();moved=false;cancelled=false;pressedStat=-1;return true;
                case MotionEvent.ACTION_POINTER_DOWN:cancelled=true;lastTap=0;return true;
                case MotionEvent.ACTION_MOVE:if(Math.hypot(event.getX()-downX,event.getY()-downY)>ViewConfiguration.get(MainActivity.this).getScaledTouchSlop())moved=true;return true;
                case MotionEvent.ACTION_CANCEL:cancelled=true;pressedStat=-1;lastTap=0;return true;
                case MotionEvent.ACTION_UP:
                    if(cancelled)return true;
                    float dx=event.getX()-downX,dy=event.getY()-downY;
                    if(Math.abs(dx)>=Math.max(dp(45),getWidth()*.09f)&&Math.abs(dx)>Math.abs(dy)*1.25f){lastTap=0;cycle(dx<0?1:-1);return true;}
                    if(!moved&&Math.hypot(dx,dy)<=ViewConfiguration.get(MainActivity.this).getScaledTouchSlop()){
                        if(locked&&minimalMode()&&event.getEventTime()-downTime>=ViewConfiguration.getLongPressTimeout()){locked=false;refreshControls();return true;}
                        int first=statisticAt(downX,downY),last=statisticAt(event.getX(),event.getY());
                        if(first>=0&&first==last){lastTap=0;pressedStat=first;performClick();}
                        else if(first<0&&last<0&&!locked&&!performance&&event.getEventTime()-downTime<ViewConfiguration.getLongPressTimeout()){
                            long now=event.getEventTime();
                            if(lastTap>0&&now-lastTap<=650&&Math.hypot(downX-tapX,downY-tapY)<=dp(64)){lastTap=0;toggleTracking();}
                            else{lastTap=now;tapX=downX;tapY=downY;}
                        }else lastTap=0;
                    }else lastTap=0;
                    return true;
                default:return true;
            }
        }
        @Override public boolean performClick(){super.performClick();int stat=pressedStat;pressedStat=-1;if(stat>=0)resetStatistic(stat);return true;}
        void text(Canvas c,String s,float x,float y,float size,int color,boolean bold){
            p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextSize(size);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(bold?Typeface.create("sans-serif-medium",Typeface.BOLD):Typeface.create("sans-serif",Typeface.NORMAL));segmentDisplay.mixed(c,s,x,y,p,color);
        }
        void line(Canvas c,float x,float y,float xx,float yy,int col,float width){p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(width);p.setColor(col);c.drawLine(x,y,xx,yy,p);p.setStyle(Paint.Style.FILL);}
        int blend(int a,int b,float f){
            return Color.rgb(Math.round(Color.red(a)+(Color.red(b)-Color.red(a))*f),Math.round(Color.green(a)+(Color.green(b)-Color.green(a))*f),Math.round(Color.blue(a)+(Color.blue(b)-Color.blue(a))*f));
        }
        void segments(Canvas c,String value,float cx,float cy,float width,float height,int col){
            segmentDisplay.draw(c,value,cx,cy,width,DisplayGeometry.speedHeight(width,height),col,3);
        }
        void panel(Canvas c,RectF r,float radius,int border){
            p.setStyle(Paint.Style.FILL);p.setShader(null);p.setColor(Color.BLACK);
            c.drawRoundRect(r,radius,radius,p);p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(border);c.drawRoundRect(r,radius,radius,p);p.setStyle(Paint.Style.FILL);
        }
        void tile(Canvas c,String label,String value,float x,float y,float w,float h,float fs){
            float gap=dp(4);RectF r=new RectF(x+gap,y+gap,x+w-gap,y+h-gap);if(r.width()<=0||r.height()<=0)return;
            panel(c,r,Math.min(dp(22),r.height()*.40f),0xff222c35);
            float labelSize=Math.min(fs*.59f,h*.22f),valSize=Math.min(fs*1.24f,h*.44f);
            text(c,label,x+w/2,y+h*.33f,labelSize,0xffaebac6,false);
            p.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));p.setTextSize(valSize);float measured=segmentDisplay.measure(value,p,valSize*.82f);
            if(measured>w-gap*4)valSize*=Math.max(.25f,(w-gap*4)/measured);
            text(c,value,x+w/2,y+h*.75f,valSize,0xffe4edf5,true);
            
        }
        void dial(Canvas c,float cx,float cy,float r,float fs,int active,String digits){
            float start=145,sweep=250;
            int normalRange=SpeedBands.dialMax(MainActivity.this.range,mph);
            int range=DemoSession.active()?DemoSession.dialMaximum(normalRange,mph):normalRange;
            double speed=displaySpeed(displayedKmh());
            RectF outer=new RectF(cx-r,cy-r,cx+r,cy+r);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);p.setColor(Color.BLACK);c.drawCircle(cx,cy,r,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(r*.026f);
            p.setColor(0xff46515b);
            c.drawArc(outer,start,sweep,false,p);p.setShader(null);
            RectF track=new RectF(cx-r*.91f,cy-r*.91f,cx+r*.91f,cy+r*.91f);
            p.setStrokeWidth(r*.025f);p.setColor(0xff34404b);c.drawArc(track,start,sweep,false,p);
            if(Double.isFinite(speed)){p.setColor(active);c.drawArc(track,start,(float)(sweep*Math.min(speed,range)/range),false,p);}
            p.setStyle(Paint.Style.FILL);
            for(int v=0;v<=range;v+=5){
                double a=Math.toRadians(start+sweep*v/range);float cs=(float)Math.cos(a),sn=(float)Math.sin(a);int level=DialTicks.size(v,range,prefs.getBoolean("offsetTicks",false));boolean major=level==3;float inner=r*(major?.79f:level==2?.84f:.88f);
                line(c,cx+inner*cs,cy+inner*sn,cx+r*.90f*cs,cy+r*.90f*sn,major?0xffe1e7ed:level==2?0xffa7b5c7:0xff62717e,major?dp(2.5f):level==2?dp(1.7f):dp(1));
                if(major){float labelSize=DisplayGeometry.dialLabelSize(r,range,v,prefs.getBoolean("offsetTicks",false),Math.min(fs*1.25f,r*.155f));text(c,Integer.toString(v),cx+r*.62f*cs,cy+r*.62f*sn+labelSize*.34f,labelSize,0xffe3eaf0,true);}
            }
            if(Double.isFinite(speed)){
                double a=Math.toRadians(start+sweep*Math.min(speed,range)/range);
                float ux=(float)Math.cos(a),uy=(float)Math.sin(a),nx=-uy*r*.025f,ny=ux*r*.025f;
                Path needle=new Path();needle.moveTo(cx+ux*r*.79f,cy+uy*r*.79f);needle.lineTo(cx-ux*r*.15f+nx,cy-uy*r*.15f+ny);needle.lineTo(cx-ux*r*.15f-nx,cy-uy*r*.15f-ny);needle.close();
                p.setColor(active);p.setStyle(Paint.Style.FILL);p.setPathEffect(new CornerPathEffect(r*.012f));c.drawPath(needle,p);p.setPathEffect(null);
            }
            p.setColor(0xff37434d);c.drawCircle(cx,cy,r*.064f,p);p.setColor(0xff1c252d);c.drawCircle(cx,cy,r*.035f,p);
            // Keep the lower readout away from the zero/full-scale labels and needle.
            segments(c,digits,cx,cy+r*.62f,r*.72f,r*.38f,active);
            text(c,speedUnit(),cx,cy+r*.91f,Math.min(fs*.98f,r*.13f),active,true);
        }
        void drawPerformance(Canvas c,float w,float h,float fs,int active,String digits){
            boolean wide=w>h*1.15f;float label=Math.min(w,h)*.045f;
            text(c,"PERFORMANCE · CLOSED COURSE · "+vehicleName,w/2,h*.075f,label,0xffa7b5c7,true);
            text(c,run.status,w/2,h*.15f,label,run.active()?0xff35df78:secondary(),true);
            float cx=wide?w*.23f:w/2,cy=wide?h*.46f:h*.32f;
            segments(c,digits,cx,cy,wide?w*.40f:w*.72f,h*(wide?.34f:.20f),active);
            text(c,speedUnit(),cx,wide?h*.69f:h*.46f,label,active,true);
            String[] names={"0–60 km/h","0–100 km/h","0–60 mph","⅛ MILE","¼ MILE","¼ MILE FINISH"};
            String[] results={secs(run.sixty),secs(run.hundred),secs(run.sixtyMph),secs(run.eighth),secs(run.quarter),Double.isFinite(run.trap)?num(displaySpeed(run.trap*3.6))+" "+speedUnit():"—"};
            float x=wide?w*.46f:w*.04f,y=wide?h*.21f:h*.51f,tw=(wide?w*.52f:w*.92f)/2,th=h*(wide?.19f:.125f);
            for(int i=0;i<names.length;i++)tile(c,names[i],results[i],x+(i%2)*tw,y+(i/2)*th,tw,th,fs);
            text(c,String.format(Locale.US,"%.0f m · %.1f s",run.metres,run.elapsed),wide?cx:w/2,wide?h*.82f:h*.92f,label,secondary(),true);
            text(c,"GPS estimates · "+gps,w/2,h*.98f,label*.7f,0xffa7b5c7,false);
        }
        String secs(double v){return Double.isFinite(v)?String.format(Locale.US,"%.1f s",v):"—";}
        String num(double d){return Double.isFinite(d)?String.format(Locale.US,"%.0f",d):"—";}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);c.drawColor(Color.BLACK);
            float w=getWidth(),h=getHeight();if(w<1||h<1)return;
            boolean wide=w>h*1.15f;float fs=Math.min(w,h)*.055f;
            int active=speedColour();
            double shown=displayedKmh();String digits=Double.isFinite(shown)?Long.toString(Math.round(displaySpeed(shown))):"--";
            if(performance){drawPerformance(c,w,h,fs,active,digits);return;}
            if(mode==3){
                float radius=Math.min(w*.483f,h*.48f);
                dial(c,w/2,h*.50f,radius,Math.min(w,h)*.067f,active,digits);
                if(DemoSession.active())text(c,DemoSession.label(),w/2,h*.04f,fs*.62f,0xff80baff,true);
                return;
            }
            if(mode==2){
                // Centre the speed and units as one group, using the full available canvas.
                float digitHeight=DisplayGeometry.speedHeight(w*.95f,h*.77f);
                float unitSize=fs*1.12f,gap=fs*.60f;
                float top=(h-digitHeight-gap-unitSize)/2;
                segments(c,digits,w/2,top+digitHeight/2,w*.95f,digitHeight,active);
                text(c,speedUnit(),w/2,top+digitHeight+gap+unitSize*.82f,unitSize,active,true);
                if(DemoSession.active())text(c,DemoSession.label(),w/2,h*.04f,fs*.62f,0xff80baff,true);
                return;
            }
            text(c,vehicleName+" · "+statViewName(),w/2,h*.032f,fs*.65f,0xffc0cbd6,true);
            DrivingStats day=statView==DAILY?dailyForDisplay():null;
            String tripLabel=statView==DAILY?"DAILY TRIP":statView==SESSION||ALL_TIME.equals(vehicleId)?"SESSION TRIP":"TRIP ↻",maxLabel=statView==DAILY?"DAILY MAX":statView==SESSION?"SESSION MAX":ALL_TIME.equals(vehicleId)?"LIFE MAX":"MAX ↻",avgLabel=movingAverage()?(statView==DAILY?"DAY MOV AVG":statView==SESSION?"SESSION MOV AVG":ALL_TIME.equals(vehicleId)?"LIFE MOV AVG":"MOV AVG ↻"):(statView==DAILY?"DAILY AVG":statView==SESSION?"SESSION AVG":ALL_TIME.equals(vehicleId)?"LIFE AVG":"AVG ↻");
            float mainX=wide?w*.36f:w/2,mainY=wide?h*.49f:h*.52f;
            if(!wide){
                float top=h*.045f,th=h*.105f;
                tile(c,"TIME",new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()),0,top,w/3,th,fs);
                tile(c,"HEADING",Float.isFinite(bearing)?num(bearing)+"°":"—",w/3,top,w/3,th,fs);
                tile(c,"ALTITUDE",num(altitude)+(Double.isFinite(altitude)?" m":""),w*2/3,top,w/3,th,fs);
                tile(c,"TOTAL ↔",distanceText(shownTotal(),miles),w*.12f,h*.151f,w*.76f,h*.091f,fs*1.16f);
                tile(c,tripLabel,distanceText(shownTrip(day),miles),0,h*.80f,w/3,th,fs);
                tile(c,maxLabel,num(displaySpeed(shownMax(day))),w/3,h*.80f,w/3,th,fs);
                tile(c,avgLabel,num(displaySpeed(shownAverage(day))),w*2/3,h*.80f,w/3,th,fs);
            }else{
                float x=w*.72f,tw=w*.28f,th=h*.115f;
                String[] labels={"TIME","HEADING","ALTITUDE",tripLabel,maxLabel,avgLabel,"TOTAL ↔"};
                String[] values={new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()),Float.isFinite(bearing)?num(bearing)+"°":"—",num(altitude),distanceText(shownTrip(day),miles),num(displaySpeed(shownMax(day))),num(displaySpeed(shownAverage(day))),distanceText(shownTotal(),miles)};
                for(int i=0;i<labels.length;i++)tile(c,labels[i],values[i],x,h*.07f+i*th,tw,th,fs);
            }
            if(mode==0){
                float boxW=wide?w*.65f:w*.93f,boxH=wide?h*.76f:h*.51f;
                RectF r=new RectF(mainX-boxW/2,mainY-boxH/2,mainX+boxW/2,mainY+boxH/2);
                panel(c,r,Math.min(dp(32),r.height()*.22f),0xff222c35);
                text(c,"GPS SPEED",mainX,r.top+boxH*.13f,fs*.63f,0xffaebac6,true);
                segments(c,digits,mainX,mainY,boxW*.91f,boxH*.72f,active);
                text(c,speedUnit(),mainX,r.bottom-boxH*.055f,fs*1.12f,active,true);
            }else{
                float r=Math.min(w*(wide?.345f:.478f),h*(wide?.445f:.27f));
                dial(c,mainX,mainY,r,fs,active,digits);
            }
            String status=DemoSession.active()?DemoSession.label()+" · simulated speed":gps+(Float.isFinite(accuracy)?" · ±"+num(accuracy)+" m position":"")+(alerts?" · limit "+SpeedBands.shown(limit,mph)+" "+speedUnit():"");
            text(c,status,wide?w*.50f:w/2,h*.965f,fs*.55f,Double.isFinite(speed)?0xff75ca99:secondary(),false);
        }
    }
}
