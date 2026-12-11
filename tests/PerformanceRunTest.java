package nz.co.fordwalls.speedometer;
public class PerformanceRunTest {
    static void near(double got,double want){if(!Double.isFinite(got)||Math.abs(got-want)>0.0001)throw new AssertionError(got+" != "+want);}
    public static void main(String[] args){PerformanceRun r=new PerformanceRun();r.arm();r.sample(0,0);r.sample(1000,0);for(int i=1;i<=30&&r.active();i++)r.sample(1000+i*1000L,i*4);
    near(r.sixty,60/3.6/4);near(r.hundred,100/3.6/4);near(r.sixtyMph,60*0.44704/4);near(r.eighth,Math.sqrt(201.168/2));near(r.quarter,Math.sqrt(402.336/2));near(r.trap,4*r.quarter);near(r.metres,402.336);if(!r.recordable())throw new AssertionError("completed run should save");
    r.arm();r.finish("Cancelled");if(r.recordable())throw new AssertionError("unstarted run must not save");
    r.arm();r.sample(0,0);r.sample(1000,0);r.sample(2000,4);r.finish("Stopped");if(!r.recordable())throw new AssertionError("valid partial run should save");
    r.arm();r.sample(0,0);r.sample(1000,0);r.sample(2000,4);r.sample(5000,12);if(r.state!=PerformanceRun.State.INVALID)throw new AssertionError("gap");if(r.recordable())throw new AssertionError("invalid run must not save");System.out.println("Performance timing tests passed");}
}