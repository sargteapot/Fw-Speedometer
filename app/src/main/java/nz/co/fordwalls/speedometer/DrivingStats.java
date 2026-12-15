package nz.co.fordwalls.speedometer;

/** Canonical metres, valid GPS seconds and km/h; never average profile averages. */
final class DrivingStats {
    double metres,seconds,max,movingMetres,movingSeconds;
    DrivingStats(){}
    DrivingStats(double metres,double seconds,double max){this.metres=valid(metres);this.seconds=valid(seconds);this.max=valid(max);}
    private static double valid(double n){return Double.isFinite(n)&&n>=0?n:0;}
    void add(double distance,double duration,double kmh){metres+=valid(distance);seconds+=valid(duration);max=Math.max(max,valid(kmh));}
    DrivingStats(double metres,double seconds,double max,double movingMetres,double movingSeconds){
        this(metres,seconds,max);this.movingMetres=valid(movingMetres);this.movingSeconds=valid(movingSeconds);
    }
    void addInterval(long from,long to,double oldSpeed,double newSpeed,long reset){
        double distance=StatWindow.metres(from,to,oldSpeed,newSpeed,reset),duration=StatWindow.seconds(from,to,reset);
        add(distance,duration,0);
        // Speeds have already been clamped to zero by the GPS stationary filter.
        // Linear interpolation means an interval with either endpoint moving is moving except at the zero endpoint.
        if(distance>0&&duration>0){movingMetres+=distance;movingSeconds+=duration;}
    }
    void merge(DrivingStats other){add(other.metres,other.seconds,other.max);movingMetres+=other.movingMetres;movingSeconds+=other.movingSeconds;}
    double average(){return average(false);}
    double average(boolean movingOnly){double time=movingOnly?movingSeconds:seconds;return time>0?(movingOnly?movingMetres:metres)/time*3.6:Double.NaN;}
    // Activity and foreground service share one main-thread session. Process restart is a fresh session.
    static DrivingStats session=new DrivingStats();
    private static long sessionResetMs;
    static void restartSession(){restartSession(0);}
    static void restartSession(long at){session=new DrivingStats();sessionResetMs=at;}
    static void sessionInterval(long from,long to,double oldSpeed,double newSpeed){
        session.addInterval(from,to,oldSpeed,newSpeed,sessionResetMs);
    }
    static void sessionSpeed(long stamp,double kmh){if(stamp>sessionResetMs)session.add(0,0,kmh);}
}
