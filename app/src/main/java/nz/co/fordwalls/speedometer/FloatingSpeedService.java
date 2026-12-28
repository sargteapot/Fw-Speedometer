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
    static final String STATUS_ONLY="nz.co.fordwalls.speedometer.STATUS_ONLY";
    static final String SHOW_OVERLAY="nz.co.fordwalls.speedometer.SHOW_OVERLAY";
    static final String DEMO="nz.co.fordwalls.speedometer.DEMO";
    private static final String STOP="nz.co.fordwalls.speedometer.STOP_FLOAT",LOCK="nz.co.fordwalls.speedometer.LOCK_FLOAT",UNLOCK="nz.co.fordwalls.speedometer.UNLOCK_FLOAT";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private WindowManager wm;
    private WindowManager.LayoutParams params;
    private OverlayView widget;
    private boolean positionLoaded;
    // Keep the overlay window alive while the activity is the sole GPS/statistics owner.
    private boolean dashboardOwnsGps,overlayOnlyStart;
    private LinearLayout adjustPanel;
    private WindowManager.LayoutParams adjustParams;
    private LocationManager lm;
    private String vehicleId;
    private DrivingStats lifetime=new DrivingStats();
    private DailyStats daily;
    private DrivingStats savedAverageMoving=new DrivingStats();
    private double metres,total,averageMetres,seconds,max,last=Double.NaN;
    private long lastStamp=0,fix=0,lastSave=0,lastBeep=0,trackingSinceMs;
    private int baseColour,limit;
    private boolean colours,alerts,started,closing,touchLocked,touchThrough,tapThrough,homeOnly,statusOnly,mph,demoOnly;
    private long demoWidgetAt, demoNoticeAt;
    private long noticeAt;
    private String noticeKey="";
    private float requestedOpacity;
    private long temporaryUntil;
    private final Runnable restoreSolid=()->finishTemporaryThrough();
    private SpeedBands bands;
    private ToneGenerator tone;
    private float positionX,positionY;
    private final Runnable tick=new Runnable(){public void run(){
        if(closing)return;
        if(temporaryUntil!=0&&SystemClock.elapsedRealtime()>=temporaryUntil)finishTemporaryThrough();
        if(closing)return;
        if(demoOnly){demoFrame();return;}
        if(SpeedWidget.paused(FloatingSpeedService.this)){shutdown();return;}
        if((!homeOnly&&!Settings.canDrawOverlays(FloatingSpeedService.this))||(homeOnly&&!SpeedNotice.enabled(FloatingSpeedService.this)&&(!SpeedWidget.enabled||!SpeedWidget.present(FloatingSpeedService.this)))||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){shutdown();return;}
        NotificationManager nm=getSystemService(NotificationManager.class);
        if(!nm.areNotificationsEnabled()||nm.getNotificationChannel(CHANNEL)==null||nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE){shutdown();return;}
        if(!dashboardOwnsGps&&fix>0&&SystemClock.elapsedRealtime()-fix>5000)invalidateFix();
        if(widget!=null&&RoadLimits.enabled(prefs))widget.invalidate();
        publishSpeedNotice();SpeedNotice.inspectBackground(FloatingSpeedService.this);handler.postDelayed(this,500);
    }};
    static boolean isActive(){return active!=null;}
    static boolean hasOverlay(){return active!=null&&!active.closing&&!active.demoOnly&&active.widget!=null;}
    static boolean takeTrackingForDashboard(){
        if(!hasOverlay())return false;
        FloatingSpeedService a=active;
        if(!a.dashboardOwnsGps){
            if(a.lm!=null)a.lm.removeUpdates(a);
            a.persist();
            a.dashboardOwnsGps=true;
            a.lastStamp=0;
            if(a.tone!=null){a.tone.release();a.tone=null;}
        }
        return true;
    }
    static boolean returnTrackingToOverlay(){
        if(!hasOverlay()||!active.dashboardOwnsGps)return false;
        FloatingSpeedService a=active;
        try{
            a.loadTrackingPreferences();
            a.lastStamp=0;a.lastSave=0;a.lastBeep=0;
            a.trackingSinceMs=SystemClock.elapsedRealtime();
            if(a.lm==null||!a.lm.isProviderEnabled(LocationManager.GPS_PROVIDER))throw new IllegalStateException("GPS disabled");
            if(a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)throw new SecurityException("Precise GPS permission revoked");
            a.lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,500,0,a,Looper.getMainLooper());
            a.dashboardOwnsGps=false;
            return true;
        }catch(RuntimeException e){a.shutdown(true);return false;}
    }
    static void showDashboardReading(double kmh,boolean mph,int color){
        if(!hasOverlay()||!active.dashboardOwnsGps)return;
        FloatingSpeedService a=active;
        a.mph=mph;a.last=kmh/3.6;a.fix=Double.isFinite(kmh)?SystemClock.elapsedRealtime():0;
        a.widget.setReading(SpeedNotice.reading(kmh,mph),SpeedBands.unit(mph),color);
        a.publishSpeedNotice();
    }
    static void hideOverlayForDashboard(){
        if(hasOverlay()&&active.dashboardOwnsGps)active.shutdown(true);
    }
    private void loadTrackingPreferences(){
        prefs=getSharedPreferences("settings",MODE_PRIVATE);mph=prefs.getBoolean("speedMph",false);
        vehicleId=prefs.getString("activeVehicle","default");
        metres=read("trip");total=read("total");averageMetres=prefs.contains(key("avgDistance"))?read("avgDistance"):metres;seconds=read("seconds");max=read("max");lifetime=LifetimeStats.read(prefs,vehicleId);daily=new DailyStats(prefs,vehicleId);savedAverageMoving=new DrivingStats(0,0,0,read("avgMovingDistance"),read("avgMovingSeconds"));
        int theme=prefs.getInt(key("theme"),0);baseColour=theme==1?0xff48baff:theme==2?0xffeff3f7:0xffffa51c;
        colours=prefs.getBoolean(key("colourBands"),true);bands=SpeedBands.decode(prefs.getString(key("bands"),""));limit=prefs.getInt(key("limit"),90);alerts=prefs.getBoolean(key("alerts"),false);
    }
    // Launcher toggle is independent of the master tracking switch.
    static void toggleFromWidget(Context c){
        if(DemoSession.active()){Toast.makeText(c,"Stop the demo first",Toast.LENGTH_SHORT).show();return;}
        if(hasOverlay()){active.hideFromWidget();return;}
        if(!Settings.canDrawOverlays(c)||c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!SpeedWidget.notificationsAllowed(c)){
            Toast.makeText(c,"Open FW Speedometer and set up FLOAT permissions first.",Toast.LENGTH_LONG).show();return;
        }
        LocationManager manager=c.getSystemService(LocationManager.class);
        if(manager==null||!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)){Toast.makeText(c,"Enable GPS first",Toast.LENGTH_LONG).show();return;}
        if(active!=null&&!active.closing&&active.started){active.showFromWidget();return;}
        boolean wasTracking=TrackingSwitch.active(c);
        if(!wasTracking){SessionHistory.restart(c.getSharedPreferences("settings",0),SystemClock.elapsedRealtime());SpeedWidget.setPaused(c,false);SpeedWidget.setEnabled(c,SpeedWidget.present(c));}
        try{c.startForegroundService(new Intent(c,FloatingSpeedService.class).setAction(SHOW_OVERLAY).putExtra("overlayOnlyStart",!wasTracking));}
        catch(RuntimeException ex){TrackingSwitch.startingFinished(c,false);Toast.makeText(c,"Open FW Speedometer and start FLOAT first.",Toast.LENGTH_LONG).show();}
    }
    private void loadOverlayPreferences(){
        touchLocked=prefs.getBoolean("overlayLocked",false);touchThrough=prefs.getBoolean("overlayTouchThrough",false);tapThrough=prefs.getBoolean("overlayTapThrough",true);
        requestedOpacity=OverlayOpacity.requested(prefs.getInt("overlayAlpha",85));
    }
    private void showFromWidget(){
        if(closing||demoOnly||widget!=null)return;
        boolean oldStatus=statusOnly;
        try{
            loadOverlayPreferences();wm=(WindowManager)getSystemService(WINDOW_SERVICE);createWidget();
            homeOnly=false;statusOnly=false;overlayOnlyStart=false;
            getSystemService(NotificationManager.class).notify(71,notification());
        }catch(RuntimeException e){
            removeOverlayWindow();homeOnly=true;statusOnly=oldStatus;
            Toast.makeText(this,"Unable to display floating speedometer",Toast.LENGTH_LONG).show();
        }
        FloatingToggleWidget.renderAll(this);
    }
    private void removeOverlayWindow(){
        handler.removeCallbacks(restoreSolid);temporaryUntil=0;rememberPosition();hideAdjustments();
        if(widget!=null&&wm!=null){try{wm.removeView(widget);}catch(RuntimeException ignored){}}
        widget=null;params=null;positionLoaded=false;
    }
    private void hideFromWidget(){
        if(dashboardOwnsGps&&MainActivity.isTracking()){shutdown(true);return;}
        if(overlayOnlyStart||(!SpeedWidget.present(this)&&!SpeedNotice.enabled(this))){TrackingSwitch.stop(this,false);return;}
        removeOverlayWindow();homeOnly=true;statusOnly=!SpeedWidget.present(this);
        getSystemService(NotificationManager.class).notify(71,notification());
        FloatingToggleWidget.renderAll(this);
    }
    static void refreshTapOpacity(){if(hasOverlay())active.refreshOverlayMode();}
    static void stopForActivity(){if(active!=null)active.shutdown(true);}
    static void stopWidgetSession(Context c){if(active!=null)active.shutdown();}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(i!=null&&STOP.equals(i.getAction())){TrackingSwitch.stop(this,false);shutdown();return START_NOT_STICKY;}
        if(i!=null&&(LOCK.equals(i.getAction())||UNLOCK.equals(i.getAction()))){
            if(started&&!closing)setTouchLocked(LOCK.equals(i.getAction()));
            else stopSelf();
            return START_NOT_STICKY;
        }
        if(started){if(i!=null&&SHOW_OVERLAY.equals(i.getAction()))showFromWidget();TrackingSwitch.startingFinished(this,true);return START_NOT_STICKY;}
        if(closing){stopSelf();if(i!=null&&DEMO.equals(i.getAction())){DemoSession.end();SpeedWidget.setEnabled(this,false);MainActivity.refreshDemo(this);}TrackingSwitch.startingFinished(this,false);return START_NOT_STICKY;}
        if(i!=null&&DEMO.equals(i.getAction())){startDemo(i.getBooleanExtra("floating",false));return START_NOT_STICKY;}
        boolean launcher=i!=null&&SHOW_OVERLAY.equals(i.getAction());
        overlayOnlyStart=launcher&&i.getBooleanExtra("overlayOnlyStart",false);
        statusOnly=i!=null&&STATUS_ONLY.equals(i.getAction());
        homeOnly=statusOnly||(i!=null&&HOME_WIDGET.equals(i.getAction()));
        try{
            if((!homeOnly&&!Settings.canDrawOverlays(this))||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!getSystemService(NotificationManager.class).areNotificationsEnabled())throw new SecurityException();
            loadTrackingPreferences();
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Speedometer tracking",NotificationManager.IMPORTANCE_LOW));
            if(nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)throw new SecurityException("Notification disabled");
            loadOverlayPreferences();
            Notification note=notification();
            if(Build.VERSION.SDK_INT>=29)startForeground(71,note,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);else startForeground(71,note);
            if(SpeedWidget.paused(this)){shutdown();TrackingSwitch.startingFinished(this,false);return START_NOT_STICKY;}
            if(homeOnly&&(MainActivity.isTracking()||(!SpeedWidget.enabled&&!SpeedNotice.enabled(this)))){shutdown(MainActivity.isTracking());TrackingSwitch.startingFinished(this,MainActivity.isTracking());return START_NOT_STICKY;}
            if(!homeOnly){wm=(WindowManager)getSystemService(WINDOW_SERVICE);createWidget();}
            lm=(LocationManager)getSystemService(LOCATION_SERVICE);
            if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER))throw new IllegalStateException("GPS disabled");
            trackingSinceMs=SystemClock.elapsedRealtime();dashboardOwnsGps=launcher&&MainActivity.isTracking();
            if(!dashboardOwnsGps)lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,500,0,this,Looper.getMainLooper());
            started=true;active=this;SpeedWidget.setEnabled(this,SpeedWidget.present(this));TrackingSwitch.startingFinished(this,true);noticeKey="--";noticeAt=SystemClock.elapsedRealtime();handler.post(tick);FloatingToggleWidget.renderAll(this);if(dashboardOwnsGps){SpeedNotice.clear(this);MainActivity.overlayEnded();}else if(!homeOnly&&!launcher)MainActivity.overlayReady(true);
        }catch(RuntimeException ex){shutdown();if(homeOnly||launcher)TrackingSwitch.startingFinished(this,false);if(launcher)Toast.makeText(this,"Unable to start FLOAT. Open FW Speedometer first.",Toast.LENGTH_LONG).show();else if(!homeOnly)MainActivity.overlayReady(false);}
        return START_NOT_STICKY;
    }
    private void startDemo(boolean floating){
        demoOnly=true;homeOnly=!floating;
        try{
            prefs=getSharedPreferences("settings",MODE_PRIVATE);mph=prefs.getBoolean("speedMph",false);
            vehicleId=prefs.getString("activeVehicle","default");int theme=prefs.getInt(key("theme"),0);
            baseColour=theme==1?0xff48baff:theme==2?0xffeff3f7:0xffffa51c;
            colours=prefs.getBoolean(key("colourBands"),true);bands=SpeedBands.decode(prefs.getString(key("bands"),""));
            touchLocked=prefs.getBoolean("overlayLocked",false);touchThrough=prefs.getBoolean("overlayTouchThrough",false);tapThrough=prefs.getBoolean("overlayTapThrough",true);requestedOpacity=OverlayOpacity.requested(prefs.getInt("overlayAlpha",85));
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Speedometer tracking",NotificationManager.IMPORTANCE_LOW));
            Notification note=demoNotification();
            if(Build.VERSION.SDK_INT>=34)startForeground(71,note,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(71,note);
            if(!DemoSession.active()||!SpeedNotice.allowed(this)){shutdown();return;}
            if(floating){if(!Settings.canDrawOverlays(this))throw new SecurityException();wm=(WindowManager)getSystemService(WINDOW_SERVICE);createWidget();}
            started=true;active=this;TrackingTile.refresh(this);MainActivity.demoReady(floating);handler.post(tick);
        }catch(RuntimeException e){shutdown();Toast.makeText(this,"Unable to run background demo",Toast.LENGTH_LONG).show();}
    }
    private Notification demoNotification(){
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,FloatingSpeedService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        String content=DemoSession.elapsed()<0?"Starts in "+DemoSession.countdown()+" s":SpeedNotice.reading(DemoSession.speed(),mph)+" "+SpeedBands.unit(mph)+" · simulated";
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_speed).setContentTitle("FW Speedometer · DEMO").setContentText(content).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"Stop demo",stop).build());
        if(temporaryThrough())b.setContentText(content+" · temporary touch-through");
        if(!homeOnly){PendingIntent toggle=PendingIntent.getService(this,touchLocked?4:3,new Intent(this,FloatingSpeedService.class).setAction(touchLocked?UNLOCK:LOCK),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);b.addAction(new Notification.Action.Builder(null,touchLocked?"Unlock":"Lock",toggle).build());}
        return b.build();
    }
    private void demoFrame(){
        if(!DemoSession.active()||!SpeedNotice.allowed(this)||(widget!=null&&!Settings.canDrawOverlays(this))){shutdown();return;}
        long elapsed=DemoSession.elapsed(),now=SystemClock.elapsedRealtime();
        if(elapsed>DemoSession.duration()+250){shutdown();return;}
        double value=DemoSession.speed();int color=colours?bands.displayColour(value,mph):baseColour;
        if(widget!=null)widget.setReading(elapsed<0?DemoSession.countdown():SpeedNotice.reading(value,mph),elapsed<0?"DEMO IN":"DEMO "+SpeedBands.unit(mph),color);
        MainActivity.refreshDemo(this);
        if(now-demoWidgetAt>=250){demoWidgetAt=now;SpeedWidget.renderAll(this);}
        if(now-demoNoticeAt>=1000){demoNoticeAt=now;try{getSystemService(NotificationManager.class).notify(71,demoNotification());}catch(RuntimeException ignored){}}
        handler.postDelayed(tick,50);
    }
    static float maximumOpacity(Context c){
        if(Build.VERSION.SDK_INT<31)return 1f;
        android.hardware.input.InputManager input=c.getSystemService(android.hardware.input.InputManager.class);
        return OverlayOpacity.window(input!=null?input.getMaximumObscuringOpacityForTouch():.8f);
    }
    private boolean temporaryThrough(){return temporaryUntil!=0;}
    private float windowOpacity(){return OverlayOpacity.windowForMode(touchThrough||temporaryThrough(),maximumOpacity(this));}
    private float displayOpacity(){return OverlayOpacity.forDisplay(requestedOpacity,prefs.getInt("overlayTapAlpha",Math.round(requestedOpacity*100)),temporaryThrough());}
    private int minimumTransparency(){return touchThrough?100-maximumOpacityPercent(this):0;}
    static int maximumOpacityPercent(Context c){return OverlayOpacity.maximumPercent(maximumOpacity(c));}
    private float effectiveOpacity(){return OverlayOpacity.visible(displayOpacity(),windowOpacity());}
    private Notification notification(){
        if(demoOnly)return demoNotification();
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,FloatingSpeedService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent toggle=PendingIntent.getService(this,touchLocked?4:3,new Intent(this,FloatingSpeedService.class).setAction(touchLocked?UNLOCK:LOCK),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        if(homeOnly)return SpeedNotice.decorate(this,new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_speed).setContentTitle("FW Speedometer").setContentText(statusOnly?"GPS speed tracking active":"Home-screen speed tracking active").setContentIntent(open).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).setOnlyAlertOnce(true),last*3.6,mph).build();
        String status=temporaryThrough()?"Temporary touch-through · restores automatically":touchLocked?(touchThrough?"Locked · touch passes through":tapThrough?"Locked · tap for 5 seconds of touch-through":"Locked · touches on widget blocked"):"Unlocked · drag to reposition";
        status+=" · Transparency "+(100-Math.round(effectiveOpacity()*100))+"%";
        return SpeedNotice.decorate(this,new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_speed).setContentTitle("FW Speedometer")
            .setContentText(status).setStyle(new Notification.BigTextStyle().bigText(status)).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,touchLocked?"Unlock":"Lock",toggle).build())
            .addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).setOnlyAlertOnce(true),last*3.6,mph).build();
    }
    private void publishSpeedNotice(){
        if(!started||closing||!SpeedNotice.enabled(this))return;
        String key=SpeedNotice.reading(last*3.6,mph)+SpeedBands.unit(mph);long now=SystemClock.elapsedRealtime();
        if(key.equals(noticeKey)||(Double.isFinite(last)&&now-noticeAt<1000))return;
        noticeKey=key;noticeAt=now;
        try{getSystemService(NotificationManager.class).notify(71,notification());}catch(RuntimeException ignored){}
    }
    private void applyTouchFlags(){
        if(touchLocked&&(touchThrough||temporaryThrough()))params.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        else params.flags&=~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        // Opacity depends on the selected touch-through mode, not whether position is locked.
        params.alpha=windowOpacity();
        if(widget!=null)widget.setVisualAlpha(OverlayOpacity.pixelAlpha(displayOpacity(),params.alpha));
    }
    private void refreshOverlayMode(){
        if(widget==null||closing)return;
        applyTouchFlags();
        try{wm.updateViewLayout(widget,params);}catch(RuntimeException e){shutdown();return;}
        try{getSystemService(NotificationManager.class).notify(71,notification());}catch(RuntimeException ignored){}
    }
    private void beginTemporaryThrough(){
        if(closing||widget==null||!touchLocked||touchThrough||!tapThrough||temporaryThrough())return;
        temporaryUntil=SystemClock.elapsedRealtime()+OverlayOpacity.TEMPORARY_MS;
        hideAdjustments();refreshOverlayMode();
        if(!closing)handler.postDelayed(restoreSolid,OverlayOpacity.TEMPORARY_MS);
    }
    private void finishTemporaryThrough(){
        handler.removeCallbacks(restoreSolid);
        if(!temporaryThrough())return;
        temporaryUntil=0;refreshOverlayMode();
    }
    private void setTouchLocked(boolean value){
        if(widget==null||closing)return;
        // The live slider value is authoritative; do not replace it when locking.
        handler.removeCallbacks(restoreSolid);temporaryUntil=0;
        touchLocked=value;
        if(value)hideAdjustments();
        applyTouchFlags();
        try{wm.updateViewLayout(widget,params);}catch(RuntimeException e){shutdown();return;}
        prefs.edit().putBoolean("overlayLocked",touchLocked).putInt("overlayAlpha",Math.round(requestedOpacity*100)).commit();
        rememberPosition();
        getSystemService(NotificationManager.class).notify(71,notification());
    }
    private String key(String k){return "vehicle."+vehicleId+"."+k;}
    private double read(String k){try{return Double.parseDouble(prefs.getString(key(k),"0"));}catch(Exception e){return 0;}}
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void createWidget(){
        int size=Math.max(64,Math.min(224,prefs.getInt("overlaySize",112)));
        widget=new OverlayView();
        widget.setReading("--",SpeedBands.unit(mph),0xffa7b5c7);
        params=new WindowManager.LayoutParams(dp(size),dp(size*.69f),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP|Gravity.LEFT;
        applyTouchFlags();
        positionX=OverlayPosition.clamp(prefs.getFloat("overlayX",.92f));positionY=OverlayPosition.clamp(prefs.getFloat("overlayY",.2f));
        place();
        widget.setContentDescription("Floating GPS speed. When locked, tap to temporarily allow touches through if enabled. Unlock in notification to drag.");
        widget.setOnClickListener(v->beginTemporaryThrough());
        widget.setOnTouchListener(new View.OnTouchListener(){
            float downX,downY;int startX,startY;boolean dragged;
            public boolean onTouch(View v,android.view.MotionEvent e){
                if(touchLocked){
                    switch(e.getActionMasked()){
                        case MotionEvent.ACTION_DOWN:downX=e.getRawX();downY=e.getRawY();dragged=false;break;
                        case MotionEvent.ACTION_MOVE:if(Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>ViewConfiguration.get(FloatingSpeedService.this).getScaledTouchSlop())dragged=true;break;
                        case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_CANCEL:dragged=true;break;
                        case MotionEvent.ACTION_UP:if(!dragged&&Math.hypot(e.getRawX()-downX,e.getRawY()-downY)<=ViewConfiguration.get(FloatingSpeedService.this).getScaledTouchSlop())v.performClick();break;
                    }
                    return true;
                }
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:hideAdjustments();downX=e.getRawX();downY=e.getRawY();startX=params.x;startY=params.y;dragged=false;return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
                        if(Math.hypot(dx,dy)>ViewConfiguration.get(FloatingSpeedService.this).getScaledTouchSlop())dragged=true;
                        if(dragged){Point area=area();params.x=Math.max(0,Math.min(area.x,startX+Math.round(dx)));params.y=Math.max(0,Math.min(area.y,startY+Math.round(dy)));wm.updateViewLayout(widget,params);positionX=OverlayPosition.fraction(params.x,area.x,positionX);positionY=OverlayPosition.fraction(params.y,area.y,positionY);}
                        return true;
                    case MotionEvent.ACTION_UP:
                        rememberPosition();if(dragged)showAdjustments();return true;
                    case MotionEvent.ACTION_CANCEL:rememberPosition();return true;
                    default:return true;
                }
            }
        });
        wm.addView(widget,params);
        positionLoaded=true;
    }
    /** Render a single ARGB bitmap with consistent pixel transparency. */
    private final class OverlayView extends View {
        private final SegmentDisplay display=new SegmentDisplay();
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint composite=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private Bitmap buffer;
        private int visualAlpha=255,color=0xffa7b5c7;
        private String value="--",suffix="";
        OverlayView(){super(FloatingSpeedService.this);}
        void setVisualAlpha(int alpha){visualAlpha=Math.max(0,Math.min(255,alpha));invalidate();}
        void setReading(String text,String units,int tint){
            if(!text.equals(value)||!units.equals(suffix)||tint!=color){value=text;suffix=units;color=tint;invalidate();}
        }
        @Override protected void onDraw(Canvas canvas){
            int w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
            if(buffer==null||buffer.getWidth()!=w||buffer.getHeight()!=h)buffer=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            buffer.eraseColor(Color.TRANSPARENT);
            Canvas c=new Canvas(buffer);
            float radius=Math.min(dp(20),h*.25f),inset=dp(1)*.5f;
            RectF bounds=new RectF(inset,inset,w-inset,h-inset);
            paint.setStyle(Paint.Style.FILL);paint.setShader(null);paint.setColor(Color.BLACK);
            c.drawRoundRect(bounds,radius,radius,paint);paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));paint.setColor(0xff28343e);
            c.drawRoundRect(bounds,radius,radius,paint);paint.setStyle(Paint.Style.FILL);
            float unitSize=Math.max(dp(10),w*.105f);
            boolean road=RoadLimits.enabled(prefs)&&!demoOnly;RoadLimits.Result roadInfo=road?RoadLimits.current(prefs):RoadLimits.Result.UNKNOWN;
            float cx=road?w*.34f:w/2f;
            display.draw(c,value,cx,h*.40f,w*(road?.62f:.90f),h*.70f,color,3);
            if(road){int shown=RoadLimits.displayLimit(prefs,roadInfo);boolean stale=roadInfo.current==0&&shown>0,estimated=RoadLimits.approximate(prefs);RoadLimitBadge.sign(c,paint,w*.81f,h*.34f,Math.min(w*.15f,h*.24f),shown,stale||estimated);if(roadInfo.ahead>0)RoadLimitBadge.label(c,paint,roadInfo.ahead+" AHEAD",w*.81f,h*.82f,Math.max(dp(6),w*.075f),0xffffa51c);else RoadLimitBadge.label(c,paint,stale?"LAST":estimated?"EST.":roadInfo.current>0?"MAX":"–",w*.81f,h*.82f,Math.max(dp(6),w*.075f),0xffa7b5c7);}
            paint.setTextSize(unitSize);paint.setTypeface(Typeface.DEFAULT);paint.setTextAlign(Paint.Align.CENTER);paint.setColor(color);
            display.mixed(c,suffix,cx,h*.93f,paint,color);
            // Apply alpha to the actual bitmap pixels on the software Canvas.
            if(visualAlpha<255)c.drawColor((visualAlpha<<24)|0x00ffffff,PorterDuff.Mode.DST_IN);
            canvas.drawBitmap(buffer,0,0,composite);
        }
    }
    private void hideAdjustments(){
        if(adjustPanel!=null&&wm!=null){try{wm.removeView(adjustPanel);}catch(RuntimeException ignored){}}
        adjustPanel=null;adjustParams=null;
    }
    private Point screenSize(){Point p=new Point();wm.getDefaultDisplay().getSize(p);return p;}
    private void placeAdjustments(){
        if(adjustPanel==null||adjustParams==null||params==null)return;
        Point screen=screenSize();int gap=dp(6),pw=adjustParams.width,ph=adjustParams.height;
        int right=params.x+params.width+gap,left=params.x-pw-gap;
        int x,y;
        if(right+pw<=screen.x){x=right;y=params.y+(params.height-ph)/2;}
        else if(left>=0){x=left;y=params.y+(params.height-ph)/2;}
        else{ x=params.x+(params.width-pw)/2;int below=params.y+params.height+gap,above=params.y-ph-gap;y=below+ph<=screen.y?below:above>=0?above:Math.max(0,Math.min(screen.y-ph,below));}
        adjustParams.x=Math.max(0,Math.min(Math.max(0,screen.x-pw),x));
        adjustParams.y=Math.max(0,Math.min(Math.max(0,screen.y-ph),y));
    }
    private TextView panelLabel(String value){
        TextView t=new TextView(this);t.setText(value);t.setTextColor(0xffe4edf5);t.setTextSize(12);t.setIncludeFontPadding(false);return t;
    }
    private void showAdjustments(){
        if(closing||touchLocked||widget==null||wm==null)return;
        hideAdjustments();
        Point screen=screenSize();
        adjustPanel=new LinearLayout(this);adjustPanel.setOrientation(LinearLayout.VERTICAL);adjustPanel.setPadding(dp(10),dp(8),dp(10),dp(6));
        GradientDrawable bg=new GradientDrawable();bg.setColor(Color.BLACK);bg.setCornerRadius(dp(14));bg.setStroke(dp(1),0xff394854);adjustPanel.setBackground(bg);
        int minTransparency=minimumTransparency();
        int currentTransparency=Math.max(minTransparency,100-Math.round(requestedOpacity*100));
        TextView sizeLabel=panelLabel("Size · "+prefs.getInt("overlaySize",112)+" dp"),alphaLabel=panelLabel("Transparency · "+currentTransparency+"%");
        SeekBar size=new SeekBar(this);size.setMax(160);size.setProgress(Math.max(0,Math.min(160,prefs.getInt("overlaySize",112)-64)));size.setContentDescription("Floating speedometer size");
        SeekBar transparency=new SeekBar(this);transparency.setMax(Math.max(0,80-minTransparency));transparency.setProgress(currentTransparency-minTransparency);transparency.setContentDescription("Floating speedometer transparency");
        adjustPanel.addView(sizeLabel,new LinearLayout.LayoutParams(-1,dp(18)));
        adjustPanel.addView(size,new LinearLayout.LayoutParams(-1,dp(36)));
        adjustPanel.addView(alphaLabel,new LinearLayout.LayoutParams(-1,dp(18)));
        adjustPanel.addView(transparency,new LinearLayout.LayoutParams(-1,dp(36)));
        Button done=new Button(this);done.setText("Done");done.setAllCaps(false);done.setTextSize(12);done.setTextColor(0xffe4edf5);done.setPadding(0,0,0,0);done.setMinHeight(0);done.setMinimumHeight(0);GradientDrawable buttonBg=new GradientDrawable();buttonBg.setColor(Color.BLACK);buttonBg.setStroke(dp(1),0xff394854);buttonBg.setCornerRadius(dp(10));done.setBackground(buttonBg);adjustPanel.addView(done,new LinearLayout.LayoutParams(-1,dp(32)));done.setOnClickListener(v->hideAdjustments());
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int progress,boolean user){if(!user||closing||touchLocked)return;int value=64+progress;sizeLabel.setText("Size · "+value+" dp");resizeWidget(value);}
            public void onStopTrackingTouch(SeekBar b){if(adjustPanel!=null){placeAdjustments();try{wm.updateViewLayout(adjustPanel,adjustParams);}catch(RuntimeException e){hideAdjustments();}}}
        });
        transparency.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int progress,boolean user){if(!user||closing||touchLocked)return;int percent=minTransparency+progress;requestedOpacity=OverlayOpacity.requested(100-percent);prefs.edit().putInt("overlayAlpha",100-percent).apply();alphaLabel.setText("Transparency · "+percent+"%");widget.setVisualAlpha(OverlayOpacity.pixelAlpha(requestedOpacity,params.alpha));}
            public void onStopTrackingTouch(SeekBar b){if(!closing)prefs.edit().putInt("overlayAlpha",Math.round(requestedOpacity*100)).commit();}
        });
        adjustParams=new WindowManager.LayoutParams(Math.min(dp(190),screen.x),Math.min(dp(156),screen.y),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        adjustParams.gravity=Gravity.TOP|Gravity.LEFT;placeAdjustments();
        try{wm.addView(adjustPanel,adjustParams);}catch(RuntimeException e){hideAdjustments();}
    }
    private void resizeWidget(int size){
        if(widget==null||closing||touchLocked)return;
        Point screen=screenSize();params.width=Math.min(dp(size),screen.x);params.height=Math.min(dp(size*.69f),screen.y);
        place();
        try{wm.updateViewLayout(widget,params);}catch(RuntimeException e){shutdown();return;}
        prefs.edit().putInt("overlaySize",size).commit();rememberPosition();
    }
    private float clamp(float v){return Math.max(0,Math.min(1,v));}
    private Point area(){
        Point p=new Point();wm.getDefaultDisplay().getSize(p);
        return new Point(Math.max(0,p.x-params.width),Math.max(0,p.y-params.height));
    }
    private void place(){Point a=area();params.x=Math.round(positionX*a.x);params.y=Math.round(positionY*a.y);}
    private void rememberPosition(){
        // Notification-only and launcher-widget sessions never own a floating position.
        if(prefs!=null&&OverlayPosition.canSave(positionLoaded,widget!=null,params!=null)){
            prefs.edit().putFloat("overlayX",positionX).putFloat("overlayY",positionY).commit();
        }
    }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);hideAdjustments();if(widget!=null&&!closing){place();applyTouchFlags();try{wm.updateViewLayout(widget,params);}catch(RuntimeException ignored){}}}
    private void invalidateFix(){RoadLimits.clear();lastStamp=fix=0;last=Double.NaN;SpeedWidget.clearFix(this);if(widget!=null)widget.setReading("--",SpeedBands.unit(mph),0xffa7b5c7);publishSpeedNotice();}
    @Override public void onProviderEnabled(String provider){}
    @Override public void onProviderDisabled(String provider){if(!dashboardOwnsGps)invalidateFix();}
    @Override public void onStatusChanged(String provider,int status,Bundle extras){}
    @Override public void onLocationChanged(Location l){
        if(demoOnly||dashboardOwnsGps||!started||closing||SpeedWidget.paused(this))return;
        long now=SystemClock.elapsedRealtime(),stamp=l.getElapsedRealtimeNanos()/1000000;
        if(stamp<trackingSinceMs)return;
        if(now-stamp>5000||stamp>now+1000||!l.hasSpeed()||!l.hasAccuracy()||l.getAccuracy()>40||(l.hasSpeedAccuracy()&&l.getSpeedAccuracyMetersPerSecond()>2.5f)||!Float.isFinite(l.getSpeed())||l.getSpeed()<0){invalidateFix();return;}
        RoadLimits.sample(this,prefs,l);
        double s=l.getSpeed();if(s<.45)s=0;
        if(lastStamp>0&&stamp>lastStamp&&stamp-lastStamp<=5000&&Double.isFinite(last)){
            double dt=(stamp-lastStamp)/1000.0,d=(last+s)*.5*dt;metres+=d;total+=d;averageMetres+=d;seconds+=dt;lifetime.addInterval(lastStamp,stamp,last,s,0);savedAverageMoving.addInterval(lastStamp,stamp,last,s,0);DrivingStats.sessionInterval(lastStamp,stamp,last,s);
        }
        if(daily!=null)daily.sample(System.currentTimeMillis(),now,lastStamp,stamp,last,s);
        lastStamp=fix=stamp;last=s;double kmh=s*3.6;max=Math.max(max,kmh);lifetime.add(0,0,kmh);DrivingStats.sessionSpeed(stamp,kmh);SessionHistory.note(vehicleId,System.currentTimeMillis()-(now-stamp));
        int mapped=RoadLimits.effective(prefs,vehicleId);
        int color=mapped>0&&prefs.getBoolean("roadAutoColour",false)?RoadLimitBadge.speedColour(kmh,mapped):colours?bands.displayColour(kmh,mph):baseColour;
        if(widget!=null)widget.setReading(Long.toString(Math.round(SpeedBands.display(kmh,mph))),SpeedBands.unit(mph),color);
        SpeedWidget.sample(this,kmh,color);publishSpeedNotice();
        if(((alerts&&kmh>limit)||(prefs.getBoolean("roadAutoWarning",false)&&mapped>0&&kmh>mapped))&&now-lastBeep>3500){lastBeep=now;try{if(tone==null)tone=new ToneGenerator(AudioManager.STREAM_MUSIC,55);tone.startTone(ToneGenerator.TONE_PROP_BEEP,180);}catch(RuntimeException ignored){}}
        if(now-lastSave>10000){lastSave=now;persist();}
    }
    private void persist(){
        if(demoOnly||dashboardOwnsGps||!started||prefs==null)return;
        SharedPreferences.Editor e=prefs.edit();
        if(daily!=null)daily.write(e,System.currentTimeMillis());
        SessionHistory.checkpoint(e);
        LifetimeStats.write(e,vehicleId,lifetime).putString(key("avgMovingDistance"),Double.toString(savedAverageMoving.movingMetres)).putString(key("avgMovingSeconds"),Double.toString(savedAverageMoving.movingSeconds)).putString(key("trip"),Double.toString(metres)).putString(key("avgDistance"),Double.toString(averageMetres)).putString(key("total"),Double.toString(total)).putString(key("seconds"),Double.toString(seconds)).putString(key("max"),Double.toString(max)).apply();
    }
    private void shutdown(){shutdown(false);}
    private void shutdown(boolean keepWidget){
        if(closing)return;keepWidget|=dashboardOwnsGps&&MainActivity.isTracking();if(!dashboardOwnsGps)RoadLimits.clear();closing=true;handler.removeCallbacksAndMessages(null);
        if(demoOnly){DemoSession.end();SpeedWidget.setEnabled(this,false);MainActivity.refreshDemo(this);}
        if(lm!=null)lm.removeUpdates(this);persist();if(started&&!demoOnly&&!keepWidget&&prefs!=null)SessionHistory.finish(prefs);rememberPosition();hideAdjustments();
        if(widget!=null&&wm!=null){try{wm.removeView(widget);}catch(RuntimeException ignored){}}
        widget=null;positionLoaded=false;if(tone!=null){tone.release();tone=null;}
        if(active==this)active=null;
        FloatingToggleWidget.renderAll(this);
        if(!keepWidget&&SpeedWidget.enabled)SpeedWidget.setEnabled(this,false);else if(keepWidget&&!dashboardOwnsGps)SpeedWidget.clearFix(this);
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();TrackingTile.refresh(this);if(dashboardOwnsGps)MainActivity.overlayEnded();
    }
    @Override public void onDestroy(){shutdown();super.onDestroy();}
}
