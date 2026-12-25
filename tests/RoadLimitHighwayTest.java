package nz.co.fordwalls.speedometer;
import java.util.*;
public final class RoadLimitHighwayTest {
  static RoadLimitGeometry.Zone z(int v,double x0,double x1,double y0,double y1,long from,long to){return new RoadLimitGeometry.Zone(v,from,to,new double[][]{{x0,y0,x1,y0,x1,y1,x0,y1,x0,y0}});}
  static void eq(int a,int b){if(a!=b)throw new AssertionError(a+" != "+b);}
  public static void main(String[] args){
    long now=1000; double l=172.0,t=-43;
    // East-west narrow highway, GPS offset 7 m north of its edge.
    RoadLimitGeometry.Zone highway=z(100,l-.01,l+.01,t-.00004,t+.00004,-2209158000000L,0);
    List<RoadLimitGeometry.Zone> zones=Arrays.asList(highway);
    eq(RoadLimitGeometry.match(zones,l,t+.00010,12,now),0);
    eq(RoadLimitGeometry.matchDriving(zones,l,t+.00010,12,90,now),100);
    eq(RoadLimitGeometry.matchDriving(zones,l,t+.00010,12,0,now),0);
    eq(RoadLimitGeometry.matchDriving(zones,l,t+.00010,12,Double.NaN,now),0);
    eq(RoadLimitGeometry.matchDriving(zones,l,t+.00010,30,90,now),0);
    eq(RoadLimitGeometry.matchDriving(Arrays.asList(highway,z(50,l-.01,l+.01,t+.00007,t+.00015,1,0)),l,t+.00010,12,90,now),0);
    eq(RoadLimitGeometry.matchDriving(Arrays.asList(highway,z(0,l-.01,l+.01,t+.00007,t+.00015,1,0)),l,t+.00010,12,90,now),0);
    eq(RoadLimitGeometry.matchDriving(Arrays.asList(highway,z(50,l-.01,l+.01,t+.00007,t+.00015,1,500)),l,t+.00010,12,90,now),100);
    eq(RoadLimitGeometry.match(zones,l,t,12,now),100);
    List<RoadLimitGeometry.Zone> boundary=Arrays.asList(z(100,l-.01,l+.004,t-.001,t+.001,1,0),z(50,l+.004,l+.02,t-.001,t+.001,1,0));
    eq(RoadLimitGeometry.matchDriving(boundary,l+.004,t,12,90,now),0);
    eq(RoadLimitGeometry.ahead(boundary,l+.001,t,90,100,500,now)[0],50);
    // Both travel directions: approaching 50 then entering 100 again.
    int[] increase=RoadLimitGeometry.ahead(boundary,l+.007,t,270,50,500,now);
    eq(increase[0],100);
    if(increase[1]<220||increase[1]>280)throw new AssertionError("Unexpected preview distance "+increase[1]);
    eq(RoadLimitGeometry.ahead(boundary,l+.007,t,270,50,200,now)[0],0);
    eq(RoadLimitGeometry.ahead(boundary,l+.007,t,270,0,500,now)[0],0);
    eq(RoadLimitGeometry.ahead(boundary,l+.007,t,90,50,500,now)[0],0);
    List<RoadLimitGeometry.Zone> blocked=Arrays.asList(z(50,l-.01,l+.003,t-.001,t+.001,1,0),z(0,l+.003,l+.004,t-.001,t+.001,1,0),z(100,l+.004,l+.02,t-.001,t+.001,1,0));
    eq(RoadLimitGeometry.ahead(blocked,l+.001,t,90,50,500,now)[0],0);
    System.out.println("Highway matching tests passed");
  }
}