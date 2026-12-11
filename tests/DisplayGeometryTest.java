package nz.co.fordwalls.speedometer;
public class DisplayGeometryTest {
    static void eq(float a,float b){if(Math.abs(a-b)>.0001f)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        for(float w:new float[]{60,100,240,480,1000})for(float h:new float[]{30,80,200,500}){
            float size=DisplayGeometry.speedHeight(w,h);
            if(size>h||size*2.06f>w+.001f)throw new AssertionError("speed display exceeds available bounds");
            eq(size,Math.min(h,w/2.06f));
        }
        for(int maximum:new int[]{80,120,140,200,220,300})for(boolean offset:new boolean[]{false,true}){
            for(int v=0;v<=maximum;v+=5){
                if(DialTicks.size(v,maximum,offset)!=3)continue;
                float radius=150,size=DisplayGeometry.dialLabelSize(radius,maximum,v,offset,23);
                if(size<=0||size>23)throw new AssertionError("invalid label size");
                for(int next=v+5;next<=maximum;next+=5){
                    if(DialTicks.size(next,maximum,offset)!=3)continue;
                    float other=DisplayGeometry.dialLabelSize(radius,maximum,next,offset,23);
                    double chord=2*radius*.62*Math.sin(Math.toRadians(250.0*(next-v)/maximum/2));
                    if((size+other)*1.95/2>chord+.001)throw new AssertionError("adjacent label bounds");
                    break;
                }
            }
        }
        System.out.println("Stable speed sizing and dial label geometry passed");
    }
}
