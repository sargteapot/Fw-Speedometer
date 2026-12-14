package nz.co.fordwalls.speedometer;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.os.*;

/** System-owned live speed notification; no extra location listener. */
final class SpeedNotice {
    static final int FOREGROUND_ID=72;
    private static String lastBackground="Not checked in this app process.";
    private static long lastBackgroundCheck;
    static final String STOP="nz.co.fordwalls.speedometer.PAUSE_NOTICE";
    static boolean enabled(Context c){return c.getSharedPreferences("settings",0).getBoolean("speedNotification",true);}
    static boolean lockScreen(Context c){return c.getSharedPreferences("settings",0).getBoolean("speedOnLockScreen",false);}
    static String liveUpdateStatus(Context c){
        if(Build.VERSION.SDK_INT<36)return "Live Update support requires newer Android software.";
        try{
            boolean allowed=Boolean.TRUE.equals(NotificationManager.class.getMethod("canPostPromotedNotifications").invoke(c.getSystemService(NotificationManager.class)));
            return allowed?"Android permits Live Updates. Samsung controls Now Bar and AOD visibility.":"Live Updates are not currently allowed by Android. Check system notification settings.";
        }catch(ReflectiveOperationException|RuntimeException ignored){return "Live Update availability could not be checked on this device.";}
    }
    private static String eligible(Notification n){
        if(Build.VERSION.SDK_INT<36)return "Not supported";
        try{return Boolean.TRUE.equals(Notification.class.getMethod("hasPromotableCharacteristics").invoke(n))?"Yes":"No";}
        catch(ReflectiveOperationException|RuntimeException ignored){return "Unavailable";}
    }
    private static String promoted(Notification n){
        if(Build.VERSION.SDK_INT<36)return "Not supported";
        try{int flag=Notification.class.getField("FLAG_PROMOTED_ONGOING").getInt(null);return (n.flags&flag)!=0?"Yes":"No";}
        catch(ReflectiveOperationException|RuntimeException ignored){return "Unavailable";}
    }
    private static String posted(Context c,int id){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        try{
            for(android.service.notification.StatusBarNotification entry:nm.getActiveNotifications()){
                if(entry.getId()!=id)continue;
                Notification n=entry.getNotification();
                return "Posted: Yes\nPromotion requested: "+(n.extras.getBoolean("android.requestPromotedOngoing",false)?"Yes":"No")+"\nEligible: "+eligible(n)+"\nPromoted by Android: "+promoted(n)+"\nPublic visibility: "+(n.visibility==Notification.VISIBILITY_PUBLIC?"Yes":"No");
            }
        }catch(RuntimeException ignored){return "Could not inspect posted notification";}
        return "Posted: No";
    }
    static void inspectBackground(Context c){
        long now=SystemClock.elapsedRealtime();
        if(now-lastBackgroundCheck<5000)return;
        lastBackgroundCheck=now;lastBackground=posted(c,71);
    }
    static String diagnostics(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel channel=nm.getNotificationChannel(FloatingSpeedService.CHANNEL);
        String importance=channel==null?"Not created":channel.getImportance()==NotificationManager.IMPORTANCE_NONE?"Blocked":channel.getImportance()==NotificationManager.IMPORTANCE_MIN?"Minimum":channel.getImportance()==NotificationManager.IMPORTANCE_LOW?"Low / silent":channel.getImportance()==NotificationManager.IMPORTANCE_DEFAULT?"Default":"High";
        String visibility=channel==null?"Unknown":channel.getLockscreenVisibility()==Notification.VISIBILITY_SECRET?"Hidden":channel.getLockscreenVisibility()==Notification.VISIBILITY_PRIVATE?"Private":channel.getLockscreenVisibility()==Notification.VISIBILITY_PUBLIC?"Public":"System default";
        return "Android "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")\nNotifications allowed: "+(nm.areNotificationsEnabled()?"Yes":"No")+"\nLive speed enabled: "+(enabled(c)?"Yes":"No")+"\nLock screen / AOD enabled: "+(lockScreen(c)?"Yes":"No")+"\nTracking paused: "+(SpeedWidget.paused(c)?"Yes":"No")+"\nChannel importance: "+importance+"\nChannel lock visibility: "+visibility+"\n"+liveUpdateStatus(c)+"\n\nDashboard notification\n"+posted(c,FOREGROUND_ID)+"\n\nLast background notification check\n"+lastBackground;
    }
    static void openChannelSettings(Context c){
        try{c.startActivity(new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,c.getPackageName()).putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,FloatingSpeedService.CHANNEL));}
        catch(RuntimeException ignored){openLiveSettings(c);}
    }
    static void openLiveSettings(Context c){
        if(Build.VERSION.SDK_INT>=36){
            try{
                c.startActivity(new Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS").putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,c.getPackageName()).putExtra(Intent.EXTRA_PACKAGE_NAME,c.getPackageName()));
                return;
            }catch(RuntimeException ignored){}
        }
        try{c.startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,c.getPackageName()));}catch(RuntimeException ignored){}
    }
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
        b.setVisibility(lockScreen(c)?Notification.VISIBILITY_PUBLIC:Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_STATUS);
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        // API 36 public Live Update methods, reached reflectively to keep SDK 35 build compatibility.
        if(Build.VERSION.SDK_INT>=36){
            // The public builder setter was added in 36.1. The documented extra also works
            // on base API 36, including OEM implementations without that setter.
            Bundle request=new Bundle();request.putBoolean("android.requestPromotedOngoing",true);request.putString("android.shortCriticalText",digits);b.addExtras(request);
            try{Notification.Builder.class.getMethod("setRequestPromotedOngoing",boolean.class).invoke(b,true);}
            catch(ReflectiveOperationException|RuntimeException ignored){}
            // Android's actual public method takes String, not CharSequence.
            try{Notification.Builder.class.getMethod("setShortCriticalText",String.class).invoke(b,digits);}
            catch(ReflectiveOperationException|RuntimeException ignored){}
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
