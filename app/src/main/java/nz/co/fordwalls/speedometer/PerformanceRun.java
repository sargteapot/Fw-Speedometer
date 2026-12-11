package nz.co.fordwalls.speedometer;
final class PerformanceRun {
    enum State { IDLE, WAITING, READY, RUNNING, FINISHED, INVALID }
    State state=State.IDLE; String status="Arm when stationary";
    double sixty=Double.NaN,hundred=Double.NaN,sixtyMph=Double.NaN,eighth=Double.NaN,quarter=Double.NaN,trap=Double.NaN,metres=0,elapsed=0;
    private long previous=-1,stationary=-1,launch=-1,stop=-1; private double last=0;
    boolean recordable(){return state==State.FINISHED&&Double.isFinite(elapsed)&&elapsed>0&&Double.isFinite(metres)&&metres>0;}
    boolean active(){return state==State.WAITING||state==State.READY||state==State.RUNNING;}
    void clear(){sixty=hundred=sixtyMph=eighth=quarter=trap=Double.NaN;metres=elapsed=0;previous=stationary=launch=stop=-1;last=0;state=State.IDLE;status="Arm when stationary";}
    void arm(){clear();state=State.WAITING;status="Waiting for stationary GPS";}
    void invalidate(String why){if(!active())return;state=State.INVALID;status="Invalid: "+why;sixty=hundred=sixtyMph=eighth=quarter=trap=Double.NaN;}
    void finish(String why){if(active()){state=State.FINISHED;status=why;}}
    private double crossing(double target,double speed,double dt,double before){return last<target&&speed>=target&&speed>last?before+dt*(target-last)/(speed-last):Double.NaN;}
    private double atDistance(double target,double speed,double dt,double before){double lo=0,hi=dt;for(int i=0;i<32;i++){double t=(lo+hi)*0.5,d=last*t+0.5*(speed-last)*t*t/dt;if(metres+d<target)lo=t;else hi=t;}return before+(lo+hi)*0.5;}
    void sample(long stamp,double speed){
        if(!active())return;
        if(!Double.isFinite(speed)||speed<0){invalidate("Invalid speed");return;}
        if(previous>=0&&(stamp<=previous||stamp-previous>2000)){invalidate("GPS sample gap");return;}
        if(state==State.WAITING||state==State.READY){
            if(speed==0){if(stationary<0)stationary=stamp;if(stamp-stationary>=1000){state=State.READY;status="Ready · automatic launch";}}
            else if(state==State.READY&&previous>=0){state=State.RUNNING;launch=previous;status="Measuring";}
            else stationary=-1;
            if(state!=State.RUNNING){previous=stamp;last=speed;return;}
        }
        double dt=(stamp-previous)/1000.0,before=(previous-launch)/1000.0,next=metres+(last+speed)*0.5*dt;
        if(!Double.isFinite(sixty))sixty=crossing(60/3.6,speed,dt,before);
        if(!Double.isFinite(hundred))hundred=crossing(100/3.6,speed,dt,before);
        if(!Double.isFinite(sixtyMph))sixtyMph=crossing(60*0.44704,speed,dt,before);
        if(!Double.isFinite(eighth)&&next>=201.168)eighth=atDistance(201.168,speed,dt,before);
        if(next>=402.336){quarter=atDistance(402.336,speed,dt,before);trap=last+(speed-last)*(quarter-before)/dt;if(sixty>quarter)sixty=Double.NaN;if(hundred>quarter)hundred=Double.NaN;if(sixtyMph>quarter)sixtyMph=Double.NaN;metres=402.336;elapsed=quarter;finish("Quarter mile complete");return;}
        metres=next;elapsed=(stamp-launch)/1000.0;
        if(speed==0){if(stop<0)stop=stamp;if(stamp-stop>=2000)finish("Stopped · partial results");}else stop=-1;
        if(elapsed>=120)finish("Time limit · partial results");previous=stamp;last=speed;
    }
}