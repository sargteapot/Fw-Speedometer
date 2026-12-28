package nz.co.fordwalls.speedometer;

import android.Manifest;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.location.LocationManager;
import android.os.*;
import android.widget.RemoteViews;
import android.widget.Toast;
import java.util.HashMap;

/** Two launcher widgets share one explicit GPS session; no scheduled work while off. */
public class SpeedWidget extends AppWidgetProvider {
    static final String TAP="nz.co.fordwalls.speedometer.WIDGET_TAP";
    private static final HashMap<Integer,Long> taps=new HashMap<>();
    static boolean enabled=false;
    static boolean paused(Context c){return c.getSharedPreferences("settings",0).getBoolean("trackingPaused",false);}
    static void setPaused(Context c,boolean value){c.getSharedPreferences("settings",0).edit().putBoolean("trackingPaused",value).apply();}
    static boolean notificationsAllowed(Context c){NotificationManager nm=c.getSystemService(NotificationManager.class);NotificationChannel channel=nm.getNotificationChannel(FloatingSpeedService.CHANNEL);return nm.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);}
    private static double speed=Double.NaN;
    private static int colour=0xffa7b5c7;
    private static long lastDraw;
    private static String lastKey="";
    static int[] ids(Context c,Class<?> type){return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,type));}
    static boolean present(Context c){return ids(c,Digital.class).length+ids(c,Analogue.class).length+ids(c,BriefDigital.class).length+ids(c,BriefAnalogue.class).length>0;}
    static void setEnabled(Context c,boolean value){enabled=value;speed=Double.NaN;taps.clear();lastKey="";renderAll(c);}
    static void sample(Context c,double kmh,int color){
        if(!enabled||paused(c))return;
        speed=kmh;colour=color;
        String key=(Double.isFinite(kmh)?Long.toString(Math.round(kmh)):"--")+":"+color;
        long now=SystemClock.elapsedRealtime();
        if(key.equals(lastKey)||now-lastDraw<750)return;
        lastKey=key;lastDraw=now;renderAll(c);
    }
    static void clearFix(Context c){if(enabled&&Double.isFinite(speed)){speed=Double.NaN;lastKey="";renderAll(c);}}
    static void renderAll(Context c){
        for(int id:ids(c,Digital.class))render(c,id,false);
        for(int id:ids(c,Analogue.class))render(c,id,true);
        for(int id:ids(c,BriefDigital.class))renderBrief(c,id,false);
        for(int id:ids(c,BriefAnalogue.class))renderBrief(c,id,true);
    }
    private boolean brief(){return this instanceof BriefDigital||this instanceof BriefAnalogue;}
    private void renderInstance(Context c,int id){if(brief())renderBrief(c,id,this instanceof BriefAnalogue);else render(c,id,this instanceof Analogue);}
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){
        if(!enabled&&!paused(c)&&TrackingSwitch.active(c)&&!DemoSession.active())setEnabled(c,true);
        for(int id:ids)renderInstance(c,id);
    }
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){renderInstance(c,id);}
    @Override public void onDeleted(Context c,int[] ids){for(int id:ids)taps.remove(id);if(!present(c)&&enabled){setEnabled(c,false);if(!SpeedNotice.enabled(c)&&!MainActivity.isTracking()&&!FloatingSpeedService.hasOverlay())TrackingSwitch.stop(c,false);}}
    @Override public void onReceive(Context c,Intent i){
        if(!TAP.equals(i.getAction())){super.onReceive(c,i);return;}
        int id=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);
        boolean valid=false;for(int x:ids(c,getClass()))if(x==id)valid=true;
        if(!valid||brief()||keyguard(c,id))return;
        long now=SystemClock.elapsedRealtime();Long first=taps.remove(id);
        if(first==null||now-first>650||now-first<0){taps.put(id,now);return;}
        if(TrackingSwitch.active(c))TrackingSwitch.stop(c,true);
        else TrackingSwitch.startBackground(c);
    }
    private static boolean keyguard(Context c,int id){
        Bundle options=AppWidgetManager.getInstance(c).getAppWidgetOptions(id);
        return options.getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY,AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)==AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD;
    }
    private static void render(Context c,int id,boolean analogue){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.speed_widget);
        Bundle size=AppWidgetManager.getInstance(c).getAppWidgetOptions(id);
        boolean mph=c.getSharedPreferences("settings",0).getBoolean("speedMph",false);
        boolean onLockScreen=keyguard(c,id);
        int minW=size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,140),maxW=size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,minW);
        int minH=size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,analogue?140:70),maxH=size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,minH);
        boolean landscape=c.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int width=Math.max(1,landscape?maxW:minW),height=Math.max(1,landscape?minH:maxH);
        v.setImageViewBitmap(R.id.widget_image,art(c,analogue,mph,width,height,onLockScreen));
        v.setContentDescription(R.id.widget_image,(analogue?"Analogue":"Digital")+" speedometer, "+(DemoSession.active()?DemoSession.label():!enabled?"off":Double.isFinite(speed)?Math.round(SpeedBands.display(speed,mph))+" "+(mph?"miles per hour":"kilometres per hour"):"acquiring GPS")+(onLockScreen?". Read-only lock-screen display.":". Double tap to toggle."));
        Class<?> target=analogue?Analogue.class:Digital.class;
        Intent tap=new Intent(c,target).setAction(TAP).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        v.setOnClickPendingIntent(R.id.widget_image,onLockScreen?null:PendingIntent.getBroadcast(c,id,tap,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c).updateAppWidget(id,v);
    }
    /** Compact read-only Brief widgets. No GPS start or lock bypass from the widget. */
    private static void renderBrief(Context c,int id,boolean analogue){
        RemoteViews v=new RemoteViews(c.getPackageName(),analogue?R.layout.brief_analogue:R.layout.brief_digital);
        android.content.SharedPreferences pref=c.getSharedPreferences("settings",0);
        boolean mph=pref.getBoolean("speedMph",false),demo=DemoSession.active();
        double raw=demo?DemoSession.speed():enabled&&!paused(c)?speed:Double.NaN;
        double shown=SpeedBands.display(raw,mph);
        String digits=Double.isFinite(shown)?Long.toString(Math.round(shown)):"--";
        String unit=SpeedBands.unit(mph);
        v.setTextViewText(R.id.brief_speed,digits);
        v.setTextViewText(R.id.brief_unit,demo?"DEMO":unit);
        v.setContentDescription(R.id.brief_root,(demo?"Simulated ":"Live ")+"speed "+digits+" "+unit+". Tap to open app.");
        if(analogue){
            String key="vehicle."+pref.getString("activeVehicle","default")+".";
            int normal=SpeedBands.dialMax(pref.getInt(key+"range",200),mph);
            int maximum=demo?DemoSession.dialMaximum(normal,mph):normal;
            Bitmap gauge=Bitmap.createBitmap(120,120,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(gauge);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(9);p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x66ffffff);canvas.drawArc(12,12,108,108,145,250,false,p);
            p.setColor(Color.WHITE);
            if(Double.isFinite(shown)){
                float fraction=(float)Math.max(0,Math.min(1,shown/Math.max(1,maximum)));
                canvas.drawArc(12,12,108,108,145,250*fraction,false,p);
                double a=Math.toRadians(145+250*fraction);
                p.setStrokeWidth(5);canvas.drawLine(60,60,60+36*(float)Math.cos(a),60+36*(float)Math.sin(a),p);
            }
            p.setStyle(Paint.Style.FILL);canvas.drawCircle(60,60,5,p);
            v.setImageViewBitmap(R.id.brief_gauge,gauge);
        }
        Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        v.setOnClickPendingIntent(R.id.brief_root,PendingIntent.getActivity(c,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c).updateAppWidget(id,v);
    }
    private static void label(Canvas c,Paint p,String text,float x,float y,float size,int color){
        p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(size);p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));new SegmentDisplay().mixed(c,text,x,y,p,color);
    }
    private static Bitmap art(Context context,boolean analogue,boolean mph,int width,int height,boolean onLockScreen){
        // Bound the bitmap to avoid binder/launcher memory pressure. The independent rounded
        // background always fills the host cell, even if the host reports inaccurate dimensions.
        float factor=360f/Math.max(width,height);
        int w=Math.max(24,Math.round(width*factor)),h=Math.max(24,Math.round(height*factor));
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean demo=DemoSession.active();double raw=demo?DemoSession.speed():speed;boolean visible=demo||enabled;
        android.content.SharedPreferences pref=context.getSharedPreferences("settings",0);String key="vehicle."+pref.getString("activeVehicle","default")+".";int theme=pref.getInt(key+"theme",0);
        int demoColour=pref.getBoolean(key+"colourBands",true)?SpeedBands.decode(pref.getString(key+"bands","")).displayColour(raw,mph):theme==1?0xff48baff:theme==2?0xffeff3f7:0xffffa51c;
        int active=visible&&Double.isFinite(raw)?(demo?demoColour:colour):0xffa7b5c7;
        double shown=SpeedBands.display(raw,mph);
        String digits=visible&&Double.isFinite(shown)?Long.toString(Math.round(shown)):"--";
        if(analogue){
            float scale=Math.min(w,h)/320f;
            c.translate(w/2f,h/2f);c.scale(scale,scale);
            float cx=0,cy=-3,r=151;
            int normalMaximum=SpeedBands.dialMax(pref.getInt(key+"range",200),mph);
            int maximum=demo?DemoSession.dialMaximum(normalMaximum,mph):normalMaximum;
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(5);p.setColor(0xff46535e);
            c.drawArc(cx-r,cy-r,cx+r,cy+r,145,250,false,p);
            if(visible&&Double.isFinite(shown)){p.setColor(active);c.drawArc(cx-r,cy-r,cx+r,cy+r,145,(float)(250*Math.min(shown,maximum)/maximum),false,p);}
            int step=5;
            for(int n=0;n<=maximum;n+=step){
                double a=Math.toRadians(145+250*n/(double)maximum);float x=(float)Math.cos(a),y=(float)Math.sin(a);
                int level=DialTicks.size(n,maximum,pref.getBoolean("offsetTicks",false));boolean major=level==3;
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(major?3:level==2?2.1f:1.3f);p.setColor(major?0xffe3eaf0:level==2?0xffa7b5c7:0xff62717e);float inner=major?.79f:level==2?.85f:.89f;c.drawLine(cx+x*r*inner,cy+y*r*inner,cx+x*r*.95f,cy+y*r*.95f,p);
                if(major){float fs=DisplayGeometry.dialLabelSize(r,maximum,n,pref.getBoolean("offsetTicks",false),23);label(c,p,Integer.toString(n),cx+x*r*.62f,cy+y*r*.62f+fs*.34f,fs,0xffe3eaf0);}
            }
            if(visible&&Double.isFinite(shown)){
                double a=Math.toRadians(145+250*Math.min(shown,maximum)/maximum);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(active);c.drawLine(cx,cy,cx+(float)Math.cos(a)*r*.79f,cy+(float)Math.sin(a)*r*.79f,p);
            }
            p.setStyle(Paint.Style.FILL);p.setColor(0xff58636e);c.drawCircle(cx,cy,8,p);
            new SegmentDisplay().draw(c,digits,cx,cy+90,109,53,active,3);
            if(demo)label(c,p,DemoSession.label(),cx,cy+136,15,0xff80baff);
            else if(onLockScreen)label(c,p,SpeedBands.unit(mph),cx,cy+136,16,0xffa7b5c7);
        }else{
            new SegmentDisplay().draw(c,digits,w/2f,h*(demo?(onLockScreen?.54f:.60f):onLockScreen?.39f:.5f),w*.92f,h*(demo?(onLockScreen?.60f:.70f):onLockScreen?.68f:.88f),active,3);
            if(onLockScreen)label(c,p,SpeedBands.unit(mph),w/2f,h*.94f,Math.min(h*.18f,w*.09f),0xffa7b5c7);
            if(demo)label(c,p,DemoSession.label(),w/2f,h*.18f,Math.min(h*.17f,w*.08f),0xff80baff);
        }
        return b;
    }
    public static final class Digital extends SpeedWidget {}
    public static final class Analogue extends SpeedWidget {}
    public static final class BriefDigital extends SpeedWidget {}
    public static final class BriefAnalogue extends SpeedWidget {}
}
