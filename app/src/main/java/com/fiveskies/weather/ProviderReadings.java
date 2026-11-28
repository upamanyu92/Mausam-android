package com.fiveskies.weather;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.*;
import org.json.*;
import static com.fiveskies.weather.WeatherProviders.Link;

final class ProviderReadings {
    static final class Reading {
        final String title, details;
        final Instant time;
        double pm = Double.NaN, rate = Double.NaN, speed = Double.NaN, temperature = Double.NaN;
        String condition = "", wind = "";
        double precipChance = Double.NaN;
        double humidity = Double.NaN, pressure = Double.NaN, feels = Double.NaN, dew = Double.NaN;
        double visibility = Double.NaN, gust = Double.NaN, uv = Double.NaN;
        Instant precipHour;
        JSONObject hourlyChance = new JSONObject();

        double chanceAt(Instant slot) {
            return hourlyChance.optDouble(slot.toString(),
                slot.equals(precipHour) ? precipChance : Double.NaN);
        }
        Reading(String title, String details, Instant time) {
            this.title = title; this.details = details; this.time = time;
        }
        JSONObject toJson() throws JSONException {
            JSONObject json = new JSONObject().put("title",title).put("details",details).put("time",time.toString())
                .put("condition",condition).put("wind",wind);
            if (Double.isFinite(temperature)) json.put("temperature",temperature);
            if (Double.isFinite(speed)) json.put("speed",speed);
            if (Double.isFinite(rate)) json.put("rate",rate);
            if (Double.isFinite(pm)) json.put("pm",pm);
            if (Double.isFinite(humidity)) json.put("humidity",humidity);
            if (Double.isFinite(pressure)) json.put("pressure",pressure);
            if (Double.isFinite(feels)) json.put("feels",feels);
            if (Double.isFinite(dew)) json.put("dew",dew);
            if (Double.isFinite(visibility)) json.put("visibility",visibility);
            if (Double.isFinite(gust)) json.put("gust",gust);
            if (Double.isFinite(uv)) json.put("uv",uv);
            if (precipHour != null && Double.isFinite(precipChance)) {
                json.put("precipHour",precipHour.toString()).put("precipChance",precipChance);
            }
            return json.put("hourlyChance", hourlyChance);
        }

        static Reading fromJson(JSONObject json) throws JSONException {
            Reading r = new Reading(json.getString("title"),json.getString("details"),Instant.parse(json.getString("time")));
            r.temperature=json.optDouble("temperature");
            r.speed=json.optDouble("speed");
            r.rate=json.optDouble("rate");
            r.pm=json.optDouble("pm");
            r.humidity=json.optDouble("humidity");
            r.pressure=json.optDouble("pressure");
            r.feels=json.optDouble("feels");
            r.dew=json.optDouble("dew");
            r.visibility=json.optDouble("visibility");
            r.gust=json.optDouble("gust");
            r.uv=json.optDouble("uv");
            if (json.has("precipHour")) {
                r.precipHour=Instant.parse(json.getString("precipHour"));
                r.precipChance=json.getDouble("precipChance");
            }
            if (json.optJSONObject("hourlyChance") != null) r.hourlyChance=json.optJSONObject("hourlyChance");
            r.condition=json.optString("condition");
            r.wind=json.optString("wind");
            return r;
        }

