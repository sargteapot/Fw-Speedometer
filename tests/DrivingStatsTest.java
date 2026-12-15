package nz.co.fordwalls.speedometer;
public class DrivingStatsTest {
    static void near(double a,double b){if(!Double.isFinite(a)||Math.abs(a-b)>.000001)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        DrivingStats a=new DrivingStats(1000,100,60),b=new DrivingStats(6000,300,90);
        DrivingStats all=new DrivingStats();all.merge(a);all.merge(b);
        near(all.metres,7000);near(all.seconds,400);near(all.max,90);near(all.average(),63);
        near(a.metres,1000);near(b.metres,6000);
        DrivingStats.restartSession();DrivingStats.session.add(250,10,95);
        near(DrivingStats.session.average(),90);near(DrivingStats.session.max,95);
        DrivingStats.session.add(0,10,0);near(DrivingStats.session.average(),45);
        DrivingStats.restartSession();near(DrivingStats.session.metres,0);near(DrivingStats.session.max,0);
        if(!Double.isNaN(DrivingStats.session.average()))throw new AssertionError("Empty average must be unknown");
        DrivingStats.restartSession(1500);
        DrivingStats.sessionInterval(1000,2000,10,10);
        DrivingStats.sessionSpeed(1400,120);DrivingStats.sessionSpeed(2000,36);
        near(DrivingStats.session.metres,5);near(DrivingStats.session.seconds,.5);near(DrivingStats.session.max,36);
        near(all.metres,7000);near(all.max,90);
        DrivingStats moving=new DrivingStats();
        moving.addInterval(1000,2000,10,10,0);
        moving.addInterval(2000,3000,10,0,0);
        moving.addInterval(3000,4000,0,0,0);
        near(moving.metres,15);near(moving.seconds,3);near(moving.movingMetres,15);near(moving.movingSeconds,2);
        near(moving.average(),18);near(moving.average(true),27);
        DrivingStats stationary=new DrivingStats();stationary.addInterval(1000,2000,0,0,0);
        if(!Double.isNaN(stationary.average(true)))throw new AssertionError("Stationary-only average must be unknown");
        near(stationary.average(),0);
        DrivingStats legacy=new DrivingStats(1000,100,60);legacy.merge(moving);
        near(legacy.average(true),27);
        DrivingStats second=new DrivingStats(10,1,36,10,1);legacy.merge(second);
        near(legacy.average(true),30);
        near(DrivingStats.session.average(true),36);
        System.out.println("Weighted lifetime, moving average and independent session reset tests passed");
    }
}
