package nz.co.fordwalls.speedometer;

import android.app.Activity;
import android.os.*;
import android.widget.TextView;

/** Visible, nonexported launch target for Android's location foreground-service rules. */
public final class ResumeTrackingActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean requested;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        TextView text=new TextView(this);text.setText("Starting FW Speedometer…");text.setGravity(android.view.Gravity.CENTER);setContentView(text);
    }
    @Override protected void onResume(){
        super.onResume();
        if(requested)return;requested=true;
        handler.postDelayed(()->{
            if(isFinishing()||isDestroyed())return;
            TrackingSwitch.startBackground(this);
            handler.postDelayed(()->{if(!isFinishing())finish();},900);
        },150);
    }
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
