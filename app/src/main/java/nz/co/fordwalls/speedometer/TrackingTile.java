package nz.co.fordwalls.speedometer;

import android.app.PendingIntent;
import android.content.*;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** A system Quick Settings switch remains available when the live notification is gone. */
public final class TrackingTile extends TileService {
    static void refresh(Context c){try{TileService.requestListeningState(c,new ComponentName(c,TrackingTile.class));}catch(RuntimeException ignored){}}
    @Override public void onStartListening(){super.onStartListening();update();}
    private void update(){
        Tile t=getQsTile();if(t==null)return;
        boolean on=TrackingSwitch.active(this);
        t.setState(on?Tile.STATE_ACTIVE:Tile.STATE_INACTIVE);
        t.setLabel("FW Speedometer");
        if(Build.VERSION.SDK_INT>=29)t.setSubtitle(DemoSession.active()?"Demo":on?"Tracking":"Paused");
        t.updateTile();
    }
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Override public void onClick(){
        super.onClick();
        if(TrackingSwitch.active(this)){TrackingSwitch.stop(this,false);update();return;}
        Runnable start=()->{
            Intent i=new Intent(this,ResumeTrackingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if(Build.VERSION.SDK_INT>=34)startActivityAndCollapse(PendingIntent.getActivity(this,90,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
            else startActivityAndCollapse(i);
        };
        if(isLocked())unlockAndRun(start);else start.run();
    }
}
