package nz.co.fordwalls.speedometer;

import java.util.List;

/** Pure NZTA polygon matching; zero means unknown, never a guessed limit. */
final class RoadLimitGeometry {
    static final class Zone {
        final int limit;
        final long from,to;
        final double[][] rings;
        final double minX,minY,maxX,maxY;
        Zone(int limit,long from,long to,double[][] rings){
            this.limit=limit;this.from=from;this.to=to;this.rings=rings;
            double x0=Double.POSITIVE_INFINITY,y0=x0,x1=Double.NEGATIVE_INFINITY,y1=x1;
            for(double[] r:rings)for(int i=0;i+1<r.length;i+=2){x0=Math.min(x0,r[i]);x1=Math.max(x1,r[i]);y0=Math.min(y0,r[i+1]);y1=Math.max(y1,r[i+1]);}
            minX=x0;minY=y0;maxX=x1;maxY=y1;
        }
        boolean active(long now){return (from<=0||now>=from)&&(to<=0||now<to);}
        // 1 inside, 2 near boundary, 0 outside. Even/odd handles islands and holes.
        int relation(double lon,double lat,double radius){
            double sx=111320*Math.cos(Math.toRadians(lat)),sy=111320;
            if(lon<minX-radius/sx||lon>maxX+radius/sx||lat<minY-radius/sy||lat>maxY+radius/sy)return 0;
            boolean inside=false,near=false;
            for(double[] r:rings){
                int n=r.length;if(n<6)continue;
                for(int i=0,j=n-2;i<n;j=i,i+=2){
                    double ax=r[j]-lon,ay=r[j+1]-lat,bx=r[i]-lon,by=r[i+1]-lat;
                    if((ay>0)!=(by>0)&&ax+(bx-ax)*(-ay)/(by-ay)>0)inside=!inside;
                    if(radius>0&&!near){
                        double x=ax*sx,y=ay*sy,dx=(bx-ax)*sx,dy=(by-ay)*sy,d=dx*dx+dy*dy;
                        double t=d==0?0:Math.max(0,Math.min(1,-(x*dx+y*dy)/d));
                        near=Math.hypot(x+t*dx,y+t*dy)<=radius;
                    }
                }
            }
            return inside?1:near?2:0;
        }
    }
    static int match(List<Zone> zones,double lon,double lat,double radius,long now){
        int found=0;boolean inside=false;
        for(Zone z:zones){
            if(!z.active(now))continue;
            int rel=z.relation(lon,lat,radius);if(rel==0)continue;
            if(z.limit<=0||(found!=0&&found!=z.limit))return 0;
            found=z.limit;inside|=rel==1;
        }
        return inside?found:0;
    }
    // A GPS fix can fall just outside a narrow road polygon. Require one
    // unambiguous nearby limit and matching points along the direction of travel.
    private static int candidate(List<Zone> zones,double lon,double lat,double radius,long now){
        int found=0;
        for(Zone z:zones){
            if(!z.active(now)||z.relation(lon,lat,radius)==0)continue;
            if(z.limit<=0||(found!=0&&found!=z.limit))return 0;
            found=z.limit;
        }
        return found;
    }
    static int matchDriving(List<Zone> zones,double lon,double lat,double radius,double bearing,long now){
        int exact=match(zones,lon,lat,radius,now);
        if(exact>0)return exact;
        if(!Double.isFinite(bearing)||radius>22)return 0;
        int nearby=candidate(zones,lon,lat,radius,now);if(nearby==0)return 0;
        // A side road at an intersection must not become the current road.
        double sx=111320*Math.cos(Math.toRadians(lat)),rad=Math.toRadians(bearing);
        double dx=16*Math.sin(rad)/sx,dy=16*Math.cos(rad)/111320;
        if(candidate(zones,lon-dx,lat-dy,radius,now)!=nearby||candidate(zones,lon+dx,lat+dy,radius,now)!=nearby)return 0;
        return nearby;
    }
    static boolean coversTile(int x,int y,double pad,double lon,double lat,int preview){
        double dy=(preview+65)/111320d,dx=dy/Math.cos(Math.toRadians(lat));
        return lon-dx>=x/100d-pad&&lon+dx<=(x+1)/100d+pad&&lat-dy>=y/100d-pad&&lat+dy<=(y+1)/100d+pad;
    }
    static double[] project(double lon,double lat,double bearing,double distance){
        double rad=Math.toRadians(bearing);
        return new double[]{lon+distance*Math.sin(rad)/(111320*Math.cos(Math.toRadians(lat))),lat+distance*Math.cos(rad)/111320};
    }
    // A narrow mapped corridor can be a few metres off the straight GPS projection.
    // Require one unique nearby limit at each sample, plus continuity and a confirming sample below.
    private static int previewMatch(List<Zone> zones,double lon,double lat,long now){
        for(Zone z:zones)if(z.limit<=0&&z.active(now)&&z.relation(lon,lat,10)!=0)return -1;
        return candidate(zones,lon,lat,10,now);
    }
    static int[] ahead(List<Zone> zones,double lon,double lat,double bearing,int current,int range,long now){
        if(current<=0||range<=0||!Double.isFinite(bearing))return new int[]{0,0};
        double rad=Math.toRadians(bearing),sx=111320*Math.cos(Math.toRadians(lat));
        // Only warn on a continuous straight projection through known polygons.
        int gaps=0;
        for(int d=20;d<=range;d+=20){
            int next=previewMatch(zones,lon+d*Math.sin(rad)/sx,lat+d*Math.cos(rad)/111320,now);
            if(next<0)return new int[]{0,0};
            if(next==0){if(++gaps>1)return new int[]{0,0};continue;}
            gaps=0;
            if(next!=current){
                int confirm=previewMatch(zones,lon+(d+20)*Math.sin(rad)/sx,lat+(d+20)*Math.cos(rad)/111320,now);
                return confirm==next?new int[]{next,d}:new int[]{0,0};
            }
        }
        return new int[]{0,0};
    }
    static int effective(int road,int cap){return road>0?(cap>0?Math.min(road,cap):road):0;}
}
