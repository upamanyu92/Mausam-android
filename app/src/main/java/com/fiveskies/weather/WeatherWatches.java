package com.fiveskies.weather;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.Build;
import java.time.*;
import java.util.*;
import org.json.*;

public final class WeatherWatches extends JobService {
    static final String STORE="weather_watches", CHANNEL="personal_weather";
    static final String[] METRICS={"Rain (mm in one hour)","Wind (km/h)","Plume AQI (observed)"};
    static SharedPreferences rules(Context c) { return c.getSharedPreferences(STORE,Context.MODE_PRIVATE); }
    static final long PERIOD=30*60_000L;
    /** One background job serves both personal watches and notification subscriptions. */
    static void schedule(Context c) {
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        if(rules(c).getAll().isEmpty() && new AlertSettings(c).count()==0){ jobs.cancel(317);return; }
        try {
            JobInfo pending=jobs.getPendingJob(317);
            if(pending==null || pending.getIntervalMillis()!=PERIOD)
                jobs.schedule(new JobInfo.Builder(317,new ComponentName(c,WeatherWatches.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(PERIOD).setPersisted(true).build());
        } catch(RuntimeException e) {
            // Scheduling must never take the app down; alerts simply wait until the next launch.
            android.util.Log.w("Mausam","Could not schedule the background check",e);
        }
    }
    static boolean daily(long t,int start,int end) {
        int h=Instant.ofEpochMilli(t).atZone(Weather.IST).getHour();
        return start==end || (start<end ? h>=start && h<end : h>=start || h<end);
    }
    static String match(JSONObject r,Weather w,ProviderReadings.Reading air,long now) {
        int metric=r.optInt("metric");
        double threshold=r.optDouble("limit");
        if(metric==2) {
            if(air==null || !air.recent() || !daily(now,r.optInt("from"),r.optInt("to"))) return "";
            String prefix="Plume AQI ";
            if(air.title.startsWith(prefix) && Double.parseDouble(air.title.substring(prefix.length()))>=threshold)
                return air.title+" · observed "+ForecastPlanner.at(air.time.toEpochMilli())+" IST";
            return "";
        }
        if(w==null || now-w.savedAt>12*ForecastPlanner.HOUR) return "";
        boolean event=r.has("start");
        if(event && r.optLong("end")<=now)return "";
        for(int i=0;i<ForecastPlanner.count(w);i++) {
            long t=ForecastPlanner.millis(w,i), end=t+ForecastPlanner.HOUR;
            if(end<=now) continue;
            if(event ? end<=r.optLong("start") || t>=r.optLong("end") :
                t>=now+24*ForecastPlanner.HOUR || !daily(Math.max(now,t),r.optInt("from"),r.optInt("to"))) continue;
            double val=ForecastPlanner.n(w,metric==0?"rain":"wind",i);
            if(val>=threshold) return ForecastPlanner.num(val)+(metric==0?" mm rain":" km/h wind")+" forecast · "+ForecastPlanner.at(t)+" IST";
        }
        return "";
    }
    static synchronized void notifyMatch(Context c,String id,JSONObject r,String message) {
        if(message.isEmpty() || !rules(c).contains(id)) return;
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Personal weather watches",NotificationManager.IMPORTANCE_DEFAULT));
        if(!nm.areNotificationsEnabled() || nm.getNotificationChannel(CHANNEL).getImportance()==0) return;
        String day=LocalDate.now(Weather.IST).toString();
        SharedPreferences sent=c.getSharedPreferences("watch_delivery",0);
        if(day.equals(sent.getString(id,""))) return;
        PendingIntent open=PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(id,1,new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(r.optString("label")).setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
            .setContentIntent(open).setAutoCancel(true).build());
        sent.edit().putString(id,day).apply();
    }
    private Thread running;
    @Override public boolean onStartJob(JobParameters params) {
        running=new Thread(()->{
            Map<String,Weather> forecasts=new HashMap<>();
            Map<String,ProviderReadings.Reading> readings=new HashMap<>();
            for(Map.Entry<String,?> entry:rules(this).getAll().entrySet()){
                if(Thread.currentThread().isInterrupted()) return;
                try {
                    JSONObject r=new JSONObject((String)entry.getValue());
                    long now=System.currentTimeMillis();
                    if(r.has("end") && (r.getLong("end")<=now || r.getLong("start")>now+10*24*ForecastPlanner.HOUR)) continue;
                    Weather.City city=Weather.City.fromJson(r.getJSONObject("city").toString());
                    String key=city.latitude+","+city.longitude;
                    if(r.optInt("metric")==2 && !readings.containsKey(key)) {
                        readings.put(key,null);
                        if(city.placeId==0)for(Weather.City candidate:CityCatalog.search(this,city.name))
                            if(city.samePlace(candidate)){city.placeId=candidate.placeId;break;}
                        readings.put(key,ProviderReadings.fetch(WeatherProviders.Link.PLUME,city,""));
                    } else if(r.optInt("metric")!=2 && !forecasts.containsKey(key)) {
                        forecasts.put(key,null);
                        forecasts.put(key,Weather.fetch(city,null));
                    }
                    String m=match(r,forecasts.get(key),readings.get(key),now);
                    if(!Thread.currentThread().isInterrupted()) notifyMatch(this,entry.getKey(),r,m);
                } catch(Exception ignored) { /* Other cities can still be checked. */ }
            }
            if(!Thread.currentThread().isInterrupted()) {
                try { AlertEngine.run(this); } catch(Exception ignored) { /* Subscriptions are retried at the next check. */ }
            }
            if(!Thread.currentThread().isInterrupted()) jobFinished(params,false);
        },"mausam-watches");
        running.start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){if(running!=null)running.interrupt();return true;}
}
