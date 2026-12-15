package nz.co.fordwalls.speedometer;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.widget.Toast;

/** Single master switch. All entry points run on the application's main thread. */
final class TrackingSwitch {
    private static boolean starting;
    static boolean active(Context c){
        return DemoSession.active()||(!SpeedWidget.paused(c)&&(starting||MainActivity.isTracking()||FloatingSpeedService.isActive()));
    }
    static void startingFinished(Context c,boolean success){
        starting=false;
        if(!success&&!MainActivity.isTracking()&&!FloatingSpeedService.isActive()){
            SpeedWidget.setPaused(c,true);SpeedWidget.setEnabled(c,false);SpeedNotice.clear(c);
        }
        TrackingTile.refresh(c);
    }
    static void stop(Context c,boolean closeDashboard){
        starting=false;
        if(DemoSession.active())DemoSession.end();
        MainActivity.pauseFromNotification(c);
        MainActivity.refreshDemo(c);
        if(closeDashboard)MainActivity.closeForWidget();
        TrackingTile.refresh(c);
    }
    static void startBackground(Context c){
        if(active(c)){SpeedWidget.setEnabled(c,SpeedWidget.present(c));return;}
        if(c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!SpeedNotice.allowed(c)){
            Toast.makeText(c,"Allow precise location and notifications in FW Speedometer first.",Toast.LENGTH_LONG).show();return;
        }
        if(!c.getSystemService(LocationManager.class).isProviderEnabled(LocationManager.GPS_PROVIDER)){
            Toast.makeText(c,"Enable GPS first",Toast.LENGTH_LONG).show();return;
        }
        if(!SpeedNotice.enabled(c)&&!SpeedWidget.present(c)){
            Toast.makeText(c,"Enable live speed notifications or add a home widget first.",Toast.LENGTH_LONG).show();return;
        }
        SessionHistory.restart(c.getSharedPreferences("settings",0),android.os.SystemClock.elapsedRealtime());SpeedWidget.setPaused(c,false);SpeedWidget.setEnabled(c,SpeedWidget.present(c));starting=true;
        try{c.startForegroundService(new Intent(c,FloatingSpeedService.class).setAction(SpeedWidget.present(c)?FloatingSpeedService.HOME_WIDGET:FloatingSpeedService.STATUS_ONLY));}
        catch(RuntimeException e){startingFinished(c,false);Toast.makeText(c,"Open FW Speedometer to resume tracking.",Toast.LENGTH_LONG).show();}
        TrackingTile.refresh(c);
    }
}
