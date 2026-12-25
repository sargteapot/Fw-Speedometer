package nz.co.fordwalls.speedometer;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Optional NZTA lookup. Requests coarse map tiles, not exact GPS coordinates. */
final class RoadLimits {
    private static final String URL="https://services.arcgis.com/CXBb7LAjgIIdcsPt/arcgis/rest/services/SpeedLimitZoneFull__View/FeatureServer/0/query";
    private static final long TTL=24*60*60*1000L;
    private static final int MAX_BYTES=5*1024*1024,MAX_TILES=16;
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static String loadedKey="",failedKey="";
    private static List<RoadLimitGeometry.Zone> loaded=Collections.emptyList();
    private static long loadedAt,failedAt;
    private static boolean busy;
    private static long generation;
    private static Location latest;
    private static Result result=Result.UNKNOWN;
    static final class Result {
        static final Result UNKNOWN=new Result(0,0,0,0,0,0);
        final int current,ahead,distance;final double lon,lat;final long stamp;
        Result(int current,int ahead,int distance,double lon,double lat,long stamp){this.current=current;this.ahead=ahead;this.distance=distance;this.lon=lon;this.lat=lat;this.stamp=stamp;}
    }
    static boolean enabled(SharedPreferences p){return p.getBoolean("roadLimitsEnabled",false);}
    static int cap(SharedPreferences p,String vehicle){return p.getInt("vehicle."+vehicle+".roadCap",0);}
    static int warningRange(SharedPreferences p){int d=p.getInt("roadAdvance",500);return d==200||d==500?d:0;}
    static void clear(){generation++;latest=null;result=Result.UNKNOWN;}
    static Result current(SharedPreferences p){
        if(!enabled(p)||DemoSession.active()||latest==null||SystemClock.elapsedRealtime()-latest.getElapsedRealtimeNanos()/1000000>5000||SystemClock.elapsedRealtime()-result.stamp>5000)return Result.UNKNOWN;
        double dx=(latest.getLongitude()-result.lon)*111320*Math.cos(Math.toRadians(latest.getLatitude())),dy=(latest.getLatitude()-result.lat)*111320;
        return Math.hypot(dx,dy)<=22?result:Result.UNKNOWN;
    }
    static int effective(SharedPreferences p,String vehicle){return RoadLimitGeometry.effective(current(p).current,cap(p,vehicle));}
    static void sample(Context c,SharedPreferences p,Location fix){
        if(!enabled(p)||DemoSession.active()){if(latest!=null)clear();return;}
        // NZ mainland coverage only; don't query abroad or with poor positioning.
        double lat=fix.getLatitude(),lon=fix.getLongitude();
        if(!fix.hasAccuracy()||fix.getAccuracy()>20||lat< -48||lat> -33||lon<165||lon>180){clear();return;}
        latest=new Location(fix);
        if(busy)return;
        final int x=(int)Math.floor(lon*100),y=(int)Math.floor(lat*100),range=warningRange(p);
        final String key=x+"_"+y;
        final double bearing=fix.hasBearing()&&fix.hasSpeed()&&fix.getSpeed()>=3&&(!fix.hasBearingAccuracy()||fix.getBearingAccuracyDegrees()<=20)?fix.getBearing():Double.NaN;
        final double radius=Math.max(4,fix.getAccuracy());final long epoch=generation,stamp=fix.getElapsedRealtimeNanos()/1000000;
        final Context app=c.getApplicationContext();busy=true;
        WORK.execute(()->{
            Result next=Result.UNKNOWN;
            try{
                long now=System.currentTimeMillis();
                if(!key.equals(loadedKey)||now-loadedAt>TTL||now<loadedAt){
                    if(!key.equals(failedKey)||now-failedAt>30000){
                        try{load(app,key,x,y);failedKey="";}catch(Exception e){loadedKey="";loaded=Collections.emptyList();failedKey=key;failedAt=now;}
                    }
                }
                if(key.equals(loadedKey)&&now>=loadedAt&&now-loadedAt<=TTL){
                    int limit=RoadLimitGeometry.match(loaded,lon,lat,radius,now);
                    int[] ahead=RoadLimitGeometry.ahead(loaded,lon,lat,bearing,limit,range,now);
                    next=new Result(limit,ahead[0],ahead[1],lon,lat,stamp);
                }
            }catch(RuntimeException ignored){}
            final Result done=next;MAIN.post(()->{busy=false;if(epoch==generation)result=done;});
        });
    }
    private static void load(Context c,String key,int x,int y)throws Exception{
        File dir=new File(c.getCacheDir(),"nzta-speed-tiles");if(!dir.exists()&&!dir.mkdirs())throw new IOException("cache");
        File file=new File(dir,key+".json");long now=System.currentTimeMillis();
        if(file.isFile()&&now>=file.lastModified()&&now-file.lastModified()<=TTL&&file.length()<=MAX_BYTES){
            try(InputStream in=new FileInputStream(file)){loaded=parse(read(in));loadedKey=key;loadedAt=file.lastModified();return;}catch(Exception e){file.delete();}
        }
        // Expanded tile covers the selected 500 m preview plus GPS uncertainty.
        String bbox=String.format(Locale.US,"%.5f,%.5f,%.5f,%.5f",x/100d-.012,y/100d-.012,(x+1)/100d+.012,(y+1)/100d+.012);
        String fields="speedCategoryName,speedLimitZoneValue,speedLimitZoneStartDate,speedLimitZoneEndDate,whenEffective,whenIneffective,SeperateLaneSpeeds";
        String query="where=1%3D1&geometry="+URLEncoder.encode(bbox,"UTF-8")+"&geometryType=esriGeometryEnvelope&inSR=4326&outSR=4326&spatialRel=esriSpatialRelIntersects&outFields="+URLEncoder.encode(fields,"UTF-8")+"&returnGeometry=true&f=json";
        HttpURLConnection con=(HttpURLConnection)new java.net.URL(URL+"?"+query).openConnection();
        con.setConnectTimeout(6000);con.setReadTimeout(8000);con.setInstanceFollowRedirects(false);
        byte[] bytes;
        try{if(con.getResponseCode()!=200)throw new IOException("HTTP "+con.getResponseCode());try(InputStream in=con.getInputStream()){bytes=read(in);}}finally{con.disconnect();}
        List<RoadLimitGeometry.Zone> parsed=parse(bytes);
        loaded=parsed;loadedKey=key;loadedAt=now;
        try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);}catch(IOException ignored){file.delete();}
        File[] files=dir.listFiles();if(files!=null&&files.length>MAX_TILES){Arrays.sort(files,Comparator.comparingLong(File::lastModified));for(int i=0;i<files.length-MAX_TILES;i++)files[i].delete();}
    }
    private static byte[] read(InputStream in)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
        while((n=in.read(buffer))!=-1){if(out.size()+n>MAX_BYTES)throw new IOException("response too large");out.write(buffer,0,n);}return out.toByteArray();
    }
    private static long date(JSONObject a,String field){return a.optLong(field,0);}
    private static List<RoadLimitGeometry.Zone> parse(byte[] bytes)throws Exception{
        JSONObject root=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if(root.has("error")||root.optBoolean("exceededTransferLimit"))throw new IOException("incomplete tile");
        JSONArray features=root.getJSONArray("features");List<RoadLimitGeometry.Zone> zones=new ArrayList<>();
        for(int i=0;i<features.length();i++){
            JSONObject feature=features.getJSONObject(i),a=feature.getJSONObject("attributes");
            JSONArray rings=feature.getJSONObject("geometry").getJSONArray("rings");double[][] points=new double[rings.length()][];
            for(int j=0;j<rings.length();j++){JSONArray ring=rings.getJSONArray(j);double[] coords=new double[ring.length()*2];for(int k=0;k<ring.length();k++){JSONArray xy=ring.getJSONArray(k);coords[2*k]=xy.getDouble(0);coords[2*k+1]=xy.getDouble(1);}points[j]=coords;}
            String category=a.optString("speedCategoryName","").toLowerCase(Locale.ROOT);
            String lane=a.optString("SeperateLaneSpeeds","").trim().toLowerCase(Locale.ROOT);
            boolean ordinaryLane=lane.isEmpty()||lane.equals("null")||lane.equals("no")||lane.equals("false")||lane.equals("0");
            int speed=a.optInt("speedLimitZoneValue",0);
            long from=Math.max(date(a,"speedLimitZoneStartDate"),date(a,"whenEffective")),end=date(a,"speedLimitZoneEndDate"),inactive=date(a,"whenIneffective"),to=end>0&&inactive>0?Math.min(end,inactive):Math.max(end,inactive);
            // Only permanent, unambiguous limits: variable/seasonal/emergency records block a guess.
            if(!category.startsWith("permanent")||!ordinaryLane||speed<10||speed>110||from<=0)speed=0;
            zones.add(new RoadLimitGeometry.Zone(speed,from,to,points));
        }
        return zones;
    }
}
