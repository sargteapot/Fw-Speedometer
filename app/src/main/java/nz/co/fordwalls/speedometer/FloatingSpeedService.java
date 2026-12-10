package nz.co.fordwalls.speedometer;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.media.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public final class FloatingSpeedService extends Service implements LocationListener {
    private static FloatingSpeedService active;
    static final String CHANNEL="floating_speed";
    static final String HOME_WIDGET="nz.co.fordwalls.speedometer.HOME_WIDGET";
    private static final String STOP="nz.co.fordwalls.speedometer.STOP_FLOAT",LOCK="nz.co.fordwalls.speedometer.LOCK_FLOAT",UNLOCK="nz.co.fordwalls.speedometer.UNLOCK_FLOAT";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private WindowManager wm;
    private WindowManager.LayoutParams params;
    private LinearLayout widget;
    private TextView readout,unit;
    private LocationManager lm;
    private String vehicleId;
    private double metres,total,averageMetres,seconds,max,last=Double.NaN;
    private long lastStamp=0,fix=0,lastSave=0,lastBeep=0,trackingSinceMs;
    private int baseColour,limit;
    private boolean colours,alerts,started,closing,touchLocked,homeOnly,mph;
    private float requestedOpacity;
    private SpeedBands bands;
    private ToneGenerator tone;
    private float positionX,positionY;
    private final Runnable tick=new Runnable(){public void run(){
        if(closing)return;
        if(SpeedWidget.paused(FloatingSpeedService.this)){shutdown();return;}
        if((!homeOnly&&!Settings.canDrawOverlays(FloatingSpeedService.this))||(homeOnly&&(!SpeedWidget.enabled||!SpeedWidget.present(FloatingSpeedService.this)))||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){shutdown();return;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(CHANNEL)==null||nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE){shutdown();return;}
        if(fix>0&&SystemClock.elapsedRealtime()-fix>5000)invalidateFix();
        handler.postDelayed(this,500);
    }};
    static boolean isActive(){return active!=null;}
    static void stopForActivity(){if(active!=null)active.shutdown(true);}
    static void stopWidgetSession(Context c){if(active!=null)active.shutdown();}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(i!=null&&STOP.equals(i.getAction())){boolean close=SpeedWidget.enabled;SpeedWidget.setPaused(this,true);shutdown();if(close)MainActivity.closeForWidget();return START_NOT_STICKY;}
        if(i!=null&&(LOCK.equals(i.getAction())||UNLOCK.equals(i.getAction()))){
            if(started&&!closing)setTouchLocked(LOCK.equals(i.getAction()));
            else stopSelf();
            return START_NOT_STICKY;
        }
        if(started)return START_NOT_STICKY;
        if(closing){stopSelf();return START_NOT_STICKY;}
        homeOnly=i!=null&&HOME_WIDGET.equals(i.getAction());
        try{
            if((!homeOnly&&!Settings.canDrawOverlays(this))||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!getSystemService(NotificationManager.class).areNotificationsEnabled())throw new SecurityException();
            prefs=getSharedPreferences("settings",MODE_PRIVATE);mph=prefs.getBoolean("speedMph",false);
            vehicleId=prefs.getString("activeVehicle","default");
            metres=read("trip");total=read("total");averageMetres=prefs.contains(key("avgDistance"))?read("avgDistance"):metres;seconds=read("seconds");max=read("max");
            int theme=prefs.getInt(key("theme"),0);baseColour=theme==1?0xff48baff:theme==2?0xffeff3f7:0xffffa51c;
            colours=prefs.getBoolean(key("colourBands"),true);bands=SpeedBands.decode(prefs.getString(key("bands"),""));limit=prefs.getInt(key("limit"),90);alerts=prefs.getBoolean(key("alerts"),false);
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Speedometer tracking",NotificationManager.IMPORTANCE_LOW));
            if(nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)throw new SecurityException("Notification disabled");
            touchLocked=prefs.getBoolean("overlayLocked",false);
            requestedOpacity=Math.max(20,Math.min(100,prefs.getInt("overlayAlpha",85)))/100f;
            Notification note=notification();
            if(Build.VERSION.SDK_INT>=29)startForeground(71,note,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);else startForeground(71,note);
            if(SpeedWidget.paused(this)){shutdown();return START_NOT_STICKY;}
            if(homeOnly&&(!SpeedWidget.enabled||MainActivity.isTracking())){shutdown(MainActivity.isTracking());return START_NOT_STICKY;}
            if(!homeOnly){wm=(WindowManager)getSystemService(WINDOW_SERVICE);createWidget();}
            lm=(LocationManager)getSystemService(LOCATION_SERVICE);
            if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER))throw new IllegalStateException("GPS disabled");
            trackingSinceMs=SystemClock.elapsedRealtime();lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,500,0,this,Looper.getMainLooper());
            started=true;active=this;handler.post(tick);if(!homeOnly)MainActivity.overlayReady(true);
        }catch(RuntimeException ex){shutdown();if(!homeOnly)MainActivity.overlayReady(false);}
        return START_NOT_STICKY;
    }
    private float effectiveOpacity(){
        if(!touchLocked||Build.VERSION.SDK_INT<31)return requestedOpacity;
        android.hardware.input.InputManager input=getSystemService(android.hardware.input.InputManager.class);
        float maximum=input!=null?input.getMaximumObscuringOpacityForTouch():.8f;
        return Math.min(requestedOpacity,maximum);
    }
    private Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,FloatingSpeedService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent toggle=PendingIntent.getService(this,touchLocked?4:3,new Intent(this,FloatingSpeedService.class).setAction(touchLocked?UNLOCK:LOCK),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        if(homeOnly)return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_speed).setContentTitle("FW Speedometer").setContentText("Home-screen speed tracking active").setContentIntent(open).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).setOnlyAlertOnce(true).build();
        String status=touchLocked?"Locked · touch passes through":"Unlocked · drag to reposition";
        if(touchLocked&&effectiveOpacity()<requestedOpacity)status+=" · opacity limited by Android";
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_speed).setContentTitle("FW Speedometer")
            .setContentText(status).setStyle(new Notification.BigTextStyle().bigText(status)).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,touchLocked?"Unlock":"Lock",toggle).build())
            .addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).setOnlyAlertOnce(true).build();
    }
    private void applyTouchFlags(){
        if(touchLocked)params.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        else params.flags&=~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        params.alpha=effectiveOpacity();
    }
    private void setTouchLocked(boolean value){
        if(widget==null||closing)return;
        touchLocked=value;
        applyTouchFlags();
        try{wm.updateViewLayout(widget,params);}catch(RuntimeException e){shutdown();return;}
        prefs.edit().putBoolean("overlayLocked",touchLocked).apply();
        rememberPosition();
        getSystemService(NotificationManager.class).notify(71,notification());
    }
    private String key(String k){return "vehicle."+vehicleId+"."+k;}
    private double read(String k){try{return Double.parseDouble(prefs.getString(key(k),"0"));}catch(Exception e){return 0;}}
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void createWidget(){
        int size=Math.max(64,Math.min(224,prefs.getInt("overlaySize",112)));
        widget=new LinearLayout(this);widget.setOrientation(LinearLayout.VERTICAL);widget.setGravity(Gravity.CENTER);widget.setPadding(dp(4),dp(3),dp(4),dp(3));
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff151e26,0xff10171d,0xff0e151a});bg.setCornerRadius(dp(20));bg.setStroke(dp(1),0xff28343e);widget.setBackground(bg);
        readout=new TextView(this);readout.setGravity(Gravity.CENTER);readout.setIncludeFontPadding(false);readout.setTextSize(size*.46f);readout.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));readout.setMaxLines(1);readout.setAutoSizeTextTypeUniformWithConfiguration(12,Math.max(12,Math.round(size*.46f)),1,android.util.TypedValue.COMPLEX_UNIT_SP);readout.setText("--");readout.setTextColor(0xffa7b5c7);
        unit=new TextView(this);unit.setGravity(Gravity.CENTER);unit.setTextSize(Math.max(10,size*.105f));unit.setText(SpeedBands.unit(mph));unit.setTextColor(0xffa7b5c7);
        widget.addView(readout,new LinearLayout.LayoutParams(-1,0,1));widget.addView(unit,new LinearLayout.LayoutParams(-1,-2));
        params=new WindowManager.LayoutParams(dp(size),dp(size*.69f),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;
        applyTouchFlags();
        positionX=clamp(prefs.getFloat("overlayX",.92f));positionY=clamp(prefs.getFloat("overlayY",.2f));
        place();
        widget.setContentDescription("Floating GPS speed. Unlock in notification to drag.");
        widget.setOnTouchListener(new View.OnTouchListener(){
            float downX,downY;int startX,startY;boolean dragged;
            public boolean onTouch(View v,android.view.MotionEvent e){
                if(touchLocked)return false;
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:downX=e.getRawX();downY=e.getRawY();startX=params.x;startY=params.y;dragged=false;return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
                        if(Math.hypot(dx,dy)>ViewConfiguration.get(FloatingSpeedService.this).getScaledTouchSlop())dragged=true;
                        if(dragged){Point area=area();params.x=Math.max(0,Math.min(area.x,startX+Math.round(dx)));params.y=Math.max(0,Math.min(area.y,startY+Math.round(dy)));wm.updateViewLayout(widget,params);positionX=area.x==0?0:(float)params.x/area.x;positionY=area.y==0?0:(float)params.y/area.y;}
                        return true;
                    case MotionEvent.ACTION_UP:
                        rememberPosition();return true;
                    case MotionEvent.ACTION_CANCEL:rememberPosition();return true;
                    default:return true;
                }
            }
        });
        wm.addView(widget,params);
    }
    private float clamp(float v){return Math.max(0,Math.min(1,v));}
    private Point area(){
        Point p=new Point();wm.getDefaultDisplay().getSize(p);
        return new Point(Math.max(0,p.x-params.width),Math.max(0,p.y-params.height));
    }
    private void place(){Point a=area();params.x=Math.round(positionX*a.x);params.y=Math.round(positionY*a.y);}
    private void rememberPosition(){if(prefs!=null)prefs.edit().putFloat("overlayX",positionX).putFloat("overlayY",positionY).apply();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(widget!=null&&!closing){place();try{wm.updateViewLayout(widget,params);}catch(RuntimeException ignored){}}}
    private void invalidateFix(){lastStamp=fix=0;last=Double.NaN;SpeedWidget.clearFix(this);if(readout!=null){readout.setText("--");readout.setTextColor(0xffa7b5c7);unit.setTextColor(0xffa7b5c7);}}
    @Override public void onProviderEnabled(String provider){}
    @Override public void onProviderDisabled(String provider){invalidateFix();}
    @Override public void onStatusChanged(String provider,int status,Bundle extras){}
    @Override public void onLocationChanged(Location l){
        if(!started||closing||SpeedWidget.paused(this))return;
        long now=SystemClock.elapsedRealtime(),stamp=l.getElapsedRealtimeNanos()/1000000;
        if(stamp<trackingSinceMs)return;
        if(now-stamp>5000||stamp>now+1000||!l.hasSpeed()||!l.hasAccuracy()||l.getAccuracy()>40||(l.hasSpeedAccuracy()&&l.getSpeedAccuracyMetersPerSecond()>2.5f)||!Float.isFinite(l.getSpeed())||l.getSpeed()<0){invalidateFix();return;}
        double s=l.getSpeed();if(s<.45)s=0;
        if(lastStamp>0&&stamp>lastStamp&&stamp-lastStamp<=5000&&Double.isFinite(last)){
            double dt=(stamp-lastStamp)/1000.0,d=(last+s)*.5*dt;metres+=d;total+=d;averageMetres+=d;seconds+=dt;
        }
        lastStamp=fix=stamp;last=s;double kmh=s*3.6;max=Math.max(max,kmh);
        int color=colours?bands.displayColour(kmh,mph):baseColour;
        if(readout!=null){readout.setText(Long.toString(Math.round(SpeedBands.display(kmh,mph))));readout.setTextColor(color);unit.setTextColor(color);}
        SpeedWidget.sample(this,kmh,color);
        if(alerts&&kmh>limit&&now-lastBeep>3500){lastBeep=now;try{if(tone==null)tone=new ToneGenerator(AudioManager.STREAM_MUSIC,55);tone.startTone(ToneGenerator.TONE_PROP_BEEP,180);}catch(RuntimeException ignored){}}
        if(now-lastSave>10000){lastSave=now;persist();}
    }
    private void persist(){if(started&&prefs!=null)prefs.edit().putString(key("trip"),Double.toString(metres)).putString(key("avgDistance"),Double.toString(averageMetres)).putString(key("total"),Double.toString(total)).putString(key("seconds"),Double.toString(seconds)).putString(key("max"),Double.toString(max)).apply();}
    private void shutdown(){shutdown(false);}
    private void shutdown(boolean keepWidget){
        if(closing)return;closing=true;handler.removeCallbacksAndMessages(null);
        if(lm!=null)lm.removeUpdates(this);persist();rememberPosition();
        if(widget!=null&&wm!=null){try{wm.removeView(widget);}catch(RuntimeException ignored){}}
        widget=null;if(tone!=null){tone.release();tone=null;}
        if(active==this)active=null;
        if(!keepWidget&&SpeedWidget.enabled)SpeedWidget.setEnabled(this,false);else if(keepWidget)SpeedWidget.clearFix(this);
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){shutdown();super.onDestroy();}
}
