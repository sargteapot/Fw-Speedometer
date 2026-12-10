package nz.co.fordwalls.speedometer;

/** Separate OS touch-obscuring opacity from the widget's visual transparency. */
final class OverlayOpacity {
    private static float clamp(float value){return Math.max(0f,Math.min(1f,value));}
    static float requested(int percent){return Math.max(20,Math.min(100,percent))/100f;}
    static float window(boolean locked,float limit){return locked?clamp(limit):1f;}
    static float content(float requested,float window){
        return window>0f?clamp(requested/window):0f;
    }
    static float visible(float requested,float window){return window*content(requested,window);}
}
