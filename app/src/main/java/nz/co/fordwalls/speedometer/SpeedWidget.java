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
    private static double speed=Double.NaN;
    private static int colour=0xffa7b5c7;
    private static long lastDraw;
    private static String lastKey="";
    static int[] ids(Context c,Class<?> type){return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,type));}
    static boolean present(Context c){return ids(c,Digital.class).length+ids(c,Analogue.class).length>0;}
    static void setEnabled(Context c,boolean value){enabled=value;speed=Double.NaN;taps.clear();lastKey="";renderAll(c);}
    static void sample(Context c,double kmh,int color){
        if(!enabled)return;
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
            setEnabled(c,false);FloatingSpeedService.stopWidgetSession(c);MainActivity.closeForWidget();
            return;
        }
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel(FloatingSpeedService.CHANNEL);
        if(c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!nm.areNotificationsEnabled()||(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE)){
            Toast.makeText(c,"Open FW Speedometer settings and allow precise location and tracking notifications first.",Toast.LENGTH_LONG).show();return;
        }
        if(!c.getSystemService(LocationManager.class).isProviderEnabled(LocationManager.GPS_PROVIDER)){Toast.makeText(c,"Enable GPS first",Toast.LENGTH_LONG).show();return;}
        setEnabled(c,true);
        if(FloatingSpeedService.isActive()||MainActivity.isTracking())return;
        try{c.startForegroundService(new Intent(c,FloatingSpeedService.class).setAction(FloatingSpeedService.HOME_WIDGET));}
        catch(RuntimeException e){setEnabled(c,false);Toast.makeText(c,"Unable to start GPS. Open FW Speedometer and check permissions.",Toast.LENGTH_LONG).show();}
    }
    private static void render(Context c,int id,boolean analogue){
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.speed_widget);
        v.setImageViewBitmap(R.id.widget_image,art(analogue));
        v.setContentDescription(R.id.widget_image,(analogue?"Analogue":"Digital")+" speedometer, "+(!enabled?"off":Double.isFinite(speed)?Math.round(speed)+" kilometres per hour":"acquiring GPS")+". Double tap to toggle.");
        Class<?> target=analogue?Analogue.class:Digital.class;
        Intent tap=new Intent(c,target).setAction(TAP).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        v.setOnClickPendingIntent(R.id.widget_image,PendingIntent.getBroadcast(c,id,tap,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c).updateAppWidget(id,v);
    }
    private static void label(Canvas c,Paint p,String text,float x,float y,float size,int color){
        p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(size);p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));c.drawText(text,x,y,p);
    }
    private static Bitmap art(boolean analogue){
        int w=320,h=analogue?320:180;
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xff10171d);c.drawRoundRect(3,3,w-3,h-3,32,32,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0xff34414c);c.drawRoundRect(4,4,w-4,h-4,32,32,p);p.setStyle(Paint.Style.FILL);
        int active=enabled&&Double.isFinite(speed)?colour:0xffa7b5c7;
        String digits=Double.isFinite(speed)?Long.toString(Math.round(speed)):"--";
        if(analogue){
            float cx=160,cy=147,r=123;
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(5);p.setColor(0xff46535e);
            c.drawArc(cx-r,cy-r,cx+r,cy+r,145,250,false,p);
            if(enabled&&Double.isFinite(speed)){p.setColor(active);c.drawArc(cx-r,cy-r,cx+r,cy+r,145,(float)(250*Math.min(speed,200)/200),false,p);}
            for(int n=0;n<=200;n+=10){
                double a=Math.toRadians(145+250*n/200.0);float x=(float)Math.cos(a),y=(float)Math.sin(a);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(n%20==0?3:1.5f);p.setColor(0xffa7b5c7);c.drawLine(cx+x*r*.86f,cy+y*r*.86f,cx+x*r*.95f,cy+y*r*.95f,p);
                if(n%20==0)label(c,p,Integer.toString(n),cx+x*r*.72f,cy+y*r*.72f+6,18,0xffe3eaf0);
            }
            if(enabled&&Double.isFinite(speed)){
                double a=Math.toRadians(145+250*Math.min(speed,200)/200);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(5);p.setColor(active);c.drawLine(cx,cy,cx+(float)Math.cos(a)*r*.79f,cy+(float)Math.sin(a)*r*.79f,p);
            }
            p.setStyle(Paint.Style.FILL);p.setColor(0xff58636e);c.drawCircle(cx,cy,8,p);
            label(c,p,enabled?digits:"OFF",cx,cy+71,enabled?48:35,active);
            label(c,p,"km/h",cx,cy+95,18,active);
            label(c,p,enabled?"Double tap to stop":"Double tap to start",cx,302,14,0xff8998a5);
        }else{
            label(c,p,enabled?digits:"OFF",160,112,enabled?96:60,active);
            label(c,p,"km/h",160,142,22,active);
            label(c,p,enabled?"Double tap to stop":"Double tap to start",160,166,14,0xff8998a5);
        }
        return b;
    }
    public static final class Digital extends SpeedWidget {}
    public static final class Analogue extends SpeedWidget {}
}
