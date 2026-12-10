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
    static boolean present(Context c){return ids(c,Digital.class).length+ids(c,Analogue.class).length>0;}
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
    }
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)render(c,id,this instanceof Analogue);}
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){render(c,id,this instanceof Analogue);}
    @Override public void onDeleted(Context c,int[] ids){for(int id:ids)taps.remove(id);if(!present(c)&&enabled){setEnabled(c,false);FloatingSpeedService.stopWidgetSession(c);}}
    @Override public void onReceive(Context c,Intent i){
        if(!TAP.equals(i.getAction())){super.onReceive(c,i);return;}
        int id=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);
        boolean valid=false;for(int x:ids(c,getClass()))if(x==id)valid=true;
        if(!valid)return;
        long now=SystemClock.elapsedRealtime();Long first=taps.remove(id);
        if(first==null||now-first>650||now-first<0){taps.put(id,now);return;}
        if(enabled){
            setPaused(c,true);setEnabled(c,false);FloatingSpeedService.stopWidgetSession(c);MainActivity.closeForWidget();
            return;
        }
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel(FloatingSpeedService.CHANNEL);
        if(c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!nm.areNotificationsEnabled()||(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE)){
            Toast.makeText(c,"Open FW Speedometer settings and allow precise location and tracking notifications first.",Toast.LENGTH_LONG).show();return;
        }
        if(!c.getSystemService(LocationManager.class).isProviderEnabled(LocationManager.GPS_PROVIDER)){Toast.makeText(c,"Enable GPS first",Toast.LENGTH_LONG).show();return;}
        setPaused(c,false);setEnabled(c,true);
        if(FloatingSpeedService.isActive()||MainActivity.isTracking())return;
        try{c.startForegroundService(new Intent(c,FloatingSpeedService.class).setAction(FloatingSpeedService.HOME_WIDGET));}
        catch(RuntimeException e){setPaused(c,true);setEnabled(c,false);Toast.makeText(c,"Unable to start GPS. Open FW Speedometer and check permissions.",Toast.LENGTH_LONG).show();}
    }
    private static void render(Context c,int id,boolean analogue){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.speed_widget);
        Bundle size=AppWidgetManager.getInstance(c).getAppWidgetOptions(id);
        boolean mph=c.getSharedPreferences("settings",0).getBoolean("speedMph",false);
        int minW=size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,140),maxW=size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,minW);
        int minH=size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,analogue?140:70),maxH=size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,minH);
        boolean landscape=c.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int width=Math.max(1,landscape?maxW:minW),height=Math.max(1,landscape?minH:maxH);
        v.setImageViewBitmap(R.id.widget_image,art(analogue,mph,width,height));
        v.setContentDescription(R.id.widget_image,(analogue?"Analogue":"Digital")+" speedometer, "+(!enabled?"off":Double.isFinite(speed)?Math.round(SpeedBands.display(speed,mph))+" "+(mph?"miles per hour":"kilometres per hour"):"acquiring GPS")+". Double tap to toggle.");
        Class<?> target=analogue?Analogue.class:Digital.class;
        Intent tap=new Intent(c,target).setAction(TAP).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        v.setOnClickPendingIntent(R.id.widget_image,PendingIntent.getBroadcast(c,id,tap,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c).updateAppWidget(id,v);
    }
    private static void label(Canvas c,Paint p,String text,float x,float y,float size,int color){
        p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(size);p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));c.drawText(text,x,y,p);
    }
    private static Bitmap art(boolean analogue,boolean mph,int width,int height){
        // Bound the bitmap to avoid binder/launcher memory pressure. The independent rounded
        // background always fills the host cell, even if the host reports inaccurate dimensions.
        float factor=360f/Math.max(width,height);
        int w=Math.max(24,Math.round(width*factor)),h=Math.max(24,Math.round(height*factor));
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        int active=enabled&&Double.isFinite(speed)?colour:0xffa7b5c7;
        double shown=SpeedBands.display(speed,mph);
        String digits=enabled&&Double.isFinite(shown)?Long.toString(Math.round(shown)):"--";
        if(analogue){
            float scale=Math.min(w,h)/320f;
            c.translate(w/2f,h/2f);c.scale(scale,scale);
            float cx=0,cy=-3,r=151;
            int maximum=mph?120:200;
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(5);p.setColor(0xff46535e);
            c.drawArc(cx-r,cy-r,cx+r,cy+r,145,250,false,p);
            if(enabled&&Double.isFinite(shown)){p.setColor(active);c.drawArc(cx-r,cy-r,cx+r,cy+r,145,(float)(250*Math.min(shown,maximum)/maximum),false,p);}
            int step=mph?5:10;
            for(int n=0;n<=maximum;n+=step){
                double a=Math.toRadians(145+250*n/(double)maximum);float x=(float)Math.cos(a),y=(float)Math.sin(a);
                boolean major=n%(step*2)==0;
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(major?3:1.5f);p.setColor(0xffa7b5c7);c.drawLine(cx+x*r*.86f,cy+y*r*.86f,cx+x*r*.95f,cy+y*r*.95f,p);
                if(major)label(c,p,Integer.toString(n),cx+x*r*.73f,cy+y*r*.73f+7,20,0xffe3eaf0);
            }
            if(enabled&&Double.isFinite(shown)){
                double a=Math.toRadians(145+250*Math.min(shown,maximum)/maximum);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(active);c.drawLine(cx,cy,cx+(float)Math.cos(a)*r*.79f,cy+(float)Math.sin(a)*r*.79f,p);
            }
            p.setStyle(Paint.Style.FILL);p.setColor(0xff58636e);c.drawCircle(cx,cy,8,p);
            label(c,p,digits,cx,cy+91,enabled?62:52,active);
        }else{
            pixelDigits(c,p,digits,w,h,active);
        }
        return b;
    }
    // Original 5×7 pixel glyphs, deliberately square and without antialiasing.
    private static final int[][] PIXELS={
        {14,17,19,21,25,17,14},{4,12,4,4,4,4,14},{14,17,1,2,4,8,31},
        {30,1,1,14,1,1,30},{2,6,10,18,31,2,2},{31,16,16,30,1,1,30},
        {14,16,16,30,17,17,14},{31,1,2,4,8,8,8},{14,17,17,14,17,17,14},
        {14,17,17,15,1,1,14},{0,0,0,31,0,0,0}
    };
    private static void pixelDigits(Canvas c,Paint p,String text,int w,int h,int color){
        int slots=Math.max(3,text.length()),pixel=Math.max(1,(int)Math.min(w*.90f/(slots*6-1),h*.82f/7));
        int left=(w-(text.length()*6-1)*pixel)/2,top=(h-7*pixel)/2;
        p.setAntiAlias(false);p.setStyle(Paint.Style.FILL);p.setColor(color);
        for(int n=0;n<text.length();n++){
            char ch=text.charAt(n);int[] rows=PIXELS[ch>='0'&&ch<='9'?ch-'0':10];
            for(int y=0;y<7;y++)for(int x=0;x<5;x++)if((rows[y]&(1<<(4-x)))!=0){
                int px=left+(n*6+x)*pixel,py=top+y*pixel;c.drawRect(px,py,px+pixel,py+pixel,p);
            }
        }
        p.setAntiAlias(true);
    }
    public static final class Digital extends SpeedWidget {}
    public static final class Analogue extends SpeedWidget {}
}
