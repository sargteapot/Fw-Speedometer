package nz.co.fordwalls.speedometer;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.os.*;
import android.widget.RemoteViews;
import java.util.HashMap;

/** Launcher-only double-tap switch for the actual floating overlay, not GPS widgets. */
public final class FloatingToggleWidget extends AppWidgetProvider {
    private static final String TAP="nz.co.fordwalls.speedometer.FLOAT_WIDGET_TAP";
    private static final HashMap<Integer,Long> taps=new HashMap<>();
    private static int[] ids(Context c){return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,FloatingToggleWidget.class));}
    static void renderAll(Context c){for(int id:ids(c))render(c,id);}
    private static void render(Context c,int id){
        boolean on=FloatingSpeedService.hasOverlay();
        RemoteViews view=new RemoteViews(c.getPackageName(),R.layout.float_toggle_widget);
        view.setTextViewText(R.id.float_toggle_state,on?"ON":"OFF");
        view.setTextColor(R.id.float_toggle_state,on?0xff35df78:0xffa7b5c7);
        view.setContentDescription(R.id.float_toggle_root,"Floating speedometer "+(on?"on":"off")+". Double tap to "+(on?"hide":"show")+".");
        Intent tap=new Intent(c,FloatingToggleWidget.class).setAction(TAP).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        view.setOnClickPendingIntent(R.id.float_toggle_root,PendingIntent.getBroadcast(c,id,tap,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        AppWidgetManager.getInstance(c).updateAppWidget(id,view);
    }
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] widgetIds){for(int id:widgetIds)render(c,id);}
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){render(c,id);}
    @Override public void onDeleted(Context c,int[] widgetIds){for(int id:widgetIds)taps.remove(id);}
    @Override public void onReceive(Context c,Intent i){
        if(!TAP.equals(i.getAction())){super.onReceive(c,i);return;}
        int id=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);boolean valid=false;
        for(int x:ids(c))if(x==id)valid=true;
        if(!valid)return;
        Bundle options=AppWidgetManager.getInstance(c).getAppWidgetOptions(id);
        if(options.getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY,AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)==AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD)return;
        long now=SystemClock.elapsedRealtime();Long first=taps.remove(id);
        if(first==null||now-first<0||now-first>650){taps.put(id,now);return;}
        FloatingSpeedService.toggleFromWidget(c);renderAll(c);
    }
}
