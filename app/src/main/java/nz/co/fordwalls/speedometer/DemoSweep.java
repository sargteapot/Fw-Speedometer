package nz.co.fordwalls.speedometer;

/** Presentation-only test curve, never a GPS sample. Times are monotonic milliseconds. */
final class DemoSweep {
    static long countdownMillis(int seconds){return Math.max(0,Math.min(60,seconds))*1000L;}
    static long durationMillis(int seconds){return Math.max(10,Math.min(60,seconds))*1000L;}
    static double speed(long elapsed,long duration,double low,double high){
        double t=Math.max(0,Math.min(duration,elapsed))/(double)duration;
        return low+(high-low)*(1.0-Math.abs(2*t-1));
    }
    static long remaining(long elapsed){return Math.max(0,(-elapsed+999L)/1000L);}
    static int dialMaximum(int normal,double peak){return Math.max(normal,(int)Math.ceil(peak/20.0)*20);}
}
