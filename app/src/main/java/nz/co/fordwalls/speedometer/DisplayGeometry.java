package nz.co.fordwalls.speedometer;

/** Bounds for stable three-digit speed readouts and crowded analogue labels. */
final class DisplayGeometry {
    static float speedHeight(float width,float height){return Math.min(height,width/2.06f);}
    static float dialLabelSize(float radius,int maximum,int value,boolean offset,float preferred){
        int gap=20;
        for(int v=0;v<=maximum;v+=5)if(v!=value&&DialTicks.size(v,maximum,offset)==3)gap=Math.min(gap,Math.abs(v-value));
        double chord=2*radius*.62*Math.sin(Math.toRadians(250.0*gap/maximum/2));
        // Three segmented digits and vertical height must fit within adjacent label centres.
        return Math.min(preferred,(float)(chord/1.95));
    }
}
