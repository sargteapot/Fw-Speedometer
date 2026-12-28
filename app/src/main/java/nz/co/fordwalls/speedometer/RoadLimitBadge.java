package nz.co.fordwalls.speedometer;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.view.View;
import java.util.function.Supplier;

/** Compact, independent strip; avoids moving or crowding the driving controls. */
final class RoadLimitBadge extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SharedPreferences prefs;
    private final Supplier<String> vehicle;
    RoadLimitBadge(Context c,SharedPreferences prefs,Supplier<String> vehicle){super(c);this.prefs=prefs;this.vehicle=vehicle;setContentDescription("NZTA mapped road speed limit, advisory only");}
    static int speedColour(double kmh,int limit){return kmh>limit?0xffff4646:kmh>=limit-5?0xffffbd28:0xff35df78;}
    static void label(Canvas c,Paint p,String text,float x,float y,float size,int colour){
        p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(colour);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));p.setTextAlign(Paint.Align.CENTER);p.setTextSize(size);c.drawText(text,x,y,p);
    }
    static void sign(Canvas c,Paint p,float x,float y,float radius,int speed,boolean uncertain){
        p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(speed>0&&!uncertain?0xffe53038:0xff66747d);c.drawCircle(x,y,radius,p);
        p.setColor(uncertain||speed<=0?0xff272f35:Color.WHITE);c.drawCircle(x,y,radius*.79f,p);
        p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));p.setTextAlign(Paint.Align.CENTER);p.setTextSize(radius*(speed>=100?1.02f:1.18f));p.setColor(uncertain||speed<=0?0xffa7b5c7:Color.BLACK);
        c.drawText(speed>0?Integer.toString(speed):"–",x,y-(p.ascent()+p.descent())*.5f,p);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);float h=getHeight(),w=getWidth();if(h<=0||w<=0)return;
        RoadLimits.Result r=RoadLimits.current(prefs);int cap=RoadLimits.cap(prefs,vehicle.get());
        float radius=Math.min(h*.40f,w*.07f),x=w*.075f,mid=h*.50f;
        int shown=RoadLimits.displayLimit(prefs,r);boolean estimated=RoadLimits.approximate(prefs),stale=r.current==0&&shown>0;
        sign(c,p,x,mid,radius,shown,stale||estimated);
        float left=w*.28f;label(c,p,"NZTA MAP · km/h",left,h*.43f,Math.min(h*.25f,w*.034f),0xffb6c0cb);
        if(cap>0&&r.current>0&&!RoadLimits.approximate(prefs))label(c,p,"VEHICLE MAX "+cap,left,h*.79f,Math.min(h*.23f,w*.032f),0xffd6dee5);
        else label(c,p,stale?RoadLimits.lastKnownStatus(prefs):RoadLimits.status(prefs),left,h*.79f,Math.min(h*.23f,w*.032f),0xffa7b5c7);
        if(r.ahead>0){label(c,p,r.ahead+" AHEAD",w*.78f,h*.43f,Math.min(h*.35f,w*.045f),0xffffa51c);label(c,p,"~"+r.distance+" m · straight ahead",w*.78f,h*.81f,Math.min(h*.24f,w*.034f),0xffffa51c);}
    }
}
