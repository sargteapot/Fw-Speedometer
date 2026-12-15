package nz.co.fordwalls.speedometer;

/** Canonical metres, valid GPS seconds and km/h; never average profile averages. */
final class DrivingStats {
    double metres,seconds,max;
    DrivingStats(){}
    DrivingStats(double metres,double seconds,double max){this.metres=valid(metres);this.seconds=valid(seconds);this.max=valid(max);}
    private static double valid(double n){return Double.isFinite(n)&&n>=0?n:0;}
    void add(double distance,double duration,double kmh){metres+=valid(distance);seconds+=valid(duration);max=Math.max(max,valid(kmh));}
    void merge(DrivingStats other){add(other.metres,other.seconds,other.max);}
    double average(){return seconds>0?metres/seconds*3.6:Double.NaN;}
    // Activity and foreground service share one main-thread session. Process restart is a fresh session.
    static DrivingStats session=new DrivingStats();
    static void restartSession(){session=new DrivingStats();}
}
