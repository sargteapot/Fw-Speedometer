package nz.co.fordwalls.speedometer;

/** Clips a valid GPS sample interval to an independent statistic's reset instant. */
final class StatWindow {
    static double seconds(long from,long to,long reset){
        return Math.max(0L,to-Math.max(from,reset))/1000.0;
    }
    static double metres(long from,long to,double oldSpeed,double newSpeed,long reset){
        if(to<=from||reset>=to)return 0;
        long start=Math.max(from,reset);
        double startSpeed=oldSpeed+(newSpeed-oldSpeed)*(start-from)/(double)(to-from);
        return (startSpeed+newSpeed)*.5*seconds(from,to,reset);
    }
    static int nextMode(int current,int direction){return Math.floorMod(current+direction,4);}
}
