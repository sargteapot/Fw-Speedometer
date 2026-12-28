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
    private static final int MAX_BYTES=5*1024*1024,MAX_TILES=32;
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ExecutorService LOAD=Executors.newSingleThreadExecutor(),MATCH=Executors.newSingleThreadExecutor();
    // Main-thread state; tile geometries are immutable once parsed.
    private static final LinkedHashMap<String,Tile> tiles=new LinkedHashMap<>(4,.75f,true);
    private static final LinkedHashMap<String,Long> failedTiles=new LinkedHashMap<>();
    private static boolean loading,matching;
    private static long generation;
    private static Location latest;
    private static Result result=Result.UNKNOWN;
    private static boolean approximate;
    // Display-only history, never used for speed colours, alerts or predictions.
    private static int lastKnown;
    private static String status="WAITING FOR GPS";
    private static final double PAD=.012;
    private static final class Tile {
        final int x,y;final long at;final List<RoadLimitGeometry.Zone> zones;
        Tile(int x,int y,long at,List<RoadLimitGeometry.Zone> zones){this.x=x;this.y=y;this.at=at;this.zones=zones;}
        boolean fresh(long now){return now>=at&&now-at<=TTL;}
        // Only use a tile when it covers the GPS uncertainty and full preview.
        boolean covers(double lon,double lat,int preview){
            return RoadLimitGeometry.coversTile(x,y,PAD,lon,lat,preview);
        }
    }
    static final class Result {
        static final Result UNKNOWN=new Result(0,0,0,0,0,0);
        final int current,ahead,distance;final double lon,lat;final long stamp;
        Result(int current,int ahead,int distance,double lon,double lat,long stamp){this.current=current;this.ahead=ahead;this.distance=distance;this.lon=lon;this.lat=lat;this.stamp=stamp;}
    }
    static boolean enabled(SharedPreferences p){return p.getBoolean("roadLimitsEnabled",false);}
    static int cap(SharedPreferences p,String vehicle){return p.getInt("vehicle."+vehicle+".roadCap",0);}
    static int warningRange(SharedPreferences p){int d=p.getInt("roadAdvance",500);return d==200||d==500?d:0;}
    static void clear(){generation++;latest=null;result=Result.UNKNOWN;approximate=false;status="WAITING FOR GPS";}
    static void reset(){clear();lastKnown=0;}
    static int displayLimit(SharedPreferences p,Result r){return !enabled(p)||DemoSession.active()?0:r.current>0?r.current:lastKnown;}
    static Result current(SharedPreferences p){
        long now=SystemClock.elapsedRealtime();
        if(!enabled(p)||DemoSession.active()||latest==null||now-latest.getElapsedRealtimeNanos()/1000000>5000||now-result.stamp>2500)return Result.UNKNOWN;
        double dx=(latest.getLongitude()-result.lon)*111320*Math.cos(Math.toRadians(latest.getLatitude())),dy=(latest.getLatitude()-result.lat)*111320;
        double moved=Math.hypot(dx,dy);
        // At highway speeds one fresh GPS interval can exceed the old 22 m gate.
        // Do not keep an old reading as an upcoming mapped boundary is reached.
        if(moved>40||(result.ahead>0&&moved+15>=result.distance))return Result.UNKNOWN;
        return result;
    }
    static boolean approximate(SharedPreferences p){return current(p).current>0&&approximate;}
    static String status(SharedPreferences p){return current(p).current>0?(approximate?"NEAR ROAD · ESTIMATE":"CHECK ROAD SIGNS"):result.current>0?"REFRESHING MAP":status;}
    static String lastKnownStatus(SharedPreferences p){
        String state=status(p);
        if(state.equals("LOADING MAP")||state.equals("REFRESHING MAP"))return "LAST · LOADING";
        if(state.equals("MAP UNAVAILABLE"))return "LAST · NO MAP";
        if(state.equals("GPS UNCERTAIN")||state.equals("WAITING FOR GPS"))return "LAST · GPS";
        return "LAST · NO MATCH";
    }
    static int effective(SharedPreferences p,String vehicle){return approximate(p)?0:RoadLimitGeometry.effective(current(p).current,cap(p,vehicle));}
    private static Tile choose(double lon,double lat,int preview,long now){
        for(Tile tile:tiles.values())if(tile.fresh(now)&&tile.covers(lon,lat,preview))return tile;
        return null;
    }
    private static void requestTile(Context c,double lon,double lat,long now){
        if(loading||lat< -48||lat> -33||lon<165||lon>180)return;
        final int x=(int)Math.floor(lon*100),y=(int)Math.floor(lat*100);final String key=x+"_"+y;
        Tile known=tiles.get(key);if(known!=null&&known.fresh(now))return;
        Long failed=failedTiles.get(key);if(failed!=null&&now-failed<15000)return;
        loading=true;final Context app=c.getApplicationContext();
        LOAD.execute(()->{
            Tile tile=null;try{tile=load(app,key,x,y);}catch(Exception ignored){}
            final Tile received=tile;MAIN.post(()->{loading=false;if(received!=null){tiles.put(key,received);while(tiles.size()>6)tiles.remove(tiles.keySet().iterator().next());failedTiles.remove(key);}else{failedTiles.put(key,System.currentTimeMillis());while(failedTiles.size()>24)failedTiles.remove(failedTiles.keySet().iterator().next());}});
        });
    }
    static void sample(Context c,SharedPreferences p,Location fix){
        if(!enabled(p)||DemoSession.active()){if(latest!=null||lastKnown>0)reset();return;}
        double lat=fix.getLatitude(),lon=fix.getLongitude();
        if(!fix.hasAccuracy()||fix.getAccuracy()>30||lat< -48||lat> -33||lon<165||lon>180){clear();status="GPS UNCERTAIN";return;}
        latest=new Location(fix);
        final int range=warningRange(p);long now=System.currentTimeMillis();
        final double bearing=fix.hasBearing()&&fix.hasSpeed()&&fix.getSpeed()>=3&&(!fix.hasBearingAccuracy()||fix.getBearingAccuracyDegrees()<=20)?fix.getBearing():Double.NaN;
        // Keep current matching even if the full advance-warning area is not yet loaded.
        Tile preview=choose(lon,lat,range,now),chosen=preview!=null?preview:choose(lon,lat,0,now);
        if(preview==null)requestTile(c,lon,lat,now);
        else if(!loading&&Double.isFinite(bearing)){
            // Prefetch a coarse tile in the direction of travel before crossing the cache edge.
            double[] forward=RoadLimitGeometry.project(lon,lat,bearing,Math.max(450,Math.min(1400,fix.getSpeed()*45)));
            if(choose(forward[0],forward[1],range,now)==null)requestTile(c,forward[0],forward[1],now);
        }
        if(chosen==null){status=loading?"LOADING MAP":"MAP UNAVAILABLE";return;}if(matching)return;
        final Tile region=chosen;
        final int availableRange=preview!=null?range:0;
        final double radius=Math.max(4,fix.getAccuracy()+2);final long epoch=generation,stamp=fix.getElapsedRealtimeNanos()/1000000;
        matching=true;
        MATCH.execute(()->{
            Result next=Result.UNKNOWN;boolean near=false;
            try{
                long time=System.currentTimeMillis();
                int exact=RoadLimitGeometry.match(region.zones,lon,lat,radius,time);
                int limit=exact>0?exact:RoadLimitGeometry.matchDriving(region.zones,lon,lat,radius,bearing,time);
                near=exact==0&&limit>0;
                int[] ahead=RoadLimitGeometry.ahead(region.zones,lon,lat,bearing,limit,availableRange,time);
                next=new Result(limit,ahead[0],ahead[1],lon,lat,stamp);
            }catch(RuntimeException ignored){}
            final Result done=next;final boolean estimated=near;MAIN.post(()->{matching=false;if(epoch==generation){result=done;approximate=estimated;if(!estimated&&current(p).current>0)lastKnown=done.current;status=done.current>0?"CHECK ROAD SIGNS":"NO CLEAR ROAD MATCH";}});
        });
    }
    private static Tile load(Context c,String key,int x,int y)throws Exception{
        // New cache version: do not reuse old bloated historical responses.
        File dir=new File(c.getCacheDir(),"nzta-speed-tiles-v2");if(!dir.exists()&&!dir.mkdirs())throw new IOException("cache");
        File file=new File(dir,key+".json");long now=System.currentTimeMillis();
        if(file.isFile()&&now>=file.lastModified()&&now-file.lastModified()<=TTL&&file.length()<=MAX_BYTES){
            try(InputStream in=new FileInputStream(file)){return new Tile(x,y,file.lastModified(),parse(read(in)));}catch(Exception e){file.delete();}
        }
        String bbox=String.format(Locale.US,"%.5f,%.5f,%.5f,%.5f",x/100d-PAD,y/100d-PAD,(x+1)/100d+PAD,(y+1)/100d+PAD);
        String fields="speedCategoryName,speedLimitZoneValue,speedLimitZoneStartDate,speedLimitZoneEndDate,whenEffective,whenIneffective,SeperateLaneSpeeds";
        java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US);format.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        String cutoff=format.format(new Date(now-TTL));
        String where="(speedLimitZoneEndDate IS NULL OR speedLimitZoneEndDate > TIMESTAMP '"+cutoff+"') AND (whenIneffective IS NULL OR whenIneffective > TIMESTAMP '"+cutoff+"')";
        String query="where="+URLEncoder.encode(where,"UTF-8")+"&geometry="+URLEncoder.encode(bbox,"UTF-8")+"&geometryType=esriGeometryEnvelope&inSR=4326&outSR=4326&spatialRel=esriSpatialRelIntersects&outFields="+URLEncoder.encode(fields,"UTF-8")+"&returnGeometry=true&maxAllowableOffset=0.00001&geometryPrecision=6&f=json";
        HttpURLConnection con=(HttpURLConnection)new java.net.URL(URL+"?"+query).openConnection();
        con.setConnectTimeout(6000);con.setReadTimeout(8000);con.setInstanceFollowRedirects(false);
        byte[] bytes;
        try{if(con.getResponseCode()!=200)throw new IOException("HTTP "+con.getResponseCode());try(InputStream in=con.getInputStream()){bytes=read(in);}}finally{con.disconnect();}
        List<RoadLimitGeometry.Zone> parsed=parse(bytes);
        try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);}catch(IOException ignored){file.delete();}
        File[] files=dir.listFiles();if(files!=null&&files.length>MAX_TILES){Arrays.sort(files,Comparator.comparingLong(File::lastModified));for(int i=0;i<files.length-MAX_TILES;i++)files[i].delete();}
        return new Tile(x,y,now,parsed);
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
            if(!category.startsWith("permanent")||!ordinaryLane||speed<10||speed>110||(a.isNull("speedLimitZoneStartDate")&&a.isNull("whenEffective")))speed=0;
            zones.add(new RoadLimitGeometry.Zone(speed,from,to,points));
        }
        return zones;
    }
}
