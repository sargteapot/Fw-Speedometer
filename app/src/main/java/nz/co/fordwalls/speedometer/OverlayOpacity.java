package nz.co.fordwalls.speedometer;

/** Keep window alpha independent of position lock; only click-through needs a cap. */
final class OverlayOpacity {
    static final long TEMPORARY_MS=5000L;
    // No additional fade: WindowManager's touch-through cap is the only limit.
    static float temporaryRequested(float requested){return clamp(requested);}
    static float forDisplay(float normal,int tapPercent,boolean temporary){return temporary?requested(tapPercent):clamp(normal);}
    private static float clamp(float value){return Math.max(0f,Math.min(1f,value));}
    static float requested(int percent){return Math.max(20,Math.min(100,percent))/100f;}
    static float window(float limit){return clamp(limit);}
    static float windowForMode(boolean touchThrough,float limit){return touchThrough?window(limit):1f;}
    static int maximumPercent(float limit){return Math.max(0,Math.min(100,(int)Math.floor(clamp(limit)*100f+.0001f)));}
    static float content(float requested,float window){return window>0f?clamp(requested/window):0f;}
    static int pixelAlpha(float requested,float window){return Math.round(content(requested,window)*255f);}
    static float visible(float requested,float window){return window*pixelAlpha(requested,window)/255f;}
}
