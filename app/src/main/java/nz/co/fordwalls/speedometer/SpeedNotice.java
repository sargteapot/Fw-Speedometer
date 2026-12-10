package nz.co.fordwalls.speedometer;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.os.*;

/** System-owned live speed notification; no extra location listener. */
final class SpeedNotice {
    static final int FOREGROUND_ID=72;
    static final String STOP="nz.co.fordwalls.speedometer.PAUSE_NOTICE";
    static boolean enabled(Context c){return c.getSharedPreferences("settings",0).getBoolean("speedNotification",true);}
    static boolean allowed(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel(FloatingSpeedService.CHANNEL);
        return nm.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
    }
    static String reading(double kmh,boolean mph){return Double.isFinite(kmh)?Long.toString(Math.round(SpeedBands.display(kmh,mph))):"--";}
    static Notification.Builder decorate(Context c,Notification.Builder b,double kmh,boolean mph){
        if(!enabled(c))return b;
        String digits=reading(kmh,mph),value=digits+" "+SpeedBands.unit(mph);
        b.setContentTitle(value+" · FW Speedometer").setShowWhen(false).setOnlyAlertOnce(true).setOngoing(true);
        // API 36 public Live Update methods, reached reflectively to keep SDK 35 build compatibility.
        boolean promoted=false;
        if(Build.VERSION.SDK_INT>=36){
            try{
                Notification.Builder.class.getMethod("setRequestPromotedOngoing",boolean.class).invoke(b,true);
                Notification.Builder.class.getMethod("setShortCriticalText",CharSequence.class).invoke(b,digits);
                promoted=Boolean.TRUE.equals(NotificationManager.class.getMethod("canPostPromotedNotifications").invoke(c.getSystemService(NotificationManager.class)));
            }catch(ReflectiveOperationException|RuntimeException ignored){}
        }
        { // Numeric icon remains useful even if the system declines promotion.
            Bitmap bitmap=Bitmap.createBitmap(72,72,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(bitmap);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.WHITE);p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));p.setTextAlign(Paint.Align.CENTER);p.setTextSize(72);
            Rect bounds=new Rect();p.getTextBounds(digits,0,digits.length(),bounds);
            float scale=Math.min(68f/Math.max(1,bounds.width()),66f/Math.max(1,bounds.height()));
            p.setTextSize(72*scale);p.getTextBounds(digits,0,digits.length(),bounds);
            float advance=p.measureText(digits);canvas.drawText(digits,36+advance/2-(bounds.left+bounds.right)/2f,36-(bounds.top+bounds.bottom)/2f,p);
            b.setSmallIcon(Icon.createWithBitmap(bitmap));
        }
        return b;
    }
    static void showDashboard(Context c,double speed,boolean mph){
        if(!enabled(c)||!allowed(c)||SpeedWidget.paused(c))return;
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(FloatingSpeedService.CHANNEL,"Speedometer tracking",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(c,72,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getBroadcast(c,73,new Intent(c,PauseReceiver.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b=new Notification.Builder(c,FloatingSpeedService.CHANNEL).setSmallIcon(R.drawable.ic_speed).setContentText(Double.isFinite(speed)?"Live GPS speed":"Waiting for GPS").setContentIntent(open).setDeleteIntent(stop).addAction(new Notification.Action.Builder(null,"Pause",stop).build()).setOngoing(true).setOnlyAlertOnce(true);
        try{nm.notify(FOREGROUND_ID,decorate(c,b,speed,mph).build());}catch(RuntimeException ignored){}
    }
    static void clear(Context c){c.getSystemService(NotificationManager.class).cancel(FOREGROUND_ID);}
    public static final class PauseReceiver extends BroadcastReceiver{
        @Override public void onReceive(Context c,Intent i){
            if(STOP.equals(i.getAction()))TrackingSwitch.stop(c,false);
        }
    }
}