        boolean recent() {
            long age = Instant.now().getEpochSecond() - time.getEpochSecond();
            return age >= -900 && age < 10800;
        }
        String caption() {
            return (recent() ? "" : "Earlier report · ") + time.atZone(Weather.IST).format(STAMP) + " IST";
        }
    }
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);
    private static final String NUM = "(-?(?:\\d+(?:\\.\\d+)?|\\.\\d+))";
    private static JSONObject radarIndex;
    private static long indexFetched;
    static boolean needsKey(Link source) {
        return source == Link.WEATHER_CHANNEL || source == Link.ACCUWEATHER || source == Link.IQAIR
            || source == Link.MYRADAR || source == Link.WEATHER_UNDERGROUND;
    }
    static boolean automatic(Link source) {
        return source == Link.PLUME || source == Link.RAINVIEWER || source == Link.ONE_WEATHER;
    }
    static Reading fetch(Link source, Weather.City city, String key) throws Exception {
        String lat = String.format(Locale.US, "%.4f", city.latitude);
        String lon = String.format(Locale.US, "%.4f", city.longitude);
        String point = lat + "," + lon;
        String token = Uri.encode(key);
        switch (source) {
            case ONE_WEATHER: return oneWeather(city, requestText(source.forCity(city), null, null));
            case PLUME:
                if (city.placeId == 0) throw new IOException("City report unavailable");
                return plume(city, requestText(source.forCity(city), null, null));
            case RAINVIEWER: return radar(lat, lon);
            case IQAIR: {
                JSONObject data = object("https://api.airvisual.com/v2/nearest_city?lat="+lat+"&lon="+lon+"&key="+token).getJSONObject("data");
                if (!"India".equalsIgnoreCase(data.optString("country"))) throw new IOException("No Indian station");
                JSONObject pollution = data.getJSONObject("current").getJSONObject("pollution");
                return new Reading("US AQI " + pollution.getInt("aqius"), "Nearest reporting city · " + data.getString("city"), Instant.parse(pollution.getString("ts")));
            }
            case WEATHER_CHANNEL: {
                JSONObject d = object("https://api.weather.com/v3/wx/observations/current?geocode="+point+"&units=m&language=en-US&format=json&apiKey="+token);
                double t=d.getDouble("temperature");
                Reading result = new Reading(fmt(t) + " °C", d.getString("wxPhraseLong"), epoch(d,"validTimeUtc"));
                result.temperature=t; result.condition=result.details; return result;
            }
            case ACCUWEATHER: {
                String host="https://dataservice.accuweather.com";
                String auth="Bearer "+key;
                JSONObject loc=new JSONObject(requestText(host+"/locations/v1/cities/geoposition/search?q="+point,"Authorization",auth));
                JSONArray data=new JSONArray(requestText(host+"/currentconditions/v1/"+Uri.encode(loc.getString("Key")),"Authorization",auth));
                JSONObject d=data.getJSONObject(0);
                double t=d.getJSONObject("Temperature").getJSONObject("Metric").getDouble("Value");
                Reading result=new Reading(fmt(t)+" °C",d.getString("WeatherText"),epoch(d,"EpochTime"));
                result.temperature=t; result.condition=result.details; return result;
            }
            case MYRADAR: {
                JSONObject data=new JSONObject(requestText("https://api.myradar.dev/v1/forecast/"+point,"Subscription-Key",key));
                JSONObject d=data.getJSONObject("currently");
                JSONObject minute=data.optJSONObject("minutely");
                return new Reading(d.getString("summary"),minute == null ? "Local conditions" : minute.optString("summary","Local conditions"),epoch(d,"time"));
            }
            case WEATHER_UNDERGROUND: {
                JSONObject near=object("https://api.weather.com/v3/location/near?geocode="+point+"&product=pws&format=json&apiKey="+token);
                String id=near.getJSONObject("location").getJSONArray("stationId").getString(0);
                JSONObject obs=object("https://api.weather.com/v2/pws/observations/current?stationId="+Uri.encode(id)+"&format=json&units=m&apiKey="+token)
                    .getJSONArray("observations").getJSONObject(0);
                JSONObject metric=obs.getJSONObject("metric");
                if (!"IN".equalsIgnoreCase(obs.optString("country")) || obs.optInt("qcStatus",0)<0) throw new IOException("No usable station reading");
                double t=metric.getDouble("temp");
                Reading result=new Reading(fmt(t)+" °C", "Station "+id+(metric.isNull("precipRate") ? "" : " · "+fmt(metric.getDouble("precipRate"))+" mm/h"),epoch(obs,"epoch"));
                result.temperature=t; return result;
            }
            default: throw new IOException("No feed");
        }
    }
    static Reading oneWeather(Weather.City city, String page) throws Exception {
        Matcher m=Pattern.compile("weatherCoreData:\\{[^{}]{0,500}?lat:"+NUM+",lon:"+NUM+",modules:\\{REALTIME:\\{").matcher(page);
        if (!m.find() || Math.abs(Double.parseDouble(m.group(1))-city.latitude)>.02 || Math.abs(Double.parseDouble(m.group(2))-city.longitude)>.02)
            throw new IOException("Location mismatch");
        String body=page.substring(m.end(), Math.min(page.length(),m.end()+12000));
        Matcher next=Pattern.compile("\\},[A-Z_]+:\\{").matcher(body);
        if (next.find()) body=body.substring(0,next.start()+1);
        String condition=field(body,"weatherCondition:\"([^\"\\\\]{1,65})\"");
        double t=Double.parseDouble(field(body,"(?:^|,)temp:\\{c:"+NUM));
        Instant time=Instant.parse(field(body,"timestamp:\"([^\"]+)\""));
        Reading r=new Reading(fmt(t)+" °C",condition,time);
        r.temperature=t; r.condition=condition;
        r.speed=optionalNumber(body,"windSpeed:\\{kph:"+NUM);
        r.rate=optionalNumber(body,"mmPerHour:"+NUM);
        r.humidity=optionalNumber(body,"relativeHumidity:"+NUM);
        r.pressure=optionalNumber(body,"pressure:\\{inHg:-?[\\d.]+,mb:"+NUM);
        r.feels=optionalNumber(body,"apparentTemp:\\{c:"+NUM);
        r.dew=optionalNumber(body,"dewPoint:\\{c:"+NUM);
        double meters=optionalNumber(body,"visibility:\\{ft:-?[\\d.]+,m:"+NUM);
        r.visibility=Double.isFinite(meters)?meters/1000:Double.NaN;
        r.gust=optionalNumber(body,"windGust:\\{kph:"+NUM);
        r.uv=optionalNumber(body,"uvIndex:"+NUM);
        Matcher wind=Pattern.compile("windDir:\"([NSEW]{1,3})\"").matcher(body);
        if (wind.find()) r.wind=wind.group(1);
        int start = page.indexOf("HOURLY:[{", m.end());
        if (start >= 0) {
            int end = page.indexOf("}],", start);
            if (end > start && end - start < 100_000) {
                String[] hours = page.substring(start, end).split("\\},\\{apparentTemp:");
                Pattern timestamp = Pattern.compile("timestamp:\"([^\"]+)\"");
                for (int i = 0; i < Math.min(24, hours.length); i++) {
                    double probability = optionalNumber(hours[i], "precipProb:" + NUM);
                    Matcher slot = timestamp.matcher(hours[i]);
                    if (!(probability >= 0 && probability <= 100) || !slot.find()) continue;
                    try {
                        Instant forecastTime = Instant.parse(slot.group(1));
                        r.hourlyChance.put(forecastTime.toString(), probability);
                        if (r.precipHour == null) {
                            r.precipHour = forecastTime;
                            r.precipChance = probability;
                        }
                    } catch (java.time.format.DateTimeParseException ignored) {
                        // This forecast slot is unavailable.
                    }
                }
            }
        }
        return r;
    }
    static Reading plume(Weather.City city, String page) throws Exception {
        JSONObject zone=pageObject(page,"zone");
        if (zone.getInt("id")!=city.placeId || !"IN".equals(zone.getJSONObject("country").getString("code"))) throw new IOException("Location mismatch");
        JSONObject data=pageObject(page,"current_data");
        JSONObject pm=data.getJSONObject("values").optJSONObject("PM25");
        double concentration=pm == null ? Double.NaN : pm.optDouble("value_upm");
        Reading r=new Reading("Plume AQI "+Math.round(data.getDouble("plume_index")),
            Double.isFinite(concentration) ? "PM2.5 · "+fmt(concentration)+" µg/m³" : "City air quality",epoch(data,"timestamp"));
        r.pm=concentration; return r;
    }
    private static JSONObject pageObject(String page,String name) throws JSONException {
        Matcher m=Pattern.compile("window\\."+name+"\\s*=\\s*").matcher(page);
        if (!m.find()) throw new JSONException("Missing report");
        return (JSONObject)new JSONTokener(page.substring(m.end())).nextValue();
    }
    private static String field(String data,String pattern) throws IOException {
        Matcher m=Pattern.compile(pattern).matcher(data);
        if (!m.find()) throw new IOException("Missing field");
        return m.group(1);
    }
    private static double optionalNumber(String data,String pattern) {
        try { return Double.parseDouble(field(data,pattern)); } catch(Exception e) { return Double.NaN; }
    }
    static String fmt(double n) {return String.format(Locale.ENGLISH,n==Math.rint(n) ? "%.0f":"%.1f",n);}
    private static Instant epoch(JSONObject d,String field) throws JSONException {return Instant.ofEpochSecond(d.getLong(field));}
    private static synchronized JSONObject timeline() throws Exception {
        if(radarIndex==null || System.currentTimeMillis()-indexFetched>300000) {
            radarIndex=object("https://api.rainviewer.com/public/weather-maps.json");
            indexFetched=System.currentTimeMillis();
        }
        return radarIndex;
    }
    private static Reading radar(String lat,String lon) throws Exception {
        JSONObject index=timeline();
        String host=index.getString("host");
        if (!"https://tilecache.rainviewer.com".equals(host)) throw new IOException("Unknown tile host");
        JSONArray frames=index.getJSONObject("radar").getJSONArray("past");
        JSONObject frame=frames.getJSONObject(frames.length()-1);
        String path=frame.getString("path");
        if (!path.matches("/v2/radar/[A-Za-z0-9_-]+")) throw new IOException("Unknown radar frame");
        Instant time=epoch(frame,"time");
        String tile="/256/6/"+lat+"/"+lon;
        if (centerAlpha(host+"/v2/coverage/0"+tile+"/0/0_0.png")>0)
            return new Reading("Outside coverage","No radar coverage at this point",time);
        boolean echo=centerAlpha(host+path+tile+"/2/0_0.png")>0;
        return new Reading(echo ? "Echo detected" : "No echo detected","Radar reflectivity at city centre",time);
    }
    static final class RadarFrames {
        final Bitmap mask;
        final Bitmap[] tiles;
        final Instant[] times;
        RadarFrames(Bitmap mask,int count){this.mask=mask;tiles=new Bitmap[count];times=new Instant[count];}
    }
    static RadarFrames radarFrames(Weather.City city) throws Exception {
        JSONObject index = timeline();
        String host = index.getString("host");
        if (!"https://tilecache.rainviewer.com".equals(host)) throw new IOException("Unknown tile host");
        String tile = String.format(Locale.US,"/256/6/%.4f/%.4f/",city.latitude,city.longitude);
        JSONArray past = index.getJSONObject("radar").getJSONArray("past");
        int count = Math.min(5,past.length());
        if (count == 0) throw new IOException("No radar frames");
        RadarFrames result = new RadarFrames(bitmap(host+"/v2/coverage/0"+tile+"0/0_0.png"),count);
        for (int i=0;i<count;i++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            JSONObject frame=past.getJSONObject(past.length()-count+i);
            String path=frame.getString("path");
            if (!path.matches("/v2/radar/[A-Za-z0-9_-]+")) throw new IOException("Unknown radar frame");
            result.tiles[i]=bitmap(host+path+tile+"2/0_0.png");
            result.times[i]=epoch(frame,"time");
        }
        return result;
    }
    private static int centerAlpha(String url) throws Exception {
        Bitmap b=bitmap(url);
        int alpha=Color.alpha(b.getPixel(128,128)); b.recycle(); return alpha;
    }
    private static Bitmap bitmap(String url) throws Exception {
        byte[] bytes=request(url,null,null);
        Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
        if(b==null || b.getWidth()!=256 || b.getHeight()!=256) throw new IOException("Invalid tile");
        return b;
    }
    private static JSONObject object(String url) throws Exception {return new JSONObject(requestText(url,null,null));}
    private static String requestText(String url,String header,String value) throws Exception {
        return new String(request(url,header,value),StandardCharsets.UTF_8);
    }
    private static byte[] request(String url,String header,String value) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(7000);c.setReadTimeout(9000);
        c.setRequestProperty("User-Agent",AppInfo.USER_AGENT);
        // Keys are sent only to the originally selected API host.
        if(header!=null || url.contains("&key=") || url.contains("apiKey=")) c.setInstanceFollowRedirects(false);
        if(header!=null)c.setRequestProperty(header,value);
        try {
            int status=c.getResponseCode();
            if (status!=200) throw new IOException("HTTP "+status);
            try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192]; int n;
                while((n=in.read(buf))!=-1){ if(out.size()+n>1200000)throw new IOException("Oversized reply");out.write(buf,0,n); }
                return out.toByteArray();
            }
        } finally {c.disconnect();}
    }
    private ProviderReadings(){}
}
